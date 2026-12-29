package dev.itszain.termuxfilemanager.ui

import android.content.Intent
import android.os.Build
import android.provider.Settings
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import dev.itszain.termuxfilemanager.*

@Composable
internal fun NotificationOptions(graph: AppGraph) {
    val prefs = AiSecureStore.settings(graph.context)
    val permission = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) {}
    var open by remember { mutableStateOf(false) }
    TextButton({
        open = !open
        if (open && Build.VERSION.SDK_INT >= 33) permission.launch("android.permission.POST_NOTIFICATIONS")
    }) { Text(tr("Task notifications","إشعارات المهام")) }
    if (open) {
        var progress by remember { mutableStateOf(prefs.getBoolean("remote_progress",false)) }
        Row(Modifier.fillMaxWidth(),verticalAlignment=androidx.compose.ui.Alignment.CenterVertically) {
            Text(tr("Live SSH progress while tasks run","متابعة مباشرة عبر SSH أثناء تنفيذ المهام"),Modifier.weight(1f))
            Switch(progress,{ progress=it; prefs.edit().putBoolean("remote_progress",it).apply()
                if (graph.remote) TaskNotifications.watch(graph.context,graph.workspaceId)
            })
        }
        TaskNotifications.kinds.forEach { (key, label) ->
            var enabled by remember { mutableStateOf(prefs.getBoolean("notify_$key", true)) }
            Row(Modifier.fillMaxWidth(), verticalAlignment = androidx.compose.ui.Alignment.CenterVertically) {
                Text(stringResource(label), Modifier.weight(1f))
                Switch(enabled, { enabled=it; prefs.edit().putBoolean("notify_$key",it).apply() })
            }
        }
        if (Build.VERSION.SDK_INT >= 26) TextButton({
            graph.context.startActivity(Intent(Settings.ACTION_APP_NOTIFICATION_SETTINGS)
                .putExtra(Settings.EXTRA_APP_PACKAGE, graph.context.packageName).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
        }) { Text(tr("Sound and vibration","الصوت والاهتزاز")) }
    }
}
