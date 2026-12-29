package dev.itszain.termuxfilemanager.data

import android.content.Context
import android.util.Base64
import dev.itszain.termuxfilemanager.AgentWorkspace
import dev.itszain.termuxfilemanager.AppGraph
import dev.itszain.termuxfilemanager.TermuxCommandRunner
import dev.itszain.termuxfilemanager.TfmApplication
import dev.itszain.termuxfilemanager.core.CommandSpec
import dev.itszain.termuxfilemanager.core.shellQuote
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.withContext
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import java.util.UUID

class AgentConfigMirror(private val graph: AppGraph) {
    private val updates = Channel<Unit>(Channel.CONFLATED)
    private val lock = Mutex()

    init {
        graph.scope.launch {
            for (update in updates) {
                delay(350)
                updates.tryReceive()
                try {
                    lock.withLock { push() }
                } catch (cancelled: CancellationException) {
                    throw cancelled
                } catch (error: Exception) {
                    android.util.Log.w("AgentConfigMirror", "Termux config sync failed", error)
                }
            }
        }
    }

    private suspend fun command(command: String) = graph.termux.execute(
        CommandSpec(command, ownerId = "settings", label = "Workspace sync", kind = "workspace")
    ).also {
        graph.termux.deleteCommand(it.id)
        check(it.exitCode == 0) { it.stderr.ifBlank { "Workspace config sync failed" } }
    }

    private suspend fun push(onlyIfMissing: Boolean = false) {
        if (!TermuxCommandRunner.hasPermission(graph.context)) return
        val dir = "\"\$HOME/.TFM-setting\""
        if (onlyIfMissing && command("if test -f $dir/config.json; then printf yes; fi").stdout == "yes") return
        val encoded = Base64.encodeToString(AgentWorkspace.localConfigBytes(graph.context), Base64.NO_WRAP)
        val temporary = "$dir/.config-${UUID.randomUUID()}"
        command("umask 077; mkdir -p $dir && : > $temporary")
        try {
            // Keep individual RUN_COMMAND arguments below Android's process argument limit.
            encoded.chunked(40_000).forEach { part ->
                command("printf '%s' ${shellQuote(part)} | base64 -d >> $temporary")
            }
            val move = "mv -f -- $temporary $dir/config.json"
            command(if (onlyIfMissing) "test -f $dir/config.json || $move" else move)
        } finally {
            withContext(NonCancellable) { runCatching { command("rm -f -- $temporary") } }
        }
    }

    suspend fun pull() = lock.withLock {
        push(onlyIfMissing = true)
        val config = StringBuilder()
        var page = 0
        do {
            // 24,000 bytes is divisible by three, so adjacent base64 chunks can be joined.
            val chunk = command("dd if=\"\$HOME/.TFM-setting/config.json\" bs=24000 skip=$page count=1 2>/dev/null | base64 | tr -d '\\n'")
                .stdout.trim()
            config.append(chunk)
            page++
        } while (chunk.length == 32_000)
        val promptFiles = command(AgentWorkspace.syncCommand(graph.context)).stdout
        graph.applyWorkspace("__TFM_FILE_config.json__\n$config\n$promptFiles")
    }

    companion object {
        @JvmStatic
        fun enqueue(context: Context) {
            if (TermuxCommandRunner.hasPermission(context) && (context.applicationContext as? TfmApplication)?.graph?.remote != true) {
                (context.applicationContext as? TfmApplication)?.graph?.configMirror?.updates?.trySend(Unit)
            }
        }
    }
}
