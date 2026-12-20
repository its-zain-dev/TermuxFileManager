package dev.itszain.termuxfilemanager.data

import android.content.Context
import android.os.Build
import dev.itszain.termuxfilemanager.AiSecureStore
import dev.itszain.termuxfilemanager.BackgroundWorkCoordinator
import dev.itszain.termuxfilemanager.R
import dev.itszain.termuxfilemanager.core.CommandResult
import dev.itszain.termuxfilemanager.core.CommandSpec
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import okhttp3.Credentials
import okhttp3.OkHttpClient
import okhttp3.Request
import org.json.JSONObject
import java.util.concurrent.TimeUnit

data class OpenCodeStatus(
    val supported: Boolean = true,
    val supportReason: String = "",
    val installed: Boolean = false,
    val compatible: Boolean = true,
    val version: String = "",
    val running: Boolean = false,
    val url: String = "",
    val checked: Boolean = false,
    val message: String = "",
    val remote: Boolean = false
)

data class OpenCodeConnection(val url: String, val password: String, val remote: Boolean = false)

/**
 * Owns the Termux side of OpenCode: optional Termux/Bionic package management,
 * background service control, pairing links and model discovery.
 *
 * The service password is stored encrypted with Android Keystore via AiSecureStore
 * (never in plaintext SharedPreferences). Shell commands for installing/updating the
 * optional third-party repository are exposed for explicit user review before running.
 */
class OpenCodeManager(private val context: Context, private val gateway: TermuxGateway) {
    companion object {
        const val TERMUX_HOME = "/data/data/com.termux/files/home"
        const val REPO_URL = "https://bd-loser.github.io/opencode-bionic"
        private const val SECRET_KEY_ID = "opencode_conn_pw"
        private const val REMOTE_SECRET_KEY_ID = "opencode_remote_pw"
        private const val REMOTE_ENABLED = "opencode_remote_enabled"
        private const val REMOTE_URL = "opencode_remote_url"
        private const val INFERENCE_WORKSPACE = "$TERMUX_HOME/.local/share/tfm-opencode-inference"
        private const val OWNER = "opencode"
        private const val INSTALL_TIMEOUT = 20 * 60_000L
        private const val VERIFY_COMMAND_TIMEOUT = 60_000L
        private const val SERVICE_COMMAND_TIMEOUT = 150_000L
        private const val CONNECTION_CACHE_MS = 15 * 60_000L
        private const val REFRESH_CACHE_MS = 60_000L
        private const val MODELS_CACHE_MS = 10 * 60_000L
        private const val PAIR_CACHE_MS = 7L * 24 * 60 * 60 * 1000
        private val MODEL_PATTERN = Regex("""^[A-Za-z0-9_.@:-]+/[A-Za-z0-9_.@:#-]+$""")
        private val VERSION_PATTERN = Regex("""v?(\d+)\.""")

        fun absoluteWorkdir(path: String): String {
            val raw = path.trim().ifBlank { "~/" }
            return when {
                raw == "~" -> TERMUX_HOME
                raw.startsWith("~/") -> TERMUX_HOME + raw.substring(1)
                raw.startsWith("/") -> raw
                else -> "$TERMUX_HOME/$raw"
            }
        }

        /**
         * Validates and normalizes a remote OpenCode server address. Remote traffic must use
         * HTTPS; plain HTTP is only accepted for loopback hosts (local service or SSH tunnel).
         */
        fun normalizeRemoteUrl(raw: String): String {
            val trimmed = raw.trim().trimEnd('/')
            require(trimmed.isNotBlank()) { "opencode_remote_invalid_url" }
            val uri = runCatching { java.net.URI(trimmed) }.getOrNull()
                ?: throw IllegalArgumentException("opencode_remote_invalid_url")
            val scheme = uri.scheme?.lowercase().orEmpty()
            val host = uri.host?.lowercase().orEmpty()
            require((scheme == "https" || scheme == "http") && host.isNotBlank()) { "opencode_remote_invalid_url" }
            require(uri.rawUserInfo == null) { "opencode_remote_invalid_url" }
            require(uri.rawQuery == null && uri.rawFragment == null) { "opencode_remote_invalid_url" }
            require(uri.port == -1 || uri.port in 1..65535) { "opencode_remote_invalid_url" }
            val lowerHost = host.lowercase()
            val loopback = lowerHost == "127.0.0.1" || lowerHost == "localhost" || lowerHost == "::1" || lowerHost == "[::1]"
            if (scheme == "http" && !loopback) throw IllegalArgumentException("opencode_remote_insecure")
            val hostPart = if (lowerHost.contains(':') && !lowerHost.startsWith("[")) "[$lowerHost]" else lowerHost
            val portPart = if (uri.port != -1) ":${uri.port}" else ""
            val path = uri.rawPath.orEmpty().trimEnd('/')
            return "$scheme://$hostPart$portPart$path"
        }
    }

    private enum class RemoteProbe { ONLINE, UNAUTHORIZED, UNREACHABLE }

    private val prefs = AiSecureStore.settings(context)
    private val stateMutex = Mutex()
    private val installMutex = Mutex()
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private val probe = OkHttpClient.Builder()
        .connectTimeout(4, TimeUnit.SECONDS).readTimeout(4, TimeUnit.SECONDS).build()

    val status = MutableStateFlow(restoreStatus())
    @Volatile private var connectionCache: OpenCodeConnection? = null
    @Volatile private var connectionAt = 0L
    @Volatile private var lastVerifyAt = 0L
    @Volatile private var modelsCache: List<String> = emptyList()
    @Volatile private var modelsAt = 0L
    @Volatile private var installing = false
    @Volatile private var inferenceWorkspaceReady = false

    fun isSupported(): Boolean = Build.VERSION.SDK_INT >= 29 && isArm64()
    fun supportReason(): String = when {
        Build.VERSION.SDK_INT < 29 -> "opencode_unsupported_android"
        !isArm64() -> "opencode_unsupported_cpu"
        else -> ""
    }
    private fun isArm64() = Build.SUPPORTED_ABIS.any { it.equals("arm64-v8a", ignoreCase = true) }

    private fun restoreStatus(): OpenCodeStatus {
        if (isRemoteActive()) {
            return OpenCodeStatus(
                supported = true, installed = true, compatible = true,
                remote = true, url = remoteUrl(), checked = false
            )
        }
        val base = OpenCodeStatus(supported = isSupported(), supportReason = supportReason())
        if (!base.supported) return base
        val version = prefs.getString("opencode_version", "").orEmpty()
        if (version.isBlank()) return base
        return base.copy(installed = true, compatible = isCompatible(version), version = version, checked = true)
    }

    private fun isCompatible(version: String): Boolean =
        VERSION_PATTERN.find(version)?.groupValues?.get(1)?.toIntOrNull()?.let { it >= 2 } ?: true

    private fun persistVersion(version: String) {
        prefs.edit().putString("opencode_version", version).apply()
    }

    private val verifyScript = listOf(
        "V=\"\$(opencode --version 2>/dev/null | head -n1)\"",
        "U=\"\$(opencode service status 2>/dev/null | grep -oE 'https?://[^ ]+' | head -n1)\"",
        "echo \"ver=\$V\"",
        "echo \"url=\$U\"",
        "[ -n \"\$V\" ]"
    ).joinToString("\n")

    fun installCommandPreview(): String = repoSetup() + "\n" + listOf(
        "pkg update -y",
        "BIN=\"\$(command -v opencode || true)\"",
        "if [ -n \"\$BIN\" ] && ! dpkg -S \"\$BIN\" >/dev/null 2>&1; then rm -f \"\$BIN\"; fi",
        "pkg install -y opencode",
        "opencode --version"
    ).joinToString("\n")

    fun upgradeCommandPreview(): String = repoSetup() + "\npkg update -y && pkg upgrade -y opencode"

    suspend fun refresh(force: Boolean = false): OpenCodeStatus {
        if (installing) return status.value
        return stateMutex.withLock {
            val now = System.currentTimeMillis()
            if (!force && status.value.checked && now - lastVerifyAt < REFRESH_CACHE_MS) return@withLock status.value
            if (isRemoteActive()) verifyRemote() else verifyNow()
        }
    }

    suspend fun connection(force: Boolean = false): OpenCodeConnection {
        if (isRemoteActive()) return remoteConnectionChecked(force)
        check(isSupported()) { supportReason() }
        val now = System.currentTimeMillis()
        connectionCache?.let { if (!force && now - connectionAt < CONNECTION_CACHE_MS) return it }
        if (!force) storedConnection()?.let { stored ->
            connectionCache = stored
            connectionAt = now
            verifyStored(stored)
            return stored
        }
        return stateMutex.withLock { connectionLocked(force) }
    }

    fun invalidate() {
        connectionCache = null
        connectionAt = 0
        // A remote server password belongs to the user's configuration; only drop cached state.
        if (isRemoteActive()) return
        clearStoredConnection()
    }

    suspend fun models(force: Boolean = false): List<String> = stateMutex.withLock {
        val now = System.currentTimeMillis()
        if (isRemoteActive()) {
            if (!force && modelsCache.isNotEmpty() && now - modelsAt < MODELS_CACHE_MS) return@withLock modelsCache
            val connection = remoteConnection() ?: throw IllegalStateException("opencode_remote_not_configured")
            val found = remoteModels(connection)
            if (found.isNotEmpty()) {
                modelsCache = found
                modelsAt = now
            }
            return@withLock found
        }
        check(isSupported()) { supportReason() }
        if (!force && modelsCache.isNotEmpty() && now - modelsAt < MODELS_CACHE_MS) return@withLock modelsCache
        val current = if (!status.value.checked) verifyNow() else status.value
        check(current.installed) { "opencode_not_installed" }
        check(current.compatible) { "opencode_unsupported_version" }
        val result = run("opencode models 2>/dev/null", 120_000)
        val found = result.stdout.lineSequence().map { it.trim() }.filter { MODEL_PATTERN.matches(it) }.distinct().toList()
        if (found.isNotEmpty()) {
            modelsCache = found
            modelsAt = now
        }
        found
    }

    /**
     * Creates an isolated project for TFM's inference-only sessions.
     * OpenCode 2.2.3+ is required because older clients ignore MCP/plugin/skill policies.
     */
    suspend fun inferenceWorkspace(): String {
        check(!isRemoteActive()) { "opencode_inference_requires_local_runtime" }
        val current = status.value
        check(current.installed && current.compatible) { "opencode_not_installed" }
        check(supportsInferencePolicies(current.version)) { "opencode_inference_requires_2_2_3" }
        if (inferenceWorkspaceReady) return INFERENCE_WORKSPACE

        val config = """
            {
              "${'
              "snapshots": false,
              "plugins": ["-*"],
              "policies": [
                { "action": "tool.use", "resource": "*", "effect": "deny" },
                { "action": "mcp.use", "resource": "*", "effect": "deny" },
                { "action": "skill.use", "resource": "*", "effect": "deny" }
              ]
            }
        """.trimIndent()
        val command = "mkdir -p \"$INFERENCE_WORKSPACE\" && cat > \"$INFERENCE_WORKSPACE/opencode.json\" <<'TFM_OPENCODE_CONFIG'\n$config\nTFM_OPENCODE_CONFIG"
        val result = run(command, 30_000)
        check(result.exitCode == 0) { "opencode_inference_config_failed" }
        inferenceWorkspaceReady = true
        return INFERENCE_WORKSPACE
    }

    private fun supportsInferencePolicies(version: String): Boolean {
        val match = Regex("""v?(\d+)\.(\d+)\.(\d+)""").find(version) ?: return false
        val major = match.groupValues[1].toIntOrNull() ?: return false
        val minor = match.groupValues[2].toIntOrNull() ?: return false
        val patch = match.groupValues[3].toIntOrNull() ?: return false
        return major > 2 || (major == 2 && (minor > 2 || (minor == 2 && patch >= 3)))
    }

    suspend fun pairUrl(): String = stateMutex.withLock {
        if (isRemoteActive()) {
            return@withLock remoteConnection()?.url ?: throw IllegalStateException("opencode_remote_not_configured")
        }
        val connection = connectionLocked(false)
        val result = run("opencode pair 2>&1 | grep -oE 'https?://[^ ]+/auth/connect/[A-Za-z0-9_-]+' | head -n1", 90_000, secret = true)
        val link = result.stdout.lineSequence().map { it.trim() }.firstOrNull { it.contains("/auth/connect/") }
        check(!link.isNullOrBlank()) { "opencode_pair_failed" }
        prefs.edit().putLong("opencode_paired_at", System.currentTimeMillis()).putString("opencode_url", connection.url).apply()
        link
    }

    fun pairedRecently(): Boolean =
        prefs.getLong("opencode_paired_at", 0) > System.currentTimeMillis() - PAIR_CACHE_MS

    fun storedUrl(): String = prefs.getString("opencode_url", "").orEmpty()

    // --- Remote OpenCode server (OpenCode running on another machine) ---

    fun remoteEnabled(): Boolean = prefs.getBoolean(REMOTE_ENABLED, false)

    fun remoteUrl(): String = prefs.getString(REMOTE_URL, "").orEmpty()

    fun remotePassword(): String =
        runCatching { AiSecureStore.getKey(context, REMOTE_SECRET_KEY_ID) }.getOrDefault("")

    fun isRemoteActive(): Boolean = remoteEnabled() && remoteUrl().isNotBlank()

    fun remoteConnection(): OpenCodeConnection? {
        if (!isRemoteActive()) return null
        return OpenCodeConnection(remoteUrl().trimEnd('/'), remotePassword(), remote = true)
    }

    /**
     * Validates, probes and persists a remote OpenCode server. The server must answer the
     * OpenCode v2 API with the supplied password (if any) before the app switches to it.
     */
    suspend fun configureRemote(url: String, password: String): OpenCodeStatus {
        val normalized = normalizeRemoteUrl(url)
        val connection = OpenCodeConnection(normalized, password.trim(), remote = true)
        when (probeRemote(connection)) {
            RemoteProbe.UNAUTHORIZED -> throw IllegalStateException("opencode_auth_failed")
            RemoteProbe.UNREACHABLE -> throw IllegalStateException("opencode_remote_unreachable")
            RemoteProbe.ONLINE -> Unit
        }
        runCatching { AiSecureStore.saveKey(context, REMOTE_SECRET_KEY_ID, connection.password) }
            .onFailure { throw IllegalStateException("opencode_remote_storage_failed") }
        prefs.edit().putString(REMOTE_URL, normalized).putBoolean(REMOTE_ENABLED, true).apply()
        connectionCache = null
        connectionAt = 0
        modelsCache = emptyList()
        modelsAt = 0
        lastVerifyAt = System.currentTimeMillis()
        val next = OpenCodeStatus(
            supported = true, installed = true, compatible = true, remote = true,
            running = true, url = normalized, checked = true, message = "opencode_remote_connected"
        )
        status.value = next
        return next
    }

    /** Disables remote mode and wipes the stored remote password; the URL is kept for convenience. */
    fun disableRemote() {
        prefs.edit().putBoolean(REMOTE_ENABLED, false).apply()
        runCatching { AiSecureStore.saveKey(context, REMOTE_SECRET_KEY_ID, "") }
        connectionCache = null
        connectionAt = 0
        modelsCache = emptyList()
        modelsAt = 0
        lastVerifyAt = 0
        status.value = restoreStatus()
    }

    private suspend fun verifyRemote(): OpenCodeStatus {
        val connection = remoteConnection()
        if (connection == null) {
            status.value = restoreStatus()
            return status.value
        }
        val alive = probeRemote(connection) == RemoteProbe.ONLINE
        val next = OpenCodeStatus(
            supported = true, installed = true, compatible = true, remote = true,
            running = alive, url = connection.url, checked = true,
            message = if (alive) "" else "opencode_remote_unreachable"
        )
        lastVerifyAt = System.currentTimeMillis()
        if (!alive) {
            connectionCache = null
            connectionAt = 0
        }
        status.value = next
        return next
    }

    private suspend fun remoteConnectionChecked(force: Boolean): OpenCodeConnection {
        val now = System.currentTimeMillis()
        connectionCache?.let { if (it.remote && !force && now - connectionAt < CONNECTION_CACHE_MS) return it }
        val remote = remoteConnection() ?: throw IllegalStateException("opencode_remote_not_configured")
        return when (probeRemote(remote)) {
            RemoteProbe.ONLINE -> {
                connectionCache = remote
                connectionAt = now
                status.value = status.value.copy(
                    supported = true, installed = true, compatible = true, remote = true,
                    running = true, url = remote.url, checked = true, message = ""
                )
                remote
            }
            RemoteProbe.UNAUTHORIZED -> throw IllegalStateException("opencode_auth_failed")
            RemoteProbe.UNREACHABLE -> {
                connectionCache = null
                connectionAt = 0
                status.value = status.value.copy(running = false, checked = true)
                throw IllegalStateException("opencode_remote_unreachable")
            }
        }
    }

    private suspend fun probeRemote(connection: OpenCodeConnection): RemoteProbe = withContext(Dispatchers.IO) {
        val builder = Request.Builder()
            .url(connection.url + "/api/model/default")
            .header("Accept", "application/json")
        if (connection.password.isNotBlank()) {
            builder.header("Authorization", Credentials.basic("opencode", connection.password))
        }
        val response = try { probe.newCall(builder.build()).execute() } catch (_: Exception) {
            return@withContext RemoteProbe.UNREACHABLE
        }
        response.use {
            if (it.code == 401 || it.code == 403) return@withContext RemoteProbe.UNAUTHORIZED
            if (!it.isSuccessful) return@withContext RemoteProbe.UNREACHABLE
            val body = runCatching { JSONObject(it.body?.string().orEmpty()) }.getOrNull()
                ?: return@withContext RemoteProbe.UNREACHABLE
            if (body.has("data") || body.has("location")) RemoteProbe.ONLINE else RemoteProbe.UNREACHABLE
        }
    }

    private suspend fun remoteModels(connection: OpenCodeConnection): List<String> = withContext(Dispatchers.IO) {
        runCatching {
            val builder = Request.Builder()
                .url(connection.url + "/api/model")
                .header("Accept", "application/json")
            if (connection.password.isNotBlank()) {
                builder.header("Authorization", Credentials.basic("opencode", connection.password))
            }
            probe.newCall(builder.build()).execute().use { response ->
                if (!response.isSuccessful) return@use emptyList<String>()
                val array = JSONObject(response.body?.string().orEmpty()).optJSONArray("data")
                    ?: return@use emptyList<String>()
                buildList<String> {
                    for (index in 0 until array.length()) {
                        val item = array.optJSONObject(index) ?: continue
                        val provider = item.optString("providerID")
                        val id = item.optString("modelID").ifBlank { item.optString("id") }
                        if (provider.isNotBlank() && id.isNotBlank()) add("$provider/$id")
                    }
                }.distinct()
            }
        }.getOrDefault(emptyList())
    }

    private suspend fun verifyNow(): OpenCodeStatus {
        val base = OpenCodeStatus(supported = isSupported(), supportReason = supportReason())
        if (!base.supported) {
            status.value = base.copy(checked = true)
            return status.value
        }
        val previous = status.value
        val verified = try { run(verifyScript, VERIFY_COMMAND_TIMEOUT) }
        catch (cancelled: kotlinx.coroutines.CancellationException) { throw cancelled }
        catch (_: Exception) {
            status.value = previous.copy(checked = true)
            return status.value
        }
        if (verified.exitCode != 0) {
            connectionCache = null
            connectionAt = 0
            clearStoredConnection()
            val next = base.copy(checked = true)
            persistVersion("")
            lastVerifyAt = System.currentTimeMillis()
            status.value = next
            return next
        }
        val stdout = verified.stdout
        val version = stdout.lineSequence().firstOrNull { it.startsWith("ver=") }?.removePrefix("ver=")?.trim().orEmpty()
        val url = stdout.lineSequence().firstOrNull { it.startsWith("url=") }?.removePrefix("url=")?.trim().orEmpty()
        if (url.isBlank()) connectionCache = null
        val next = base.copy(
            installed = true, compatible = isCompatible(version), version = version,
            running = url.isNotBlank(), url = url, checked = true
        )
        persistVersion(version)
        lastVerifyAt = System.currentTimeMillis()
        status.value = next
        return next
    }

    suspend fun install(): OpenCodeStatus = installMutex.withLock {
        installing = true
        BackgroundWorkCoordinator.beginTask(
            context, "opencode-install", "opencode",
            context.getString(R.string.opencode_install),
            context.getString(R.string.opencode_installing)
        )
        try {
            val base = status.value
            check(base.supported) { base.supportReason }
            val existing = if (base.checked && base.version.isNotBlank()) base else verifyNow()
            val owned = existing.installed && run(
                "dpkg -S \"\$(command -v opencode)\" >/dev/null 2>&1 && echo yes || echo no", 30_000
            ).stdout.trim() == "yes"
            if (existing.installed && existing.compatible && owned) {
                return@withLock existing.copy(message = "opencode_already_installed")
            }
            status.value = existing.copy(checked = true, message = "opencode_installing")
            val result = run(installCommandPreview(), INSTALL_TIMEOUT)
            check(result.exitCode == 0) { "opencode_install_failed" }
            dropConnection()
            modelsCache = emptyList()
            modelsAt = 0
            val next = verifyNow()
            check(next.installed && next.compatible) { "opencode_install_failed" }
            next.copy(message = "opencode_installed")
        } finally {
            installing = false
            BackgroundWorkCoordinator.finishTask(context, "opencode-install")
        }
    }

    suspend fun upgrade(): OpenCodeStatus = installMutex.withLock {
        installing = true
        BackgroundWorkCoordinator.beginTask(
            context, "opencode-upgrade", "opencode",
            context.getString(R.string.opencode_update),
            context.getString(R.string.opencode_installing)
        )
        try {
            val current = if (status.value.checked && status.value.version.isNotBlank()) status.value else verifyNow()
            check(current.installed) { "opencode_not_installed" }
            status.value = current.copy(message = "opencode_installing")
            val result = run(upgradeCommandPreview(), INSTALL_TIMEOUT)
            check(result.exitCode == 0) { "opencode_install_failed" }
            dropConnection()
            modelsCache = emptyList()
            modelsAt = 0
            val next = verifyNow()
            check(next.installed && next.compatible) { "opencode_install_failed" }
            next.copy(message = "opencode_updated")
        } finally {
            installing = false
            BackgroundWorkCoordinator.finishTask(context, "opencode-upgrade")
        }
    }

    private fun repoSetup(): String = listOf(
        "set -e",
        "export DEBIAN_FRONTEND=noninteractive",
        "mkdir -p \"\$PREFIX/etc/apt/sources.list.d\" \"\$PREFIX/etc/apt/trusted.gpg.d\"",
        "curl -fsSL $REPO_URL/opencode-bionic.gpg -o \"\$PREFIX/etc/apt/trusted.gpg.d/opencode-bionic.gpg\"",
        "chmod 644 \"\$PREFIX/etc/apt/trusted.gpg.d/opencode-bionic.gpg\"",
        "echo 'deb [arch=aarch64] $REPO_URL stable main' > \"\$PREFIX/etc/apt/sources.list.d/opencode-bionic.list\""
    ).joinToString("\n")

    suspend fun restart(): OpenCodeStatus = installMutex.withLock {
        val current = status.value
        check(current.installed) { "opencode_not_installed" }
        run("opencode service restart >/dev/null 2>&1 || opencode service start >/dev/null 2>&1; opencode service status 2>/dev/null | head -n1", 120_000)
        dropConnection()
        stateMutex.withLock { verifyNow() }
    }

    suspend fun stopService(): OpenCodeStatus = installMutex.withLock {
        run("opencode service stop >/dev/null 2>&1 || true", 60_000)
        dropConnection()
        stateMutex.withLock { verifyNow() }
    }

    fun sessionFor(key: String): String = prefs.getString(sessionPref(key), "").orEmpty()
    fun saveSession(key: String, id: String) { prefs.edit().putString(sessionPref(key), id).apply() }
    fun forgetSession(key: String) { prefs.edit().remove(sessionPref(key)).apply() }
    private fun sessionPref(key: String) = "opencode_session_" + key.replace(Regex("[^A-Za-z0-9_.-]"), "_")

    private val serviceScript = listOf(
        "url=\"\$(opencode service status 2>/dev/null | grep -oE 'https?://[^ ]+' | head -n1)\"",
        "if [ -z \"\$url\" ]; then opencode service start >/dev/null 2>&1; sleep 2; url=\"\$(opencode service status 2>/dev/null | grep -oE 'https?://[^ ]+' | head -n1)\"; fi",
        "if [ -z \"\$url\" ]; then opencode service restart >/dev/null 2>&1; sleep 2; url=\"\$(opencode service status 2>/dev/null | grep -oE 'https?://[^ ]+' | head -n1)\"; fi",
        "if [ -z \"\$url\" ]; then exit 3; fi",
        "pwd=\"\$(opencode service get password 2>/dev/null)\"",
        "if [ -z \"\$pwd\" ]; then exit 4; fi",
        "echo \"url=\$url\"",
        "echo \"pwd=\$pwd\""
    ).joinToString("\n")

    private suspend fun connectionLocked(force: Boolean): OpenCodeConnection {
        val current = status.value
        check(current.installed) { "opencode_not_installed" }
        val now = System.currentTimeMillis()
        connectionCache?.let { if (!force && now - connectionAt < CONNECTION_CACHE_MS) return it }
        val result = run(serviceScript, SERVICE_COMMAND_TIMEOUT, secret = true)
        val url = result.stdout.lineSequence().firstOrNull { it.startsWith("url=") }?.removePrefix("url=")?.trim().orEmpty()
        val password = result.stdout.lineSequence().firstOrNull { it.startsWith("pwd=") }?.removePrefix("pwd=")?.trim().orEmpty()
        check(url.isNotBlank()) { "opencode_start_failed" }
        check(password.isNotBlank()) { "opencode_no_password" }
        val connection = OpenCodeConnection(url.trimEnd('/'), password)
        connectionCache = connection
        connectionAt = now
        storeConnection(connection)
        status.value = status.value.copy(running = true, url = connection.url, checked = true)
        return connection
    }

    private fun verifyStored(connection: OpenCodeConnection) {
        scope.launch {
            val alive = runCatching { probe.isAlive(connection) }.getOrDefault(false)
            if (alive) {
                connectedStatus(connection)
            } else {
                if (connectionCache == connection) dropConnection()
                runCatching { stateMutex.withLock { connectionLocked(true) } }
            }
        }
    }

    private fun connectedStatus(connection: OpenCodeConnection) {
        status.value = status.value.copy(running = true, url = connection.url, checked = true)
    }

    private fun OkHttpClient.isAlive(connection: OpenCodeConnection): Boolean =
        newCall(
            Request.Builder().url(connection.url + "/api/model/default")
                .header("Authorization", Credentials.basic("opencode", connection.password)).build()
        ).execute().use { it.code != 401 && it.code != 403 }

    private fun storedConnection(): OpenCodeConnection? {
        val url = prefs.getString("opencode_conn_url", "").orEmpty()
        // Migrate any legacy plaintext password from v0.6.1 into Android Keystore and wipe it.
        val legacyPlain = prefs.getString("opencode_conn_pw", "").orEmpty()
        if (legacyPlain.isNotBlank()) {
            runCatching { AiSecureStore.saveKey(context, SECRET_KEY_ID, legacyPlain) }
            prefs.edit().remove("opencode_conn_pw").apply()
        }
        val password = runCatching { AiSecureStore.getKey(context, SECRET_KEY_ID) }.getOrDefault("")
        if (url.isBlank() || password.isBlank()) return null
        return OpenCodeConnection(url, password)
    }

    private fun storeConnection(connection: OpenCodeConnection) {
        prefs.edit().putString("opencode_conn_url", connection.url).remove("opencode_conn_pw").apply()
        runCatching { AiSecureStore.saveKey(context, SECRET_KEY_ID, connection.password) }
    }

    private fun clearStoredConnection() {
        prefs.edit().remove("opencode_conn_url").remove("opencode_conn_pw").apply()
        runCatching { AiSecureStore.saveKey(context, SECRET_KEY_ID, "") }
    }

    private fun dropConnection() {
        connectionCache = null
        connectionAt = 0
        clearStoredConnection()
    }

    private suspend fun run(command: String, timeoutMs: Long = 120_000, secret: Boolean = false): CommandResult {
        val result = try {
            withContext(Dispatchers.IO) {
                gateway.execute(CommandSpec(command = command, workdir = "~/", label = "OpenCode", ownerId = OWNER, kind = "opencode"), timeoutMs)
            }
        } catch (timeout: kotlinx.coroutines.TimeoutCancellationException) {
            throw IllegalStateException("command_pending", timeout)
        }
        if (secret) runCatching { gateway.deleteCommand(result.id) }
        return result
    }
}
}schema": "https://opencode.ai/config.json",
              "snapshots": false,
              "plugins": ["-*"],
              "policies": [
                { "action": "tool.use", "resource": "*", "effect": "deny" },
                { "action": "mcp.use", "resource": "*", "effect": "deny" },
                { "action": "skill.use", "resource": "*", "effect": "deny" }
              ]
            }
        """.trimIndent()
        val command = "mkdir -p \"$INFERENCE_WORKSPACE\" && cat > \"$INFERENCE_WORKSPACE/opencode.json\" <<'TFM_OPENCODE_CONFIG'\n$config\nTFM_OPENCODE_CONFIG"
        val result = run(command, 30_000)
        check(result.exitCode == 0) { "opencode_inference_config_failed" }
        inferenceWorkspaceReady = true
        return INFERENCE_WORKSPACE
    }

    private fun supportsInferencePolicies(version: String): Boolean {
        val match = Regex("""v?(\d+)\.(\d+)\.(\d+)""").find(version) ?: return false
        val major = match.groupValues[1].toIntOrNull() ?: return false
        val minor = match.groupValues[2].toIntOrNull() ?: return false
        val patch = match.groupValues[3].toIntOrNull() ?: return false
        return major > 2 || (major == 2 && (minor > 2 || (minor == 2 && patch >= 3)))
    }

    suspend fun pairUrl(): String = stateMutex.withLock {
        if (isRemoteActive()) {
            return@withLock remoteConnection()?.url ?: throw IllegalStateException("opencode_remote_not_configured")
        }
        val connection = connectionLocked(false)
        val result = run("opencode pair 2>&1 | grep -oE 'https?://[^ ]+/auth/connect/[A-Za-z0-9_-]+' | head -n1", 90_000, secret = true)
        val link = result.stdout.lineSequence().map { it.trim() }.firstOrNull { it.contains("/auth/connect/") }
        check(!link.isNullOrBlank()) { "opencode_pair_failed" }
        prefs.edit().putLong("opencode_paired_at", System.currentTimeMillis()).putString("opencode_url", connection.url).apply()
        link
    }

    fun pairedRecently(): Boolean =
        prefs.getLong("opencode_paired_at", 0) > System.currentTimeMillis() - PAIR_CACHE_MS

    fun storedUrl(): String = prefs.getString("opencode_url", "").orEmpty()

    // --- Remote OpenCode server (OpenCode running on another machine) ---

    fun remoteEnabled(): Boolean = prefs.getBoolean(REMOTE_ENABLED, false)

    fun remoteUrl(): String = prefs.getString(REMOTE_URL, "").orEmpty()

    fun remotePassword(): String =
        runCatching { AiSecureStore.getKey(context, REMOTE_SECRET_KEY_ID) }.getOrDefault("")

    fun isRemoteActive(): Boolean = remoteEnabled() && remoteUrl().isNotBlank()

    fun remoteConnection(): OpenCodeConnection? {
        if (!isRemoteActive()) return null
        return OpenCodeConnection(remoteUrl().trimEnd('/'), remotePassword(), remote = true)
    }

    /**
     * Validates, probes and persists a remote OpenCode server. The server must answer the
     * OpenCode v2 API with the supplied password (if any) before the app switches to it.
     */
    suspend fun configureRemote(url: String, password: String): OpenCodeStatus {
        val normalized = normalizeRemoteUrl(url)
        val connection = OpenCodeConnection(normalized, password.trim(), remote = true)
        when (probeRemote(connection)) {
            RemoteProbe.UNAUTHORIZED -> throw IllegalStateException("opencode_auth_failed")
            RemoteProbe.UNREACHABLE -> throw IllegalStateException("opencode_remote_unreachable")
            RemoteProbe.ONLINE -> Unit
        }
        runCatching { AiSecureStore.saveKey(context, REMOTE_SECRET_KEY_ID, connection.password) }
            .onFailure { throw IllegalStateException("opencode_remote_storage_failed") }
        prefs.edit().putString(REMOTE_URL, normalized).putBoolean(REMOTE_ENABLED, true).apply()
        connectionCache = null
        connectionAt = 0
        modelsCache = emptyList()
        modelsAt = 0
        lastVerifyAt = System.currentTimeMillis()
        val next = OpenCodeStatus(
            supported = true, installed = true, compatible = true, remote = true,
            running = true, url = normalized, checked = true, message = "opencode_remote_connected"
        )
        status.value = next
        return next
    }

    /** Disables remote mode and wipes the stored remote password; the URL is kept for convenience. */
    fun disableRemote() {
        prefs.edit().putBoolean(REMOTE_ENABLED, false).apply()
        runCatching { AiSecureStore.saveKey(context, REMOTE_SECRET_KEY_ID, "") }
        connectionCache = null
        connectionAt = 0
        modelsCache = emptyList()
        modelsAt = 0
        lastVerifyAt = 0
        status.value = restoreStatus()
    }

    private suspend fun verifyRemote(): OpenCodeStatus {
        val connection = remoteConnection()
        if (connection == null) {
            status.value = restoreStatus()
            return status.value
        }
        val alive = probeRemote(connection) == RemoteProbe.ONLINE
        val next = OpenCodeStatus(
            supported = true, installed = true, compatible = true, remote = true,
            running = alive, url = connection.url, checked = true,
            message = if (alive) "" else "opencode_remote_unreachable"
        )
        lastVerifyAt = System.currentTimeMillis()
        if (!alive) {
            connectionCache = null
            connectionAt = 0
        }
        status.value = next
        return next
    }

    private suspend fun remoteConnectionChecked(force: Boolean): OpenCodeConnection {
        val now = System.currentTimeMillis()
        connectionCache?.let { if (it.remote && !force && now - connectionAt < CONNECTION_CACHE_MS) return it }
        val remote = remoteConnection() ?: throw IllegalStateException("opencode_remote_not_configured")
        return when (probeRemote(remote)) {
            RemoteProbe.ONLINE -> {
                connectionCache = remote
                connectionAt = now
                status.value = status.value.copy(
                    supported = true, installed = true, compatible = true, remote = true,
                    running = true, url = remote.url, checked = true, message = ""
                )
                remote
            }
            RemoteProbe.UNAUTHORIZED -> throw IllegalStateException("opencode_auth_failed")
            RemoteProbe.UNREACHABLE -> {
                connectionCache = null
                connectionAt = 0
                status.value = status.value.copy(running = false, checked = true)
                throw IllegalStateException("opencode_remote_unreachable")
            }
        }
    }

    private suspend fun probeRemote(connection: OpenCodeConnection): RemoteProbe = withContext(Dispatchers.IO) {
        val builder = Request.Builder()
            .url(connection.url + "/api/model/default")
            .header("Accept", "application/json")
        if (connection.password.isNotBlank()) {
            builder.header("Authorization", Credentials.basic("opencode", connection.password))
        }
        val response = try { probe.newCall(builder.build()).execute() } catch (_: Exception) {
            return@withContext RemoteProbe.UNREACHABLE
        }
        response.use {
            if (it.code == 401 || it.code == 403) return@withContext RemoteProbe.UNAUTHORIZED
            if (!it.isSuccessful) return@withContext RemoteProbe.UNREACHABLE
            val body = runCatching { JSONObject(it.body?.string().orEmpty()) }.getOrNull()
                ?: return@withContext RemoteProbe.UNREACHABLE
            if (body.has("data") || body.has("location")) RemoteProbe.ONLINE else RemoteProbe.UNREACHABLE
        }
    }

    private suspend fun remoteModels(connection: OpenCodeConnection): List<String> = withContext(Dispatchers.IO) {
        runCatching {
            val builder = Request.Builder()
                .url(connection.url + "/api/model")
                .header("Accept", "application/json")
            if (connection.password.isNotBlank()) {
                builder.header("Authorization", Credentials.basic("opencode", connection.password))
            }
            probe.newCall(builder.build()).execute().use { response ->
                if (!response.isSuccessful) return@use emptyList<String>()
                val array = JSONObject(response.body?.string().orEmpty()).optJSONArray("data")
                    ?: return@use emptyList<String>()
                buildList<String> {
                    for (index in 0 until array.length()) {
                        val item = array.optJSONObject(index) ?: continue
                        val provider = item.optString("providerID")
                        val id = item.optString("modelID").ifBlank { item.optString("id") }
                        if (provider.isNotBlank() && id.isNotBlank()) add("$provider/$id")
                    }
                }.distinct()
            }
        }.getOrDefault(emptyList())
    }

    private suspend fun verifyNow(): OpenCodeStatus {
        val base = OpenCodeStatus(supported = isSupported(), supportReason = supportReason())
        if (!base.supported) {
            status.value = base.copy(checked = true)
            return status.value
        }
        val previous = status.value
        val verified = try { run(verifyScript, VERIFY_COMMAND_TIMEOUT) }
        catch (cancelled: kotlinx.coroutines.CancellationException) { throw cancelled }
        catch (_: Exception) {
            status.value = previous.copy(checked = true)
            return status.value
        }
        if (verified.exitCode != 0) {
            connectionCache = null
            connectionAt = 0
            clearStoredConnection()
            val next = base.copy(checked = true)
            persistVersion("")
            lastVerifyAt = System.currentTimeMillis()
            status.value = next
            return next
        }
        val stdout = verified.stdout
        val version = stdout.lineSequence().firstOrNull { it.startsWith("ver=") }?.removePrefix("ver=")?.trim().orEmpty()
        val url = stdout.lineSequence().firstOrNull { it.startsWith("url=") }?.removePrefix("url=")?.trim().orEmpty()
        if (url.isBlank()) connectionCache = null
        val next = base.copy(
            installed = true, compatible = isCompatible(version), version = version,
            running = url.isNotBlank(), url = url, checked = true
        )
        persistVersion(version)
        lastVerifyAt = System.currentTimeMillis()
        status.value = next
        return next
    }

    suspend fun install(): OpenCodeStatus = installMutex.withLock {
        installing = true
        BackgroundWorkCoordinator.beginTask(
            context, "opencode-install", "opencode",
            context.getString(R.string.opencode_install),
            context.getString(R.string.opencode_installing)
        )
        try {
            val base = status.value
            check(base.supported) { base.supportReason }
            val existing = if (base.checked && base.version.isNotBlank()) base else verifyNow()
            val owned = existing.installed && run(
                "dpkg -S \"\$(command -v opencode)\" >/dev/null 2>&1 && echo yes || echo no", 30_000
            ).stdout.trim() == "yes"
            if (existing.installed && existing.compatible && owned) {
                return@withLock existing.copy(message = "opencode_already_installed")
            }
            status.value = existing.copy(checked = true, message = "opencode_installing")
            val result = run(installCommandPreview(), INSTALL_TIMEOUT)
            check(result.exitCode == 0) { "opencode_install_failed" }
            dropConnection()
            modelsCache = emptyList()
            modelsAt = 0
            val next = verifyNow()
            check(next.installed && next.compatible) { "opencode_install_failed" }
            next.copy(message = "opencode_installed")
        } finally {
            installing = false
            BackgroundWorkCoordinator.finishTask(context, "opencode-install")
        }
    }

    suspend fun upgrade(): OpenCodeStatus = installMutex.withLock {
        installing = true
        BackgroundWorkCoordinator.beginTask(
            context, "opencode-upgrade", "opencode",
            context.getString(R.string.opencode_update),
            context.getString(R.string.opencode_installing)
        )
        try {
            val current = if (status.value.checked && status.value.version.isNotBlank()) status.value else verifyNow()
            check(current.installed) { "opencode_not_installed" }
            status.value = current.copy(message = "opencode_installing")
            val result = run(upgradeCommandPreview(), INSTALL_TIMEOUT)
            check(result.exitCode == 0) { "opencode_install_failed" }
            dropConnection()
            modelsCache = emptyList()
            modelsAt = 0
            val next = verifyNow()
            check(next.installed && next.compatible) { "opencode_install_failed" }
            next.copy(message = "opencode_updated")
        } finally {
            installing = false
            BackgroundWorkCoordinator.finishTask(context, "opencode-upgrade")
        }
    }

    private fun repoSetup(): String = listOf(
        "set -e",
        "export DEBIAN_FRONTEND=noninteractive",
        "mkdir -p \"\$PREFIX/etc/apt/sources.list.d\" \"\$PREFIX/etc/apt/trusted.gpg.d\"",
        "curl -fsSL $REPO_URL/opencode-bionic.gpg -o \"\$PREFIX/etc/apt/trusted.gpg.d/opencode-bionic.gpg\"",
        "chmod 644 \"\$PREFIX/etc/apt/trusted.gpg.d/opencode-bionic.gpg\"",
        "echo 'deb [arch=aarch64] $REPO_URL stable main' > \"\$PREFIX/etc/apt/sources.list.d/opencode-bionic.list\""
    ).joinToString("\n")

    suspend fun restart(): OpenCodeStatus = installMutex.withLock {
        val current = status.value
        check(current.installed) { "opencode_not_installed" }
        run("opencode service restart >/dev/null 2>&1 || opencode service start >/dev/null 2>&1; opencode service status 2>/dev/null | head -n1", 120_000)
        dropConnection()
        stateMutex.withLock { verifyNow() }
    }

    suspend fun stopService(): OpenCodeStatus = installMutex.withLock {
        run("opencode service stop >/dev/null 2>&1 || true", 60_000)
        dropConnection()
        stateMutex.withLock { verifyNow() }
    }

    fun sessionFor(key: String): String = prefs.getString(sessionPref(key), "").orEmpty()
    fun saveSession(key: String, id: String) { prefs.edit().putString(sessionPref(key), id).apply() }
    fun forgetSession(key: String) { prefs.edit().remove(sessionPref(key)).apply() }
    private fun sessionPref(key: String) = "opencode_session_" + key.replace(Regex("[^A-Za-z0-9_.-]"), "_")

    private val serviceScript = listOf(
        "url=\"\$(opencode service status 2>/dev/null | grep -oE 'https?://[^ ]+' | head -n1)\"",
        "if [ -z \"\$url\" ]; then opencode service start >/dev/null 2>&1; sleep 2; url=\"\$(opencode service status 2>/dev/null | grep -oE 'https?://[^ ]+' | head -n1)\"; fi",
        "if [ -z \"\$url\" ]; then opencode service restart >/dev/null 2>&1; sleep 2; url=\"\$(opencode service status 2>/dev/null | grep -oE 'https?://[^ ]+' | head -n1)\"; fi",
        "if [ -z \"\$url\" ]; then exit 3; fi",
        "pwd=\"\$(opencode service get password 2>/dev/null)\"",
        "if [ -z \"\$pwd\" ]; then exit 4; fi",
        "echo \"url=\$url\"",
        "echo \"pwd=\$pwd\""
    ).joinToString("\n")

    private suspend fun connectionLocked(force: Boolean): OpenCodeConnection {
        val current = status.value
        check(current.installed) { "opencode_not_installed" }
        val now = System.currentTimeMillis()
        connectionCache?.let { if (!force && now - connectionAt < CONNECTION_CACHE_MS) return it }
        val result = run(serviceScript, SERVICE_COMMAND_TIMEOUT, secret = true)
        val url = result.stdout.lineSequence().firstOrNull { it.startsWith("url=") }?.removePrefix("url=")?.trim().orEmpty()
        val password = result.stdout.lineSequence().firstOrNull { it.startsWith("pwd=") }?.removePrefix("pwd=")?.trim().orEmpty()
        check(url.isNotBlank()) { "opencode_start_failed" }
        check(password.isNotBlank()) { "opencode_no_password" }
        val connection = OpenCodeConnection(url.trimEnd('/'), password)
        connectionCache = connection
        connectionAt = now
        storeConnection(connection)
        status.value = status.value.copy(running = true, url = connection.url, checked = true)
        return connection
    }

    private fun verifyStored(connection: OpenCodeConnection) {
        scope.launch {
            val alive = runCatching { probe.isAlive(connection) }.getOrDefault(false)
            if (alive) {
                connectedStatus(connection)
            } else {
                if (connectionCache == connection) dropConnection()
                runCatching { stateMutex.withLock { connectionLocked(true) } }
            }
        }
    }

    private fun connectedStatus(connection: OpenCodeConnection) {
        status.value = status.value.copy(running = true, url = connection.url, checked = true)
    }

    private fun OkHttpClient.isAlive(connection: OpenCodeConnection): Boolean =
        newCall(
            Request.Builder().url(connection.url + "/api/model/default")
                .header("Authorization", Credentials.basic("opencode", connection.password)).build()
        ).execute().use { it.code != 401 && it.code != 403 }

    private fun storedConnection(): OpenCodeConnection? {
        val url = prefs.getString("opencode_conn_url", "").orEmpty()
        // Migrate any legacy plaintext password from v0.6.1 into Android Keystore and wipe it.
        val legacyPlain = prefs.getString("opencode_conn_pw", "").orEmpty()
        if (legacyPlain.isNotBlank()) {
            runCatching { AiSecureStore.saveKey(context, SECRET_KEY_ID, legacyPlain) }
            prefs.edit().remove("opencode_conn_pw").apply()
        }
        val password = runCatching { AiSecureStore.getKey(context, SECRET_KEY_ID) }.getOrDefault("")
        if (url.isBlank() || password.isBlank()) return null
        return OpenCodeConnection(url, password)
    }

    private fun storeConnection(connection: OpenCodeConnection) {
        prefs.edit().putString("opencode_conn_url", connection.url).remove("opencode_conn_pw").apply()
        runCatching { AiSecureStore.saveKey(context, SECRET_KEY_ID, connection.password) }
    }

    private fun clearStoredConnection() {
        prefs.edit().remove("opencode_conn_url").remove("opencode_conn_pw").apply()
        runCatching { AiSecureStore.saveKey(context, SECRET_KEY_ID, "") }
    }

    private fun dropConnection() {
        connectionCache = null
        connectionAt = 0
        clearStoredConnection()
    }

    private suspend fun run(command: String, timeoutMs: Long = 120_000, secret: Boolean = false): CommandResult {
        val result = try {
            withContext(Dispatchers.IO) {
                gateway.execute(CommandSpec(command = command, workdir = "~/", label = "OpenCode", ownerId = OWNER, kind = "opencode"), timeoutMs)
            }
        } catch (timeout: kotlinx.coroutines.TimeoutCancellationException) {
            throw IllegalStateException("command_pending", timeout)
        }
        if (secret) runCatching { gateway.deleteCommand(result.id) }
        return result
    }
}
