package dev.itszain.termuxfilemanager.data

import android.app.PendingIntent
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.content.pm.PackageInfo
import android.content.pm.PackageInstaller
import android.content.pm.PackageManager
import android.content.pm.Signature
import android.net.Uri
import android.os.Build
import android.provider.Settings
import dev.itszain.termuxfilemanager.AiSecureStore
import dev.itszain.termuxfilemanager.BuildConfig
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import okhttp3.OkHttpClient
import okhttp3.Request
import org.json.JSONArray
import org.json.JSONObject
import java.io.File
import java.security.MessageDigest
import java.util.concurrent.TimeUnit

/** A newer signed APK published on GitHub Releases. */
data class AppUpdate(
    val tag: String,
    val versionName: String,
    val versionCode: Int?,
    val buildNumber: Int?,
    val notes: String,
    val apkUrl: String,
    val apkName: String,
    val apkSize: Long,
    val sha256: String?,
    val checksumUrl: String?,
    val releaseUrl: String
)

data class UpdateUiState(
    val checking: Boolean = false,
    val checked: Boolean = false,
    val available: AppUpdate? = null,
    val showDialog: Boolean = false,
    val downloading: Boolean = false,
    val downloadPercent: Int? = null,
    val verifying: Boolean = false,
    val installing: Boolean = false,
    val installed: Boolean = false,
    val readyApkPath: String = "",
    val needsPermission: Boolean = false,
    val upToDate: Boolean = false,
    val message: String? = null,
    val error: String? = null
)

/**
 * Checks GitHub Releases for a newer signed APK, downloads and verifies it (SHA-256, package
 * name, version code and signing certificate) and installs it over the current app through
 * PackageInstaller so existing files and settings are preserved.
 */
class UpdateManager(private val context: Context) {
    companion object {
        const val REPO = "its-zain-dev/TermuxFileManager"
        const val RELEASES_API = "https://api.github.com/repos/$REPO/releases/latest"
        const val RELEASES_PAGE = "https://github.com/$REPO/releases/latest"
        private const val AUTO_CHECK_MS = 12L * 60 * 60 * 1000
        // GitHub redirects API requests after a rename. Keep both exact download origins
        // so that installations from before the move can still accept the signed APK.
        private val releasePrefixes = listOf(REPO, "its-zain-dev/CodeSkiff").map {
            "https://github.com/$it/releases/download/"
        }
        private const val PREF_LAST_CHECK = "update_last_check"
        private const val PREF_SKIPPED_TAG = "update_skipped_tag"
        private const val ACTION_INSTALL_STATUS = "dev.itszain.termuxfilemanager.UPDATE_INSTALL_STATUS"
        private val SHA256_PATTERN = Regex("[0-9a-fA-F]{64}")
        private val SHA_REGEX = Regex("""\*\*SHA-256:\*\*\s*`?([0-9a-fA-F]{64})`?""")
        private val VERSION_REGEX = Regex("""\*\*Version:\*\*\s*v?([0-9][A-Za-z0-9.\-]*)""")
        private val VERSION_CODE_REGEX = Regex("""\*\*VersionCode:\*\*\s*(\d+)""")
        private val BUILD_TAG_REGEX = Regex("""-build\.(\d+)$""")

        /** Numeric semantic-version comparison; a pre-release suffix sorts below its release. */
        fun compareVersions(left: String, right: String): Int {
            fun split(value: String): Pair<List<Int>, String> {
                val clean = value.trim().removePrefix("v").removePrefix("V")
                val core = clean.substringBefore('-')
                val parts = core.split('.').map { it.toIntOrNull() ?: 0 }
                return parts to clean.substringAfter('-', "")
            }
            val (leftParts, leftPre) = split(left)
            val (rightParts, rightPre) = split(right)
            val size = maxOf(leftParts.size, rightParts.size)
            for (index in 0 until size) {
                val a = leftParts.getOrElse(index) { 0 }
                val b = rightParts.getOrElse(index) { 0 }
                if (a != b) return a.compareTo(b)
            }
            return when {
                leftPre == rightPre -> 0
                leftPre.isBlank() -> 1
                rightPre.isBlank() -> -1
                else -> leftPre.compareTo(rightPre)
            }
        }

        fun isNewer(update: AppUpdate, installedVersionName: String, installedVersionCode: Int): Boolean {
            val byName = compareVersions(update.versionName, installedVersionName)
            if (byName != 0) return byName > 0
            val code = update.versionCode ?: return false
            return code > installedVersionCode
        }

        /** Parses a GitHub release payload; returns null when it has no installable APK asset. */
        fun parseRelease(json: JSONObject): AppUpdate? {
            if (json.optBoolean("draft", false) || json.optBoolean("prerelease", false)) return null
            val tag = json.optString("tag_name").trim()
            if (tag.isBlank()) return null
            val body = json.optString("body", "")
            val assets = json.optJSONArray("assets") ?: JSONArray()
            var apk: JSONObject? = null
            var checksum: JSONObject? = null
            for (index in 0 until assets.length()) {
                val asset = assets.optJSONObject(index) ?: continue
                val name = asset.optString("name")
                if (apk == null && name.endsWith(".apk", ignoreCase = true)) apk = asset
                if (checksum == null && name.endsWith(".apk.sha256", ignoreCase = true)) checksum = asset
            }
            val asset = apk ?: return null
            val apkUrl = asset.optString("browser_download_url")
            val apkName = asset.optString("name")
            val prefix = releasePrefixes.firstOrNull { apkUrl.startsWith(it) } ?: return null
            if (apkName.isBlank()) return null
            val checksumUrl = checksum?.optString("browser_download_url")
                ?.takeIf { it.startsWith(prefix) }
            val versionName = VERSION_REGEX.find(body)?.groupValues?.get(1)?.trim()
                ?.takeIf { it.isNotBlank() }
                ?: tag.removePrefix("v").substringBefore("-build.").trim()
            val versionCode = VERSION_CODE_REGEX.find(body)?.groupValues?.get(1)?.toIntOrNull()
            val buildNumber = BUILD_TAG_REGEX.find(tag)?.groupValues?.get(1)?.toIntOrNull()
            val sha256 = SHA_REGEX.find(body)?.groupValues?.get(1)?.lowercase()
            val notes = extractNotes(body)
            return AppUpdate(
                tag = tag,
                versionName = versionName,
                versionCode = versionCode,
                buildNumber = buildNumber,
                notes = notes,
                apkUrl = apkUrl,
                apkName = apkName,
                apkSize = asset.optLong("size", 0L),
                sha256 = sha256,
                checksumUrl = checksumUrl,
                releaseUrl = json.optString("html_url").ifBlank { RELEASES_PAGE }
            )
        }

        private fun extractNotes(body: String): String {
            val heading = Regex("""(?im)^##\s+what'?s new.*$""").find(body)
            val section = if (heading != null) {
                val start = heading.range.last + 1
                val rest = body.substring(start)
                val next = Regex("""(?m)^##\s+""").find(rest)
                (if (next != null) rest.substring(0, next.range.first) else rest).trim()
            } else body.trim()
            val text = section.ifBlank { body.trim() }
            return if (text.length > 4000) text.take(4000) + "…" else text
        }
    }

    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private val prefs = AiSecureStore.settings(context)
    private val api = OkHttpClient.Builder()
        .connectTimeout(15, TimeUnit.SECONDS)
        .readTimeout(30, TimeUnit.SECONDS)
        .build()
    private val downloads = OkHttpClient.Builder()
        .connectTimeout(15, TimeUnit.SECONDS)
        .readTimeout(120, TimeUnit.SECONDS)
        .build()

    private val _state = MutableStateFlow(UpdateUiState())
    val state: StateFlow<UpdateUiState> = _state
    private var statusReceiver: BroadcastReceiver? = null

    /** Silent, throttled check run when the app starts. */
    fun autoCheck() {
        val last = prefs.getLong(PREF_LAST_CHECK, 0L)
        if (System.currentTimeMillis() - last < AUTO_CHECK_MS) return
        scope.launch { checkInternal(manual = false) }
    }

    fun checkNow() {
        scope.launch { checkInternal(manual = true) }
    }

    fun dismissDialog() {
        _state.update { it.copy(showDialog = false) }
    }

    fun skipAvailable() {
        val tag = _state.value.available?.tag ?: return
        prefs.edit().putString(PREF_SKIPPED_TAG, tag).apply()
        _state.update { it.copy(showDialog = false, available = null, upToDate = false, error = null) }
    }

    fun startUpdate() {
        scope.launch { downloadAndInstall() }
    }

    fun installDownloaded() {
        scope.launch { installReady() }
    }

    /** Opens the system "Install unknown apps" screen for this app (Android 8+). */
    fun openInstallSettings() = openInstallPermissionSettings()

    private suspend fun checkInternal(manual: Boolean) {
        val current = _state.value
        if (current.checking || current.downloading || current.verifying || current.installing) return
        if (!manual) prefs.edit().putLong(PREF_LAST_CHECK, System.currentTimeMillis()).apply()
        _state.update { it.copy(checking = true, error = null, message = null, upToDate = false) }
        try {
            val update = withContext(Dispatchers.IO) { fetchLatest() }
            if (update == null) {
                _state.update {
                    it.copy(checking = false, checked = true, available = null, showDialog = false, upToDate = manual)
                }
                return
            }
            val skipped = prefs.getString(PREF_SKIPPED_TAG, "").orEmpty() == update.tag
            if (!manual && skipped) {
                _state.update { it.copy(checking = false, checked = true, upToDate = false) }
                return
            }
            _state.update {
                it.copy(checking = false, checked = true, available = update, showDialog = true, upToDate = false)
            }
        } catch (cancelled: CancellationException) {
            throw cancelled
        } catch (error: Exception) {
            val code = error.message?.takeIf { it in setOf("update_no_release", "update_check_failed") }
                ?: "update_check_failed"
            _state.update { it.copy(checking = false, checked = true, error = if (manual) code else null) }
        }
    }

    private fun fetchLatest(): AppUpdate? {
        val request = Request.Builder()
            .url(RELEASES_API)
            .header("Accept", "application/vnd.github+json")
            .header("User-Agent", "CodeSkiff/${BuildConfig.VERSION_NAME}")
            .build()
        val response = api.newCall(request).execute()
        val payload = response.use {
            if (!it.isSuccessful) throw IllegalStateException("update_check_failed")
            JSONObject(it.body?.string().orEmpty())
        }
        val update = parseRelease(payload) ?: throw IllegalStateException("update_no_release")
        if (!isNewer(update, BuildConfig.VERSION_NAME, BuildConfig.VERSION_CODE)) return null
        return update
    }

    private suspend fun downloadAndInstall() {
        val current = _state.value
        val update = current.available ?: return
        if (current.downloading || current.verifying || current.installing) return
        _state.update {
            it.copy(
                downloading = true, downloadPercent = 0, error = null, message = null,
                needsPermission = false, readyApkPath = "", installed = false, showDialog = true
            )
        }
        var target: File? = null
        try {
            target = withContext(Dispatchers.IO) {
                downloadApk(update) { percent -> _state.update { state -> state.copy(downloadPercent = percent) } }
            }
            _state.update { it.copy(downloading = false, verifying = true, downloadPercent = 100) }
            val verified = withContext(Dispatchers.IO) { verifyApk(target, update) }
            _state.update { it.copy(verifying = false, readyApkPath = verified.absolutePath, message = "update_downloaded") }
        } catch (cancelled: CancellationException) {
            throw cancelled
        } catch (error: Exception) {
            runCatching { target?.delete() }
            _state.update {
                it.copy(
                    downloading = false, verifying = false,
                    error = error.message ?: "update_download_failed"
                )
            }
            return
        }
        installReady()
    }

    private fun downloadApk(update: AppUpdate, onProgress: (Int?) -> Unit): File {
        val dir = File(context.cacheDir, "updates")
        dir.mkdirs()
        dir.listFiles()?.forEach { if (it.isFile) it.delete() }
        val safeTag = update.tag.replace(Regex("[^A-Za-z0-9._-]"), "_")
        val target = File(dir, "update-$safeTag.apk")
        val request = Request.Builder()
            .url(update.apkUrl)
            .header("User-Agent", "CodeSkiff/${BuildConfig.VERSION_NAME}")
            .build()
        val response = downloads.newCall(request).execute()
        response.use { reply ->
            if (!reply.isSuccessful) throw IllegalStateException("update_download_failed")
            val body = reply.body ?: throw IllegalStateException("update_download_failed")
            val total = body.contentLength().takeIf { it > 0 } ?: update.apkSize.takeIf { it > 0 } ?: -1L
            var lastPercent = -1
            body.byteStream().use { input ->
                target.outputStream().use { output ->
                    val buffer = ByteArray(64 * 1024)
                    var done = 0L
                    while (true) {
                        val read = input.read(buffer)
                        if (read < 0) break
                        output.write(buffer, 0, read)
                        done += read
                        if (total > 0) {
                            val percent = ((done * 100) / total).toInt().coerceIn(0, 100)
                            if (percent != lastPercent) {
                                lastPercent = percent
                                onProgress(percent)
                            }
                        } else if (lastPercent < 0) {
                            lastPercent = 0
                            onProgress(null)
                        }
                    }
                }
            }
        }
        if (target.length() <= 0L) throw IllegalStateException("update_download_failed")
        return target
    }

    @Suppress("DEPRECATION")
    private fun verifyApk(file: File, update: AppUpdate): File {
        try {
            val expected = expectedSha256(update) ?: throw IllegalStateException("update_checksum_missing")
            if (sha256(file) != expected) throw IllegalStateException("update_checksum_mismatch")
            val pm = context.packageManager
            val flags = if (Build.VERSION.SDK_INT >= 28) PackageManager.GET_SIGNING_CERTIFICATES else PackageManager.GET_SIGNATURES
            val archive = pm.getPackageArchiveInfo(file.absolutePath, flags)
                ?: throw IllegalStateException("update_invalid_apk")
            if (archive.packageName != context.packageName) throw IllegalStateException("update_invalid_apk")
            val archiveCode = if (Build.VERSION.SDK_INT >= 28) archive.longVersionCode else archive.versionCode.toLong()
            val installed = pm.getPackageInfo(context.packageName, flags)
            val installedCode = if (Build.VERSION.SDK_INT >= 28) installed.longVersionCode else installed.versionCode.toLong()
            if (archiveCode <= installedCode) throw IllegalStateException("update_not_newer")
            if (update.versionCode != null && archiveCode != update.versionCode.toLong()) {
                throw IllegalStateException("update_invalid_apk")
            }
            val installedSigs = signatureDigests(installed)
            val archiveSigs = signatureDigests(archive)
            if (archiveSigs.isEmpty()) throw IllegalStateException("update_invalid_apk")
            if (installedSigs.isNotEmpty() && archiveSigs.intersect(installedSigs).isEmpty()) {
                throw IllegalStateException("update_signature_mismatch")
            }
            return file
        } catch (error: Exception) {
            runCatching { file.delete() }
            throw error
        }
    }

    private fun signatureDigests(info: PackageInfo): Set<String> {
        val signatures: Array<Signature>? = if (Build.VERSION.SDK_INT >= 28) {
            val signing = info.signingInfo
            when {
                signing == null -> null
                signing.hasMultipleSigners() -> signing.apkContentsSigners
                else -> signing.signingCertificateHistory
            }
        } else {
            @Suppress("DEPRECATION")
            info.signatures
        }
        return signatures?.map { sha256Hex(it.toByteArray()) }?.toSet().orEmpty()
    }

    private fun sha256Hex(bytes: ByteArray): String =
        MessageDigest.getInstance("SHA-256").digest(bytes).joinToString("") { "%02x".format(it) }

    private fun expectedSha256(update: AppUpdate): String? {
        update.sha256?.takeIf { SHA256_PATTERN.matches(it) }?.let { return it.lowercase() }
        val url = update.checksumUrl ?: return null
        return runCatching {
            val request = Request.Builder().url(url)
                .header("User-Agent", "CodeSkiff/${BuildConfig.VERSION_NAME}")
                .build()
            api.newCall(request).execute().use { response ->
                if (!response.isSuccessful) return@use null
                SHA256_PATTERN.find(response.body?.string().orEmpty())?.value?.lowercase()
            }
        }.getOrNull()
    }

    private fun sha256(file: File): String {
        val digest = MessageDigest.getInstance("SHA-256")
        file.inputStream().use { input ->
            val buffer = ByteArray(64 * 1024)
            while (true) {
                val read = input.read(buffer)
                if (read < 0) break
                digest.update(buffer, 0, read)
            }
        }
        return digest.digest().joinToString("") { "%02x".format(it) }
    }

    private suspend fun installReady() {
        val path = _state.value.readyApkPath
        if (path.isBlank()) return
        val file = File(path)
        if (!file.isFile) {
            _state.update { it.copy(readyApkPath = "", error = "update_install_failed") }
            return
        }
        if (Build.VERSION.SDK_INT >= 26 && !context.packageManager.canRequestPackageInstalls()) {
            _state.update { it.copy(needsPermission = true, message = "update_allow_install", installing = false, error = null) }
            openInstallPermissionSettings()
            return
        }
        _state.update { it.copy(installing = true, needsPermission = false, error = null, message = "update_installing") }
        try {
            withContext(Dispatchers.Main) { commitPackageInstaller(file) }
        } catch (cancelled: CancellationException) {
            throw cancelled
        } catch (error: Exception) {
            _state.update { it.copy(installing = false, error = error.message ?: "update_install_failed") }
        }
    }

    private fun openInstallPermissionSettings() {
        if (Build.VERSION.SDK_INT < 26) return
        runCatching {
            val intent = Intent(
                Settings.ACTION_MANAGE_UNKNOWN_APP_SOURCES,
                Uri.parse("package:${context.packageName}")
            ).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            context.startActivity(intent)
        }
    }

    private fun commitPackageInstaller(file: File) {
        val installer = context.packageManager.packageInstaller
        val params = PackageInstaller.SessionParams(PackageInstaller.SessionParams.MODE_FULL_INSTALL).apply {
            setSize(file.length())
        }
        val sessionId = installer.createSession(params)
        val session = installer.openSession(sessionId)
        session.use { active ->
            active.openWrite("base.apk", 0, file.length()).use { output ->
                file.inputStream().use { input -> input.copyTo(output) }
                output.flush()
                active.fsync(output)
            }
            unregisterStatusReceiver()
            val receiver = object : BroadcastReceiver() {
                override fun onReceive(ctx: Context, intent: Intent) {
                    handleInstallStatus(intent, file)
                }
            }
            statusReceiver = receiver
            val filter = IntentFilter(ACTION_INSTALL_STATUS)
            if (Build.VERSION.SDK_INT >= 33) {
                context.registerReceiver(receiver, filter, Context.RECEIVER_NOT_EXPORTED)
            } else {
                context.registerReceiver(receiver, filter)
            }
            val intent = Intent(ACTION_INSTALL_STATUS).setPackage(context.packageName)
            val flags = PendingIntent.FLAG_UPDATE_CURRENT or
                if (Build.VERSION.SDK_INT >= 31) PendingIntent.FLAG_MUTABLE else 0
            val pending = PendingIntent.getBroadcast(context, sessionId, intent, flags)
            active.commit(pending.intentSender)
        }
    }

    private fun handleInstallStatus(intent: Intent, file: File) {
        val status = intent.getIntExtra(PackageInstaller.EXTRA_STATUS, PackageInstaller.STATUS_FAILURE)
        val detail = intent.getStringExtra(PackageInstaller.EXTRA_STATUS_MESSAGE).orEmpty()
        when (status) {
            PackageInstaller.STATUS_PENDING_USER_ACTION -> {
                val confirm = if (Build.VERSION.SDK_INT >= 33) {
                    intent.getParcelableExtra(Intent.EXTRA_INTENT, Intent::class.java)
                } else {
                    @Suppress("DEPRECATION")
                    intent.getParcelableExtra(Intent.EXTRA_INTENT)
                }
                if (confirm != null) {
                    confirm.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                    runCatching { context.startActivity(confirm) }
                    _state.update { it.copy(installing = false, message = "update_install_confirm") }
                } else {
                    unregisterStatusReceiver()
                    _state.update { it.copy(installing = false, error = "update_install_failed") }
                }
            }
            PackageInstaller.STATUS_SUCCESS -> {
                unregisterStatusReceiver()
                runCatching { file.delete() }
                _state.update {
                    it.copy(
                        installing = false, installed = true, readyApkPath = "",
                        available = null, showDialog = false, message = "update_installed", error = null
                    )
                }
            }
            else -> {
                unregisterStatusReceiver()
                _state.update {
                    it.copy(
                        installing = false, needsPermission = false,
                        error = detail.takeIf { message -> message.isNotBlank() } ?: "update_install_failed"
                    )
                }
            }
        }
    }

    private fun unregisterStatusReceiver() {
        statusReceiver?.let { receiver -> runCatching { context.unregisterReceiver(receiver) } }
        statusReceiver = null
    }
}
