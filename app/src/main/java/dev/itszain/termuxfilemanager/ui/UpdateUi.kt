package dev.itszain.termuxfilemanager.ui

import android.content.Intent
import android.net.Uri
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.CloudDownload
import androidx.compose.material.icons.outlined.SystemUpdateAlt
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.Icon
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import dev.itszain.termuxfilemanager.AppGraph
import dev.itszain.termuxfilemanager.BuildConfig
import dev.itszain.termuxfilemanager.R
import dev.itszain.termuxfilemanager.data.UpdateUiState

@Composable
private fun updateStatusMessage(code: String): String = when (code) {
    "update_allow_install" -> stringResource(R.string.update_allow_install)
    "update_downloaded" -> stringResource(R.string.update_downloaded)
    "update_install_confirm" -> stringResource(R.string.update_install_confirm)
    "update_installing" -> stringResource(R.string.update_installing)
    else -> errorText(code)
}

/**
 * Global prompt shown when a manual or automatic GitHub check finds a newer signed release.
 * Downloads and verifies the APK, then hands it to PackageInstaller so Android installs it
 * over the current app while keeping all files and settings.
 */
@Composable
fun UpdateDialogHost(graph: AppGraph) {
    val state by graph.updates.state.collectAsStateWithLifecycle()
    val update = state.available
    if (!state.showDialog || update == null) return
    val busy = state.downloading || state.verifying || state.installing
    val context = LocalContext.current
    AlertDialog(
        onDismissRequest = { if (!busy) graph.updates.dismissDialog() },
        title = { Text(stringResource(R.string.update_available_title)) },
        text = {
            Column(
                Modifier.verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                Text(stringResource(R.string.update_available_body, update.versionName, BuildConfig.VERSION_NAME))
                if (update.notes.isNotBlank()) {
                    Surface(shape = RoundedCornerShape(10.dp), color = MaterialTheme.colorScheme.surfaceContainerHighest) {
                        Text(
                            update.notes,
                            modifier = Modifier.fillMaxWidth().padding(10.dp),
                            style = MaterialTheme.typography.bodySmall,
                            fontFamily = FontFamily.Monospace,
                            maxLines = 16,
                            overflow = TextOverflow.Ellipsis
                        )
                    }
                }
                when {
                    state.downloading -> {
                        val percent = state.downloadPercent
                        if (percent != null) {
                            LinearProgressIndicator(
                                progress = { percent / 100f },
                                modifier = Modifier.fillMaxWidth()
                            )
                            Text(stringResource(R.string.update_downloading, percent))
                        } else {
                            LinearProgressIndicator(Modifier.fillMaxWidth())
                            Text(stringResource(R.string.update_downloading_unknown))
                        }
                    }
                    state.verifying -> {
                        LinearProgressIndicator(Modifier.fillMaxWidth())
                        Text(stringResource(R.string.update_verifying))
                    }
                    state.installing -> {
                        LinearProgressIndicator(Modifier.fillMaxWidth())
                        Text(stringResource(R.string.update_installing))
                    }
                    state.needsPermission -> Text(
                        stringResource(R.string.update_allow_install),
                        color = MaterialTheme.colorScheme.error
                    )
                    state.error != null -> Text(
                        updateStatusMessage(state.error.orEmpty()),
                        color = MaterialTheme.colorScheme.error
                    )
                    state.message != null -> Text(updateStatusMessage(state.message.orEmpty()))
                }
                if (!busy) {
                    TextButton(onClick = {
                        runCatching {
                            context.startActivity(Intent(Intent.ACTION_VIEW, Uri.parse(update.releaseUrl)))
                        }
                    }) { Text(stringResource(R.string.update_github_release)) }
                }
            }
        },
        confirmButton = {
            when {
                busy -> Button(enabled = false, onClick = {}) { Text(stringResource(R.string.update_install)) }
                state.needsPermission -> Button(onClick = { graph.updates.installDownloaded() }) {
                    Text(stringResource(R.string.update_install_downloaded))
                }
                state.error != null && state.readyApkPath.isNotBlank() -> Button(onClick = { graph.updates.installDownloaded() }) {
                    Text(stringResource(R.string.update_install_downloaded))
                }
                state.error != null -> Button(onClick = { graph.updates.startUpdate() }) {
                    Text(stringResource(R.string.retry))
                }
                state.readyApkPath.isNotBlank() -> Button(onClick = { graph.updates.installDownloaded() }) {
                    Text(stringResource(R.string.update_install_downloaded))
                }
                else -> Button(onClick = { graph.updates.startUpdate() }) {
                    Icon(Icons.Outlined.CloudDownload, null, Modifier.size(18.dp))
                    Spacer(Modifier.width(8.dp))
                    Text(stringResource(R.string.update_install))
                }
            }
        },
        dismissButton = {
            Row(verticalAlignment = Alignment.CenterVertically) {
                if (!busy && state.readyApkPath.isBlank()) {
                    TextButton(onClick = { graph.updates.skipAvailable() }) {
                        Text(stringResource(R.string.update_skip))
                    }
                }
                if (!busy) {
                    TextButton(onClick = { graph.updates.dismissDialog() }) {
                        Text(stringResource(R.string.update_later))
                    }
                }
            }
        }
    )
}

/** Settings entry to check GitHub releases and install a verified update over the app. */
@Composable
fun UpdateSettingsCard(graph: AppGraph) {
    val state by graph.updates.state.collectAsStateWithLifecycle()
    val context = LocalContext.current
    val update = state.available
    val busy = state.checking || state.downloading || state.verifying || state.installing

    Surface(shape = RoundedCornerShape(14.dp), color = MaterialTheme.colorScheme.surfaceContainerHigh) {
        Column(Modifier.fillMaxWidth().padding(12.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                Icon(Icons.Outlined.SystemUpdateAlt, null, Modifier.size(20.dp), tint = MaterialTheme.colorScheme.primary)
                Column(Modifier.weight(1f)) {
                    Text(stringResource(R.string.update_title), style = MaterialTheme.typography.titleSmall)
                    Text(
                        stringResource(R.string.update_current_version, BuildConfig.VERSION_NAME, BuildConfig.VERSION_CODE),
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
            }
            val status = when {
                state.checking -> stringResource(R.string.update_checking)
                state.downloading -> {
                    val percent = state.downloadPercent
                    if (percent != null) stringResource(R.string.update_downloading, percent)
                    else stringResource(R.string.update_downloading_unknown)
                }
                state.verifying -> stringResource(R.string.update_verifying)
                state.installing -> stringResource(R.string.update_installing)
                state.needsPermission -> stringResource(R.string.update_allow_install)
                state.error != null -> updateStatusMessage(state.error.orEmpty())
                update != null -> stringResource(R.string.update_available_body, update.versionName, BuildConfig.VERSION_NAME)
                state.upToDate -> stringResource(R.string.update_up_to_date)
                state.message != null -> updateStatusMessage(state.message.orEmpty())
                else -> stringResource(R.string.update_settings_desc)
            }
            Text(
                status,
                style = MaterialTheme.typography.bodySmall,
                color = if (state.error != null || state.needsPermission) MaterialTheme.colorScheme.error
                else MaterialTheme.colorScheme.onSurfaceVariant
            )
            if (state.downloading || state.verifying || state.installing) {
                val percent = state.downloadPercent
                if (state.downloading && percent != null) {
                    LinearProgressIndicator(progress = { percent / 100f }, modifier = Modifier.fillMaxWidth())
                } else {
                    LinearProgressIndicator(Modifier.fillMaxWidth())
                }
            }
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
                OutlinedButton(
                    enabled = !busy,
                    onClick = { graph.updates.checkNow() },
                    modifier = Modifier.weight(1f)
                ) {
                    Text(stringResource(R.string.update_check_now))
                }
                if (update != null) {
                    if (state.readyApkPath.isNotBlank()) {
                        Button(
                            enabled = !busy,
                            onClick = { graph.updates.installDownloaded() },
                            modifier = Modifier.weight(1f)
                        ) { Text(stringResource(R.string.update_install_downloaded)) }
                    } else {
                        Button(
                            enabled = !busy,
                            onClick = { graph.updates.startUpdate() },
                            modifier = Modifier.weight(1f)
                        ) {
                            Text(stringResource(R.string.update_available_short))
                        }
                    }
                }
            }
            if (state.needsPermission) {
                OutlinedButton(
                    onClick = { graph.updates.openInstallSettings() },
                    modifier = Modifier.fillMaxWidth()
                ) { Text(stringResource(R.string.update_open_settings)) }
            }
            if (update != null) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    TextButton(onClick = {
                        runCatching {
                            context.startActivity(Intent(Intent.ACTION_VIEW, Uri.parse(update.releaseUrl)))
                        }
                    }) { Text(stringResource(R.string.update_github_release)) }
                    Spacer(Modifier.weight(1f))
                    TextButton(onClick = { graph.updates.skipAvailable() }, enabled = !busy) {
                        Text(stringResource(R.string.update_skip))
                    }
                }
            }
        }
    }
}
