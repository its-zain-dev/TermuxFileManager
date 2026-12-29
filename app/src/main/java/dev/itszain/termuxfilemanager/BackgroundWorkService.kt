package dev.itszain.termuxfilemanager

import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.app.Service
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.content.pm.ServiceInfo
import android.os.Build
import android.os.IBinder
import android.os.Handler
import android.os.Looper
import android.os.PowerManager
import androidx.annotation.RequiresApi
import android.os.SystemClock
import java.util.concurrent.ConcurrentHashMap

data class BackgroundTaskInfo(
    val id: String,
    val kind: String,
    val title: String,
    val detail: String,
    val progress: Int = -1,
    val max: Int = 0,
    val chatId: String = "",
    val waiting: Boolean = false
)

/**
 * Coordinates foreground progress notifications for active AI turns, batch file work,
 * and Termux package installations. Starts only while work is active and stops when idle.
 */
object BackgroundWorkCoordinator {
    const val CHANNEL_WORK = "tfm_background_work"
    const val CHANNEL_ALERTS = "tfm_agent_alerts"
    const val SERVICE_NOTIFICATION_ID = 4101
    private const val ALERT_BASE_ID = 5200

    private val tasks = ConcurrentHashMap<String, BackgroundTaskInfo>()
    @Volatile private var lastNotifyAt = 0L
    private val main = Handler(Looper.getMainLooper())
    private var service: BackgroundWorkService? = null
    private var starting = false

    internal fun attach(instance: BackgroundWorkService) { service = instance }
    internal fun detach(instance: BackgroundWorkService) {
        if (service == instance) service = null
    }
    internal fun started() { starting = false }

    private fun enabled(context: Context): Boolean =
        AiSecureStore.settings(context).getBoolean("background_notifications", true)

    private fun canNotify(context: Context): Boolean {
        if (!enabled(context)) return false
        return if (Build.VERSION.SDK_INT >= 33) {
            context.checkSelfPermission("android.permission.POST_NOTIFICATIONS") == PackageManager.PERMISSION_GRANTED
        } else true
    }

    fun ensureChannels(context: Context) {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.O) return
        val nm = context.getSystemService(Context.NOTIFICATION_SERVICE) as? NotificationManager ?: return
        if (nm.getNotificationChannel(CHANNEL_WORK) == null) {
            nm.createNotificationChannel(
                NotificationChannel(
                    CHANNEL_WORK,
                    context.getString(R.string.notif_channel_work),
                    NotificationManager.IMPORTANCE_LOW
                ).apply {
                    description = context.getString(R.string.notif_channel_work_desc)
                    setShowBadge(false)
                }
            )
        }
        if (nm.getNotificationChannel(CHANNEL_ALERTS) == null) {
            nm.createNotificationChannel(
                NotificationChannel(
                    CHANNEL_ALERTS,
                    context.getString(R.string.notif_channel_alerts),
                    NotificationManager.IMPORTANCE_HIGH
                ).apply {
                    description = context.getString(R.string.notif_channel_alerts_desc)
                }
            )
        }
    }

    fun snapshot(): List<BackgroundTaskInfo> = tasks.values.toList()

    fun beginTask(
        context: Context,
        id: String,
        kind: String,
        title: String,
        detail: String,
        progress: Int = -1,
        max: Int = 0,
        chatId: String = ""
    ) {
        tasks[id] = BackgroundTaskInfo(id, kind, title, detail, progress, max, chatId)
        refresh(context)
    }

    fun updateTask(context: Context, id: String, detail: String, progress: Int = -1, max: Int = 0) {
        val existing = tasks[id] ?: return
        tasks[id] = existing.copy(detail = detail, progress = progress, max = max)
        val now = SystemClock.elapsedRealtime()
        if (now - lastNotifyAt >= 500L) {
            lastNotifyAt = now
            refresh(context)
        }
    }

    fun setWaiting(context: Context, id: String, waiting: Boolean) {
        val task = tasks[id] ?: return
        tasks.replace(id, task, task.copy(waiting = waiting))
        refresh(context)
    }

    fun finishTask(context: Context, id: String) {
        tasks.remove(id)
        refresh(context)
    }

    fun notifyApprovalNeeded(context: Context, requestId: String, chatId: String, title: String, detail: String, quickApprove: Boolean = true) {
        if (!canNotify(context) || !AiSecureStore.settings(context).getBoolean("notify_waiting", true)) return
        ensureChannels(context)
        val nm = context.getSystemService(Context.NOTIFICATION_SERVICE) as? NotificationManager ?: return
        val notifId = approvalNotificationId(requestId)
        val flags = PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE

        val openIntent = Intent(context, MainActivity::class.java)
            .putExtra("route", "assistant")
            .putExtra("assistant_chat", chatId)
            .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_SINGLE_TOP)
        val openPending = PendingIntent.getActivity(context, notifId, openIntent, flags)

        val approveIntent = Intent(context, NotificationActionReceiver::class.java)
            .setAction(NotificationActionReceiver.ACTION_APPROVE)
            .putExtra(NotificationActionReceiver.EXTRA_REQUEST_ID, requestId)
            .putExtra(NotificationActionReceiver.EXTRA_CHAT_ID, chatId)
            .putExtra(NotificationActionReceiver.EXTRA_NOTIF_ID, notifId)
        val approvePending = PendingIntent.getBroadcast(context, notifId + 1, approveIntent, flags)

        val declineIntent = Intent(context, NotificationActionReceiver::class.java)
            .setAction(NotificationActionReceiver.ACTION_DECLINE)
            .putExtra(NotificationActionReceiver.EXTRA_REQUEST_ID, requestId)
            .putExtra(NotificationActionReceiver.EXTRA_CHAT_ID, chatId)
            .putExtra(NotificationActionReceiver.EXTRA_NOTIF_ID, notifId)
        val declinePending = PendingIntent.getBroadcast(context, notifId + 2, declineIntent, flags)

        val builder = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            Notification.Builder(context, CHANNEL_ALERTS)
        } else {
            @Suppress("DEPRECATION") Notification.Builder(context)
        }
        if (quickApprove) builder.addAction(
            Notification.Action.Builder(android.R.drawable.ic_input_add, context.getString(R.string.approve), approvePending).build()
        )
        val notification = builder
            .setSmallIcon(android.R.drawable.ic_dialog_info)
            .setVisibility(Notification.VISIBILITY_PRIVATE)
            .setContentTitle(title)
            .setContentText(detail.take(160))
            .setStyle(Notification.BigTextStyle().bigText(detail.take(500)))
            .setAutoCancel(true)
            .setContentIntent(openPending)
            .addAction(Notification.Action.Builder(android.R.drawable.ic_delete, context.getString(R.string.decline), declinePending).build())
            .build()
        runCatching { nm.notify(notifId, notification) }
    }

    private fun approvalNotificationId(requestId: String): Int =
        ALERT_BASE_ID + (requestId.hashCode() and 0x1FFFFFFF) * 3

    fun clearApprovalNotification(context: Context, requestId: String) {
        val nm = context.getSystemService(Context.NOTIFICATION_SERVICE) as? NotificationManager ?: return
        val notifId = approvalNotificationId(requestId)
        runCatching { nm.cancel(notifId) }
    }

    internal fun foregroundTasks(context: Context): List<BackgroundTaskInfo> =
        if (canNotify(context)) snapshot() else snapshot().filter { it.kind == "ai" }

    fun refresh(context: Context) {
        val app = context.applicationContext
        main.post {
            val current = service
            if (current != null) {
                current.refreshProgress()
            } else if (!starting && foregroundTasks(app).isNotEmpty()) {
                val intent = Intent(app, BackgroundWorkService::class.java).setAction(ACTION_SYNC)
                starting = runCatching {
                    if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) app.startForegroundService(intent)
                    else app.startService(intent)
                }.onFailure {
                    android.util.Log.w("BackgroundWork", "Unable to start the foreground service", it)
                }.getOrNull() != null
            }
        }
    }

    private const val ACTION_SYNC = BackgroundWorkService.ACTION_SYNC

}

class BackgroundWorkService : Service() {
    companion object {
        const val ACTION_SYNC = "dev.itszain.termuxfilemanager.BG_SYNC"
    }

    override fun attachBaseContext(base: Context) {
        super.attachBaseContext(AppLocale.wrap(base))
    }

    private val handler = Handler(Looper.getMainLooper())
    private var idle = false
    private var wakeLock: PowerManager.WakeLock? = null
    private val renewWakeLock = object : Runnable {
        override fun run() {
            if (BackgroundWorkCoordinator.snapshot().any { it.kind == "ai" && !it.waiting }) {
                wakeLock?.acquire(15 * 60_000L)
                handler.postDelayed(this, 10 * 60_000L)
            }
        }
    }

    override fun onCreate() {
        super.onCreate()
        BackgroundWorkCoordinator.ensureChannels(this)
        BackgroundWorkCoordinator.attach(this)
    }

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        BackgroundWorkCoordinator.started()
        idle = false
        val active = BackgroundWorkCoordinator.foregroundTasks(this)
        val notification = buildNotification(active.ifEmpty {
            listOf(BackgroundTaskInfo("", "ai", getString(R.string.assistant), getString(R.string.agent_recovering)))
        })
        try {
            if (Build.VERSION.SDK_INT >= 29) {
                startForeground(BackgroundWorkCoordinator.SERVICE_NOTIFICATION_ID, notification,
                    ServiceInfo.FOREGROUND_SERVICE_TYPE_DATA_SYNC)
            } else {
                startForeground(BackgroundWorkCoordinator.SERVICE_NOTIFICATION_ID, notification)
            }
        } catch (error: RuntimeException) {
            android.util.Log.w("BackgroundWork", "Unable to enter the foreground", error)
            stopSelfResult(startId)
            return START_NOT_STICKY
        }
        refreshProgress()
        return START_STICKY
    }

    internal fun refreshProgress() {
        val active = BackgroundWorkCoordinator.foregroundTasks(this)
        if (active.isEmpty()) {
            releaseWakeLock()
            val graph = (application as? TfmApplication)?.graph
            if (graph != null && ((!graph.ready.value && graph.startupError.value == null) || graph.agent.hasRuns())) return
            if (!idle) {
                idle = true
                // Coalesce a finishing task and the next task entering the queue.
                handler.postDelayed({
                    if (BackgroundWorkCoordinator.foregroundTasks(this).isEmpty() && graph?.agent?.hasRuns() != true) {
                        BackgroundWorkCoordinator.detach(this)
                        stopSelf()
                    }
                    idle = false
                }, 500)
            }
            return
        }
        if (active.any { it.kind == "ai" && !it.waiting }) {
            if (wakeLock == null) {
                val power = getSystemService(POWER_SERVICE) as PowerManager
                wakeLock = power.newWakeLock(PowerManager.PARTIAL_WAKE_LOCK, "TFM:Assistant").apply { setReferenceCounted(false) }
                renewWakeLock.run()
            }
        } else releaseWakeLock()
        val notifications = getSystemService(Context.NOTIFICATION_SERVICE) as? NotificationManager
        runCatching { notifications?.notify(BackgroundWorkCoordinator.SERVICE_NOTIFICATION_ID, buildNotification(active)) }
    }

    private fun releaseWakeLock() {
        handler.removeCallbacks(renewWakeLock)
        wakeLock?.let { if (it.isHeld) it.release() }
        wakeLock = null
    }

    @RequiresApi(35)
    override fun onTimeout(startId: Int, fgsType: Int) {
        releaseWakeLock()
        stopSelf()
    }

    private fun buildNotification(active: List<BackgroundTaskInfo>): Notification {
        val primary = active.first()
        val route = when (primary.kind) {
            "ai" -> "assistant"
            "opencode" -> "opencode"
            "files" -> "files"
            else -> "terminal"
        }
        val flags = PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        val openPending = PendingIntent.getActivity(
            this,
            BackgroundWorkCoordinator.SERVICE_NOTIFICATION_ID,
            Intent(this, MainActivity::class.java)
                .putExtra("route", route)
                .putExtra("assistant_chat", primary.chatId)
                .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_SINGLE_TOP),
            flags
        )
        val title = if (active.size == 1) primary.title else getString(R.string.bg_active_tasks, active.size)
        val detail = if (active.size == 1) primary.detail else active.joinToString(" · ") { it.title }
        val builder = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            Notification.Builder(this, BackgroundWorkCoordinator.CHANNEL_WORK)
        } else {
            @Suppress("DEPRECATION") Notification.Builder(this)
        }
        builder.setSmallIcon(android.R.drawable.stat_notify_sync)
            .setVisibility(Notification.VISIBILITY_PRIVATE)
            .setContentTitle(title)
            .setContentText(detail.take(140))
            .setUsesChronometer(true)
            .setOngoing(true)
            .setOnlyAlertOnce(true)
            .setContentIntent(openPending)
        if (primary.max > 0 && primary.progress >= 0) {
            builder.setProgress(primary.max, primary.progress.coerceAtMost(primary.max), false)
        } else {
            builder.setProgress(0, 0, true)
        }
        if (primary.kind == "ai" && primary.chatId.isNotBlank()) {
            val stopIntent = Intent(this, NotificationActionReceiver::class.java)
                .setAction(NotificationActionReceiver.ACTION_STOP_AI)
                .putExtra(NotificationActionReceiver.EXTRA_CHAT_ID, primary.chatId)
            val stopPending = PendingIntent.getBroadcast(this, 4102, stopIntent, flags)
            builder.addAction(Notification.Action.Builder(android.R.drawable.ic_media_pause, getString(R.string.stop), stopPending).build())
        }
        return builder.build()
    }

    override fun onDestroy() {
        BackgroundWorkCoordinator.detach(this)
        handler.removeCallbacksAndMessages(null)
        releaseWakeLock()
        @Suppress("DEPRECATION")
        stopForeground(true)
        super.onDestroy()
    }

    override fun onBind(intent: Intent?): IBinder? = null
}
