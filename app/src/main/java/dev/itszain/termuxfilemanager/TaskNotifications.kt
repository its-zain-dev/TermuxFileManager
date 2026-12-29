package dev.itszain.termuxfilemanager

import android.app.*
import android.content.Context
import android.content.Intent
import android.os.Build
import androidx.core.app.NotificationCompat
import androidx.core.app.NotificationManagerCompat
import androidx.work.*
import dev.itszain.termuxfilemanager.data.*
import kotlinx.coroutines.*
import org.json.JSONObject
import java.util.concurrent.TimeUnit

object TaskNotifications {
    val kinds = mapOf("done" to R.string.task_completed, "failed" to R.string.task_failed,
        "waiting" to R.string.at_waiting, "connection" to R.string.task_disconnected,
        "build" to R.string.build_finished, "test" to R.string.tests_finished, "team" to R.string.team_finished)

    @Synchronized
    private fun nonce(context: Context): String {
        val p = context.getSharedPreferences("alerts",0)
        return p.getString("link",null) ?: java.util.UUID.randomUUID().toString().also {
            p.edit().putString("link",it).commit()
        }
    }

    fun trusted(context: Context, intent: Intent) = intent.getStringExtra("link") == nonce(context)

    fun link(context: Context, code: Int, server: String, chat: String, task: String = ""): PendingIntent {
        val open = Intent(context, MainActivity::class.java).setFlags(Intent.FLAG_ACTIVITY_SINGLE_TOP or Intent.FLAG_ACTIVITY_CLEAR_TOP)
            .putExtra("route","assistant").putExtra("assistant_chat",chat).putExtra("workspace", server)
            .putExtra("task",task).putExtra("link",nonce(context))
        return PendingIntent.getActivity(context,code,open,PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE)
    }

    @Synchronized
    fun emit(context: Context, kind: String, id: String, chat: String, server: String = "", task: String = "") {
        val prefs = AiSecureStore.settings(context)
        val title = kinds[kind] ?: return
        if (!prefs.getBoolean("background_notifications", true) || !prefs.getBoolean("notify_$kind", true)) return
        val seen = context.getSharedPreferences("alerts", 0)
        val key = "$server/$chat/$kind"
        if (seen.getString(key, "") == id) return
        val manager = NotificationManagerCompat.from(context)
        if (!manager.areNotificationsEnabled()) return
        val channel = "tfm.task.$kind"
        if (Build.VERSION.SDK_INT >= 26) manager.createNotificationChannel(
            NotificationChannel(channel, context.getString(title), NotificationManager.IMPORTANCE_DEFAULT))
        val code = key.hashCode()
        val content = link(context,code,server,chat,task)
        val notification = NotificationCompat.Builder(context, channel)
            .setSmallIcon(android.R.drawable.ic_dialog_info).setContentTitle(context.getString(title))
            .setVisibility(NotificationCompat.VISIBILITY_PRIVATE).setContentIntent(content)
            .setAutoCancel(true).setOnlyAlertOnce(true).build()
        try {
            manager.notify("task",code,notification)
            seen.edit().putString(key,id).apply()
        } catch (_: SecurityException) { }
    }

    fun watch(context: Context, server: String) {
        val manager = WorkManager.getInstance(context)
        // Private SSH hosts can be reachable on a LAN or VPN without Android's
        // validated Internet capability. The SSH worker retries with backoff.

        val input = workDataOf("server" to server)
        val periodic = PeriodicWorkRequestBuilder<RemoteSyncWorker>(15, TimeUnit.MINUTES)
            .setInputData(input).build()
        manager.enqueueUniquePeriodicWork("remote-$server", ExistingPeriodicWorkPolicy.UPDATE, periodic)
        val immediate = OneTimeWorkRequestBuilder<RemoteSyncWorker>().setInputData(workDataOf("server" to server,"live" to true))
            .setBackoffCriteria(BackoffPolicy.LINEAR,15,TimeUnit.SECONDS).build()
        manager.enqueueUniqueWork("watch-$server", ExistingWorkPolicy.REPLACE, immediate)
    }
}

class RemoteSyncWorker(private val context: Context, params: WorkerParameters) : CoroutineWorker(context,params) {
    private fun progress(server: String, item: JSONObject): ForegroundInfo {
        val code = ("progress-"+server).hashCode()
        val channel = "tfm.remote.progress"
        if (Build.VERSION.SDK_INT>=26) NotificationManagerCompat.from(context).createNotificationChannel(
            NotificationChannel(channel,context.getString(R.string.remote_agent),NotificationManager.IMPORTANCE_LOW))
        val chat = item.getString("agent")
        val task = item.getString("id")
        val cancel = Intent(context,StopRemoteTask::class.java)
            .putExtra("server",server).putExtra("agent",chat).putExtra("task",task)
        val stop = PendingIntent.getBroadcast(context,task.hashCode(),cancel,PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE)
        val builder = NotificationCompat.Builder(context,channel).setSmallIcon(android.R.drawable.stat_notify_sync)
            .setContentTitle(context.getString(if (item.optString("status")=="waiting") R.string.at_waiting else R.string.remote_agent))
            .setContentText(context.getString(R.string.runtime_step,item.optInt("step")))
            .setWhen((item.getDouble("started")*1000).toLong()).setUsesChronometer(true)
            .setVisibility(NotificationCompat.VISIBILITY_PRIVATE).setOngoing(true).setOnlyAlertOnce(true)
            .setContentIntent(TaskNotifications.link(context,code,server,chat,task))
            .addAction(android.R.drawable.ic_delete,context.getString(R.string.stop),stop)
        return ForegroundInfo(code,builder.build(), if (Build.VERSION.SDK_INT>=29)
            android.content.pm.ServiceInfo.FOREGROUND_SERVICE_TYPE_DATA_SYNC else 0)
    }
    override suspend fun doWork(): Result {
        val store = ServerStore(context)
        val server = store.all().find { it.id == inputData.getString("server") } ?: return Result.success()
        val activeNetwork=context.getSystemService(android.net.ConnectivityManager::class.java).activeNetwork
        if (activeNetwork == null && server.host !in setOf("127.0.0.1","::1","localhost")) return Result.retry()
        val ssh = SshConnection(server) { store.credentials(server.id) }
        try {
            val prefs = context.getSharedPreferences("alerts",0)
            val options = AiSecureStore.settings(context)
            var live = inputData.getBoolean("live",false) && options.getBoolean("remote_progress",false) &&
                options.getBoolean("background_notifications",true) && NotificationManagerCompat.from(context).areNotificationsEnabled()
            var seconds = 0
            do {
                val cursor = prefs.getLong("cursor:"+server.id,0)
                val request = JSONObject().put("op","watch").put("cursor",cursor).put("seconds",seconds)
                val response = ssh.exec("python3 -I ~/.tfm-agent/remote_agent.py",request.toString(),45000)
                check(response.exitCode == 0)
                val page = JSONObject(response.stdout)
                val entries = page.getJSONArray("entries")
                synchronized(TaskNotifications) {
                    val last = prefs.getLong("cursor:"+server.id,0)
                    for (i in 0 until entries.length()) {
                        val e = entries.getJSONObject(i)
                        if (e.getLong("id") <= last) continue
                        TaskNotifications.emit(context, e.getString("kind"),e.getString("id"),
                            e.getString("agent"),server.id,e.getString("task"))
                    }
                    if (page.getLong("cursor") > last) prefs.edit().putLong("cursor:"+server.id,page.getLong("cursor")).commit()
                }
                if (page.optBoolean("more")) continue
                val active = page.optJSONObject("active")
                if (active == null) {
                    WorkManager.getInstance(context).cancelUniqueWork("remote-"+server.id)
                    return Result.success()
                }
                if (live && options.getBoolean("remote_progress",false)) {
                    try { setForeground(progress(server.id,active)) }
                    catch (e: IllegalStateException) { live = false }
                    catch (e: SecurityException) { live = false }
                } else live=false
                if (!live) return if (inputData.getBoolean("live",false) && runAttemptCount<12) Result.retry() else Result.success()
                seconds = 24
            } while (currentCoroutineContext().isActive)
            return Result.retry()
        } catch (e: CancellationException) { throw e }
        catch (e: Exception) {
            if (runAttemptCount >= 3) TaskNotifications.emit(context, "connection",
                (System.currentTimeMillis() / 86400000).toString(), "", server.id)
            return Result.retry()
        } finally { withContext(NonCancellable) { ssh.close() } }
    }
}
class StopRemoteTask : android.content.BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) {
        val request = OneTimeWorkRequestBuilder<StopWorker>().setInputData(workDataOf(
            "server" to intent.getStringExtra("server"), "agent" to intent.getStringExtra("agent"),
            "task" to intent.getStringExtra("task"))).build()
        WorkManager.getInstance(context).enqueue(request)
    }
}

class StopWorker(private val context: Context, params: WorkerParameters) : CoroutineWorker(context,params) {
    override suspend fun doWork(): Result {
        val store=ServerStore(context)
        val server=store.all().find { it.id==inputData.getString("server") } ?: return Result.failure()
        val ssh=SshConnection(server) { store.credentials(server.id) }
        return try {
            val request=JSONObject().put("op","stop").put("agent",inputData.getString("agent"))
                .put("task",inputData.getString("task"))
            val response=ssh.exec("python3 -I ~/.tfm-agent/remote_agent.py",request.toString())
            check(response.exitCode==0 && !JSONObject(response.stdout).has("error"))
            Result.success()
        } catch (e: CancellationException) { throw e }
        catch (e: Exception) { if (runAttemptCount<3) Result.retry() else Result.failure() }
        finally { withContext(NonCancellable) { ssh.close() } }
    }
}
