package dev.itszain.termuxfilemanager.data

import android.content.Context
import com.jcraft.jsch.*
import dev.itszain.termuxfilemanager.AiSecureStore
import dev.itszain.termuxfilemanager.core.*
import dev.itszain.termuxfilemanager.features.Secrets
import kotlinx.coroutines.*
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import okio.ByteString.Companion.toByteString
import org.json.JSONArray
import org.json.JSONObject
import java.io.ByteArrayOutputStream
import java.io.InputStream
import java.util.UUID

data class ServerProfile(
    val id: String = UUID.randomUUID().toString(), val name: String = "", val host: String = "",
    val port: Int = 22, val user: String = "", val directory: String = "~/",
    val fingerprint: String = "", val autoConnect: Boolean = false
) {
    val address get() = "$user@$host:$port"

    fun validate() {
        require(host.matches(Regex("[a-zA-Z0-9_][a-zA-Z0-9_.:-]*")) || host.matches(Regex(":[a-fA-F0-9:]+")))
        require(user.matches(Regex("[a-zA-Z0-9_][a-zA-Z0-9_.-]*")) && port in 1..65535)
        require(directory.startsWith("/") || directory.startsWith("~/"))
        require('\u0000' !in directory && '\n' !in directory)
    }

    fun json() = JSONObject().put("id", id).put("name", name).put("host", host)
        .put("port", port).put("user", user).put("directory", directory)
        .put("fingerprint", fingerprint).put("auto", autoConnect)

    companion object {
        fun parse(input: String): ServerProfile {
            val parts = input.trim().split(Regex("\\s+")).toMutableList()
            if (parts.first() == "ssh") parts.removeAt(0)
            val portFlag = parts.indexOf("-p")
            val explicit = if (portFlag >= 0) {
                require(portFlag + 1 < parts.size)
                parts.removeAt(portFlag)
                parts.removeAt(portFlag).toInt()
            } else null
            val target = parts.single()
            val match = Regex("""([\w.-]+)@(\[[0-9a-fA-F:]+]|[\w.-]+)(?::(\d+))?""").matchEntire(target)
                ?: error("ssh user@host -p 22")
            val (user, host, port) = match.destructured
            require(explicit == null || port.isEmpty())
            return ServerProfile(user = user, host = host.removeSurrounding("[", "]"),
                port = explicit ?: port.toIntOrNull() ?: 22).also { it.validate() }
        }
    }
}

class ServerStore(private val context: Context) {
    private val prefs = context.getSharedPreferences("ssh_workspaces", 0)
    val activeId get() = prefs.getString("active", "").orEmpty()
    fun select(id: String) { check(prefs.edit().putString("active", id).commit()) }
    fun all(): List<ServerProfile> {
        val records = JSONArray(prefs.getString("servers", "[]"))
        return List(records.length()) {
            val row = records.getJSONObject(it)
            ServerProfile(row.getString("id"), row.getString("name"), row.getString("host"), row.getInt("port"),
                row.getString("user"), row.getString("directory"), row.getString("fingerprint"), row.optBoolean("auto"))
        }
    }
    fun credentials(id: String) = JSONObject(AiSecureStore.getKey(context, "ssh_$id"))
    fun save(profile: ServerProfile, auth: JSONObject) {
        profile.validate()
        require(profile.fingerprint.isNotEmpty())
        AiSecureStore.saveKey(context, "ssh_" + profile.id, auth.toString())
        store(all().filterNot { it.id == profile.id } + profile)
    }
    fun delete(id: String) {
        require(id != activeId)
        store(all().filterNot { it.id == id })
        AiSecureStore.saveKey(context, "ssh_$id", "")
    }
    private fun store(list: List<ServerProfile>) {
        check(prefs.edit().putString("servers", JSONArray(list.map { it.json() }).toString()).commit())
    }
}

class VerifyHost(val fingerprint: String) : Exception(fingerprint)
data class ConnectionState(val online: Boolean = false, val latency: Long = 0, val error: String = "")

/** Pins the key before any SSH authentication exchange. Never accepts changed keys. */
class SshConnection(val profile: ServerProfile, private val credentials: () -> JSONObject) {
    @Volatile var paused = false
    private var session: Session? = null
    private val mutex = Mutex()
    val state = MutableStateFlow(ConnectionState())

    private fun connect(): Session {
        profile.validate()
        val ssh = JSch()
        var observed = ""
        val repository = ssh.hostKeyRepository
        ssh.hostKeyRepository = object : HostKeyRepository by repository {
            override fun check(host: String, key: ByteArray): Int {
                observed = "SHA256:" + key.toByteString().sha256().base64().trimEnd('=')
                return if (observed == profile.fingerprint) HostKeyRepository.OK else HostKeyRepository.CHANGED
            }
        }
        val auth = credentials()
        val key = auth.optString("key")
        val password = auth.optString("password")
        val passphrase = auth.optString("passphrase")
        if (key.isNotBlank()) ssh.addIdentity("workspace", key.trim().plus("\n").toByteArray(), null,
            passphrase.takeIf(String::isNotEmpty)?.toByteArray())
        val client = ssh.getSession(profile.user, profile.host, profile.port)
        // Android lacks the Java 15 multi-release JSch EdDSA implementation.
        // Keep existing ECDSA/RSA pins stable on hosts offering multiple keys.
        client.setConfig("ssh-ed25519", com.jcraft.jsch.bc.SignatureEd25519::class.java.name)
        val algorithms = client.getConfig("server_host_key").split(",")
        client.setConfig("server_host_key", (algorithms - "ssh-ed25519" + "ssh-ed25519").joinToString(","))
        client.setConfig("StrictHostKeyChecking", "yes")
        client.setConfig("PreferredAuthentications", "publickey,password")
        client.serverAliveInterval = 15000
        if (password.isNotEmpty()) client.setPassword(password)
        try {
            client.connect(15000)
        } catch (e: Exception) {
            client.disconnect()
            if (observed.isNotBlank() && observed != profile.fingerprint) {
                if (profile.fingerprint.isEmpty()) throw VerifyHost(observed)
                error("SSH host key changed · $observed")
            }
            throw e
        }
        return client
    }

    suspend fun open(): Session = withContext(Dispatchers.IO) {
        mutex.withLock {
            check(!paused) { "SSH · " + profile.host + " · offline" }
            session?.takeIf { it.isConnected } ?: try {
                val start = System.nanoTime()
                connect().also {
                    session = it
                    state.value = ConnectionState(true, (System.nanoTime() - start) / 1000000)
                }
            } catch (e: Exception) {
                state.value = ConnectionState(error = Secrets.mask(e.message.orEmpty()))
                throw e
            }
        }
    }

    suspend fun close() = withContext(Dispatchers.IO) {
        mutex.withLock {
            session?.disconnect()
            session = null
            state.value = ConnectionState()
        }
    }

    private fun InputStream.drain(): String {
        val buffer = ByteArray(16384)
        val out = ByteArrayOutputStream()
        while (true) {
            val n = read(buffer)
            if (n < 0) break
            check(out.size() + n <= 8 * 1024 * 1024) { "SSH response exceeds 8 MiB" }
            out.write(buffer, 0, n)
        }
        return out.toString("UTF-8")
    }

    suspend fun exec(command: String, input: String? = null, timeout: Long = 35000): CommandResult =
        withContext(Dispatchers.IO) {
            val socket = open()
            val channel = socket.openChannel("exec") as ChannelExec
            channel.setCommand(command)
            channel.setInputStream(input.orEmpty().byteInputStream())
            val stdout = channel.inputStream
            val stderr = channel.errStream
            try {
                withTimeoutOrNull(timeout) {
                    channel.connect(15000)
                    val output = async { stdout.drain() }
                    val errors = async { stderr.drain() }
                    try {
                        while (!channel.isClosed) delay(20)
                        check(channel.exitStatus >= 0) { "SSH interrupted. Check command status before retrying." }
                        CommandResult(0, output.await(), errors.await(), channel.exitStatus)
                    } finally {
                        channel.disconnect()
                    }
                } ?: throw java.net.SocketTimeoutException("SSH timed out. Check command status before retrying.")
            } finally {
                channel.disconnect()
                if (!socket.isConnected) state.value = ConnectionState(error = "SSH disconnected")
            }
        }

    suspend fun probe(): String {
        paused = false
        val started = System.nanoTime()
        val result = exec("python3 -I -c " + shellQuote(
            "import platform,sys,sqlite3,shutil; print(platform.platform(), sys.version.split()[0], " +
                "'tmux' if shutil.which('tmux') else '', 'systemd' if shutil.which('systemd-run') else ''); sys.exit(sys.version_info < (3,10))"))
        check(result.exitCode == 0) { "Python 3.10+ / SQLite · " + result.stderr.take(240) }
        state.value = ConnectionState(true, (System.nanoTime() - started) / 1000000)
        return result.stdout.trim()
    }
}

interface WorkspaceProvider : CommandGateway {
    val files: FileRepository
    val directory: String
}

class LocalWorkspaceProvider(context: Context, termux: TermuxGateway, commands: CommandGateway) :
    WorkspaceProvider, CommandGateway by commands {
    override val files = TermuxFileRepository(context, termux)
    override val directory = "~/"
}

class RemoteWorkspaceProvider(context: Context, val ssh: SshConnection, private val dao: AppDao,
                              private val scope: CoroutineScope) : WorkspaceProvider {
    override val files = TermuxFileRepository(context, this)
    override val directory = ssh.profile.directory

    private fun invocation(spec: CommandSpec): String {
        val dir = spec.workdir.ifBlank { directory }
        val cd = if (dir.startsWith("~/")) "\"\$HOME\"/" + shellQuote(dir.drop(2)) else shellQuote(dir)
        if (spec.kind == "files") {
            require(spec.executable == "\$PREFIX/bin/python" && spec.arguments.first() == "-c")
            return "TFM_REMOTE=1 python3 -I " + spec.arguments.joinToString(" ") { shellQuote(it) }
        }
        require(spec.kind !in setOf("opencode", "workspace")) { "Local integration unavailable on SSH" }
        return "cd $cd && exec /bin/sh -c " + shellQuote(spec.command)
    }

    private suspend fun run(spec: CommandSpec, id: Long, timeout: Long): CommandResult {
        try {
            val result = ssh.exec(invocation(spec), spec.stdin, timeout).copy(id = id)
            if (id != 0L) dao.completeCommand(id, if (result.exitCode == 0) "complete" else "failed",
                Secrets.mask(result.stdout), Secrets.mask(result.stderr), result.exitCode, System.currentTimeMillis())
            return result
        } catch (e: Exception) {
            if (id != 0L) withContext(NonCancellable) {
                dao.completeCommand(id, "failed", "", Secrets.mask(e.message.orEmpty()), -1, System.currentTimeMillis())
            }
            throw e
        }
    }

    private suspend fun record(spec: CommandSpec) = dao.insertCommand(CommandRecord(ownerId = spec.ownerId,
        label = spec.label, command = Secrets.mask(spec.command), workdir = spec.workdir, kind = spec.kind))

    override suspend fun execute(spec: CommandSpec, timeoutMs: Long) =
        run(spec, if (spec.kind == "files") 0 else record(spec), timeoutMs)

    override suspend fun submit(spec: CommandSpec): Long {
        val id = record(spec)
        scope.launch { runCatching { run(spec, id, 24 * 3600_000L) } }
        return id
    }
}
