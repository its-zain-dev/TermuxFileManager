package dev.itszain.termuxfilemanager.data

import com.jcraft.jsch.ChannelShell
import dev.itszain.termuxfilemanager.core.shellQuote
import kotlinx.coroutines.*
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock

class RemoteTerminal(private val ssh: SshConnection, private val scope: CoroutineScope, private val id: String) {
    private var channel: ChannelShell? = null
    private var reader: Job? = null
    private val writes = Mutex()
    val transcript = MutableStateFlow("")
    val connected = MutableStateFlow(false)
    val failure = MutableStateFlow("")

    @Synchronized
    fun start(directory: String) {
        if (reader?.isActive == true) return
        reader = scope.launch(Dispatchers.IO) {
            failure.value = ""
            try {
                val shell = ssh.open().openChannel("shell") as ChannelShell
                channel = shell
                shell.setPtyType("xterm", 80, 32, 640, 512)
                val input = shell.inputStream.bufferedReader()
                val writer = shell.outputStream
                try {
                    shell.connect(12000)
                    val path = if (directory.startsWith("~/")) "\"\$HOME\"/" + shellQuote(directory.drop(2)) else shellQuote(directory)
                    val name = shellQuote("codeskiff-" + id.filter(Char::isLetterOrDigit))
                    val attach = "cd $path && if command -v tmux >/dev/null; then exec tmux new-session -A -s $name; fi\n"
                    writer.write(attach.toByteArray())
                    writer.flush()
                    connected.value = true
                    val buffer = CharArray(8192)
                    while (isActive) {
                        val size = runInterruptible { input.read(buffer) }
                        if (size < 0) break
                        val data = String(buffer,0,size).replace("\r\n","\n").replace('\r','\n')
                        transcript.update { (it + data).takeLast(64000) }
                    }
                } finally { shell.disconnect() }
            } catch (e: CancellationException) { throw e }
            catch (e: Exception) { failure.value = e.message.orEmpty() }
            finally { connected.value = false }
        }
    }

    fun send(text: String) {
        val shell = channel ?: return
        scope.launch(Dispatchers.IO) {
            writes.withLock {
                try {
                    check(shell.isConnected)
                    shell.outputStream.apply { write(text.toByteArray()); flush() }
                } catch (e: Exception) { failure.value = e.message.orEmpty() }
            }
        }
    }

    fun close() {
        channel?.disconnect()
        reader?.cancel()
    }
}
