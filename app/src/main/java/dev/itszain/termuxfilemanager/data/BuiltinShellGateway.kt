package dev.itszain.termuxfilemanager.data

import android.content.Context
import android.os.Build
import dev.itszain.termuxfilemanager.core.CommandGateway
import dev.itszain.termuxfilemanager.core.CommandResult
import dev.itszain.termuxfilemanager.core.CommandSpec
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.async
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.flow.filterNotNull
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeoutOrNull
import java.io.File
import java.io.InputStream
import java.util.concurrent.ConcurrentHashMap

/**
 * Built-in Linux terminal. It runs a bundled static bash (from the APK native library
 * folder, which Android 10+ allows to execute) and falls back to the device shell
 * (Android sh/mksh + toybox). Commands run as the app's own user with an app-private
 * home folder. No extra app, no downloaded files and no proot layer.
 */
class BuiltinShellGateway(
    private val context: Context,
    private val dao: AppDao,
    private val scope: CoroutineScope,
    private val shellCandidates: List<String> = SHELL_CANDIDATES,
    private val bashPath: File? = defaultBash(context),
    val home: File = File(context.filesDir, "home")
) : CommandGateway {
    private val running = ConcurrentHashMap<Long, Process>()

    /** True when the bundled bash is present for this device ABI. */
    val hasBundledBash: Boolean get() = bashPath?.let { it.isFile && it.canExecute() } == true

    override suspend fun submit(spec: CommandSpec): Long {
        require(spec.command.isNotBlank() || spec.kind == "files") { "empty_command" }
        val id = dao.insertCommand(
            CommandRecord(
                ownerId = spec.ownerId,
                label = spec.label,
                command = spec.command,
                workdir = spec.workdir,
                kind = spec.kind
            )
        )
        scope.launch {
            try {
                val result = runProcess(spec, id)
                dao.completeCommand(
                    id,
                    if (result.exitCode == 0) "complete" else "failed",
                    result.stdout,
                    result.stderr,
                    result.exitCode,
                    System.currentTimeMillis()
                )
            } catch (cancelled: CancellationException) {
                throw cancelled
            } catch (error: Exception) {
                dao.completeCommand(
                    id,
                    "failed",
                    "",
                    error.message ?: "builtin_shell_error",
                    -1,
                    System.currentTimeMillis()
                )
            }
        }
        return id
    }

    override suspend fun execute(spec: CommandSpec, timeoutMs: Long): CommandResult {
        val id = submit(spec)
        val row = withTimeoutOrNull(timeoutMs) {
            dao.observeCommand(id).filterNotNull().first { it.completed != null }
        }
        if (row == null) {
            running.remove(id)?.let { process ->
                process.destroy()
                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) process.destroyForcibly()
            }
            dao.completeCommand(id, "failed", "", "timeout", -1, System.currentTimeMillis())
            return CommandResult(id, "", "timeout", -1)
        }
        return CommandResult(id, row.stdout, row.stderr, row.exitCode ?: -1)
    }

    private suspend fun runProcess(spec: CommandSpec, id: Long): CommandResult = withContext(Dispatchers.IO) {
        val shell = resolveShell() ?: error("builtin_shell_unavailable")
        prepareHome()
        val directory = resolveWorkdir(spec.workdir, home)
        val builder = ProcessBuilder(shellCommand(shell, spec.command))
            .directory(directory)
            .redirectErrorStream(false)
        builder.environment().apply {
            clear()
            putAll(buildEnv(home, context.cacheDir, shell.absolutePath, directory))
        }
        val process = builder.start()
        running[id] = process
        try {
            val stdin = spec.stdin
            if (stdin != null) {
                process.outputStream.use { it.write(stdin.toByteArray(Charsets.UTF_8)) }
            } else {
                runCatching { process.outputStream.close() }
            }
            coroutineScope {
                val stdout = async(Dispatchers.IO) { readLimited(process.inputStream) }
                val stderr = async(Dispatchers.IO) { readLimited(process.errorStream) }
                val exit = process.waitFor()
                CommandResult(id, stdout.await(), stderr.await(), exit)
            }
        } finally {
            running.remove(id)
            process.destroy()
        }
    }

    private fun resolveShell(): File? =
        bashPath?.takeIf { it.isFile && it.canExecute() } ?: resolveShell(shellCandidates)

    /** Adds a home/bin/bash launcher so scripts and the shell button can call bash by name. */
    private fun prepareHome() {
        home.mkdirs()
        val bash = bashPath ?: return
        if (!bash.isFile || !bash.canExecute()) return
        val bin = File(home, "bin").apply { mkdirs() }
        val launcher = File(bin, "bash")
        val script = "#!/system/bin/sh\nexec '" + bash.absolutePath + "' --noprofile --norc \"\$@\"\n"
        if (!launcher.exists() || launcher.readText() != script) {
            launcher.writeText(script)
            launcher.setExecutable(true, false)
        }
    }

    private fun readLimited(stream: InputStream): String {
        val text = StringBuilder()
        val buffer = CharArray(8192)
        var kept = 0
        stream.bufferedReader().use { reader ->
            while (true) {
                val count = reader.read(buffer)
                if (count < 0) break
                if (kept < MAX_OUTPUT_CHARS) {
                    val take = minOf(count, MAX_OUTPUT_CHARS - kept)
                    text.append(buffer, 0, take)
                    kept += take
                }
            }
        }
        return text.toString()
    }

    companion object {
        val SHELL_CANDIDATES = listOf("/system/bin/sh", "/system/bin/mksh", "/system/bin/bash", "/bin/sh")
        const val TERMUX_HOME = "/data/data/com.termux/files/home"
        const val MAX_OUTPUT_CHARS = 200_000

        fun resolveShell(candidates: List<String> = SHELL_CANDIDATES): File? =
            candidates.map(::File).firstOrNull { it.isFile && it.canExecute() }

        /** The bundled bash is shipped as libbash.so, so Android extracts it as executable. */
        fun defaultBash(context: Context): File? {
            val dir = runCatching { context.applicationInfo.nativeLibraryDir }.getOrNull() ?: return null
            return File(dir, "libbash.so").takeIf { it.isFile }
        }

        fun isBash(shell: File): Boolean = shell.name == "libbash.so" || shell.name.startsWith("bash")

        fun shellCommand(shell: File, command: String): List<String> =
            if (isBash(shell)) listOf(shell.absolutePath, "--noprofile", "--norc", "-c", command)
            else listOf(shell.absolutePath, "-c", command)

        /** Maps Termux-style paths ("~/", Termux home) to the built-in home folder. */
        fun resolveWorkdir(workdir: String, home: File): File {
            val root = home.absoluteFile
            val raw = workdir.trim()
            val mapped = when {
                raw.isBlank() || raw == "~" || raw == "~/" -> root.path
                raw.startsWith("~/") -> File(root, raw.removePrefix("~/")).path
                raw == TERMUX_HOME -> root.path
                raw.startsWith("$TERMUX_HOME/") -> File(root, raw.removePrefix("$TERMUX_HOME/")).path
                else -> raw
            }
            val directory = File(mapped)
            return when {
                mapped == root.path || mapped.startsWith(root.path + File.separator) -> {
                    if (!directory.exists()) directory.mkdirs()
                    directory
                }
                directory.isDirectory -> directory
                else -> root.also { it.mkdirs() }
            }
        }

        fun buildEnv(home: File, tmp: File, shellPath: String, workdir: File): Map<String, String> = mapOf(
            "HOME" to home.absolutePath,
            "PWD" to workdir.absolutePath,
            "PATH" to "${home.absolutePath}/bin:/system/bin:/system/xbin:/vendor/bin:/product/bin:/bin:/usr/bin",
            "TMPDIR" to tmp.absolutePath,
            "SHELL" to shellPath,
            "TERM" to "dumb",
            "LANG" to "C.UTF-8"
        )
    }
}
