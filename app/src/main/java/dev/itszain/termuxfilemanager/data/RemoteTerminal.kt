package dev.itszain.termuxfilemanager.data

import com.jcraft.jsch.ChannelExec
import dev.itszain.termuxfilemanager.core.shellQuote
import dev.itszain.termuxfilemanager.features.shellPath
import kotlinx.coroutines.*
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.flow.MutableStateFlow

/** One ordered, byte-transparent SSH PTY per session. Each connection owns its input queue. */
class RemoteTerminal(
    private val ssh: SshConnection,
    private val scope: CoroutineScope,
    private val id: String,
    private val render: suspend (ByteArray) -> Unit
) {
    private data class Size(val cols: Int, val rows: Int)
    private val size = MutableStateFlow(Size(80, 24))
    private var reader: Job? = null
    @Volatile private var input: Channel<ByteArray>? = null
    val connected = MutableStateFlow(false)
    val failure = MutableStateFlow("")

    fun resize(cols: Int, rows: Int) {
        if (cols > 1 && rows > 0) size.value = Size(cols, rows)
    }

    @Synchronized
    fun start(directory: String, launchCommand: String? = null, keepShell: Boolean = true) {
        if (reader?.isActive == true) return
        val previous = reader
        reader = scope.launch(Dispatchers.IO) {
            previous?.join()
            failure.value = ""
            try {
                val shell = ssh.open().openChannel("exec") as ChannelExec
                val queue = Channel<ByteArray>(1024)
                try {
                    val name = shellQuote("codeskiff-" + id.filter(Char::isLetterOrDigit))
                    val login = "exec \"\${SHELL:-/bin/sh}\" -l"
                    // Never inject a launcher into a running editor, password prompt or tmux session.
                    val command = launchCommand?.let { if (keepShell) "($it)\n$login" else it }
                        ?: "if command -v tmux >/dev/null; then exec tmux new-session -A -s $name; fi; $login"
                    shell.setCommand("cd ${shellPath(directory)} || exit 1\n$command")
                    shell.setPty(true)
                    val initial = size.value
                    shell.setPtyType("xterm-256color", initial.cols, initial.rows, initial.cols * 8, initial.rows * 16)
                    val output = shell.inputStream
                    val writer = shell.outputStream
                    shell.connect(12000)
                    coroutineScope {
                        val writes = launch {
                            for (bytes in queue) {
                                writer.write(bytes)
                                writer.flush()
                            }
                        }
                        val resizes = launch {
                            size.collect { shell.setPtySize(it.cols, it.rows, it.cols * 8, it.rows * 16) }
                        }
                        try {
                            input = queue
                            connected.value = true
                            val buffer = ByteArray(16384)
                            while (isActive) {
                                val count = runInterruptible { output.read(buffer) }
                                if (count < 0) break
                                render(buffer.copyOf(count))
                            }
                        } finally {
                            input = null
                            connected.value = false
                            writes.cancel()
                            resizes.cancel()
                            shell.disconnect()
                        }
                    }
                } finally {
                    queue.cancel()
                    shell.disconnect()
                }
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                if (isActive) failure.value = e.message ?: "SSH disconnected"
            }
        }
    }

    fun send(text: String) = send(text.toByteArray())
    fun send(bytes: ByteArray) {
        if (input?.trySend(bytes)?.isFailure == true) failure.value = "SSH input queue full"
    }

    @Synchronized
    fun close() {
        reader?.cancel()
    }
}
