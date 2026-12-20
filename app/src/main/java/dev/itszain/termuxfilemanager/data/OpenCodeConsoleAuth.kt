package dev.itszain.termuxfilemanager.data

import android.content.Context
import android.content.Intent
import android.net.Uri
import dev.itszain.termuxfilemanager.AiSecureStore
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import okhttp3.FormBody
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody
import org.json.JSONArray
import org.json.JSONObject
import java.io.IOException
import java.util.concurrent.TimeUnit

data class OpenCodeAuthState(
    val connected: Boolean = false,
    val email: String = "",
    val organization: String = "",
    val organizationId: String = "",
    val busy: Boolean = false,
    val verificationUrl: String = "",
    val userCode: String = "",
    val error: String? = null
)

/**
 * OpenCode Console's official device OAuth flow.
 *
 * This authenticates the Console/Zen account only. It does not start the OpenCode
 * agent engine; TFM continues sending inference requests through ProviderGateway.
 */
class OpenCodeConsoleAuth(
    private val context: Context,
    private val scope: CoroutineScope,
    private val client: OkHttpClient = OkHttpClient.Builder()
        .connectTimeout(15, TimeUnit.SECONDS)
        .readTimeout(25, TimeUnit.SECONDS)
        .callTimeout(30, TimeUnit.SECONDS)
        .followRedirects(false)
        .followSslRedirects(false)
        .build(),
    private val server: String = DEFAULT_SERVER,
    private val mainDispatcher: CoroutineDispatcher = Dispatchers.Main,
    private val openVerification: (String) -> Unit = { url ->
        context.startActivity(Intent(Intent.ACTION_VIEW, Uri.parse(url)).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
    },
    private val wait: suspend (Long) -> Unit = { delay(it) },
    private val readStoredCredential: () -> String = { AiSecureStore.getKey(context, STORE_KEY) },
    private val writeStoredCredential: (String) -> Unit = { AiSecureStore.saveKey(context, STORE_KEY, it) }
) {
    companion object {
        const val DEFAULT_SERVER = "https://opencode.ai/console"
        private const val CLIENT_ID = "opencode-cli"
        private const val STORE_KEY = "opencode_console_oauth"
        private const val TOKEN_PATH = "/auth/device/token"
        private const val DEVICE_PATH = "/auth/device/code"

        internal fun resolveVerificationUrl(server: String, raw: String): String {
            val resolved = java.net.URI("$server/").resolve(raw).normalize()
            val scheme = resolved.scheme?.lowercase().orEmpty()
            val host = resolved.host?.lowercase().orEmpty()
            require(scheme == "https" && (host == "opencode.ai" || host.endsWith(".opencode.ai")))
            require(resolved.rawUserInfo == null && resolved.rawFragment == null)
            return resolved.toASCIIString()
        }
    }

    private val http = client
    private val mutex = Mutex()
    val state = MutableStateFlow(OpenCodeAuthState())
    private var loginJob: Job? = null

    private fun readRecord(): JSONObject {
        val raw = runCatching { readStoredCredential() }.getOrDefault("")
        return if (raw.isBlank()) JSONObject() else runCatching { JSONObject(raw) }.getOrDefault(JSONObject())
    }

    private fun persist(record: JSONObject) {
        writeStoredCredential(record.toString())
    }

    suspend fun load() = withContext(Dispatchers.IO) {
        mutex.withLock { publish(readRecord()) }
    }

    private fun publish(record: JSONObject) {
        val hasToken = record.optString("access").isNotBlank() &&
            record.optString("refresh").isNotBlank()
        state.value = OpenCodeAuthState(
            connected = hasToken,
            email = record.optString("email"),
            organization = record.optString("orgName"),
            organizationId = record.optString("orgID")
        )
    }

    fun login() {
        if (state.value.busy) return
        loginJob?.cancel()
        state.value = state.value.copy(
            busy = true, verificationUrl = "", userCode = "", error = null
        )
        loginJob = scope.launch {
            try {
                val device = requestJson(
                    "$server$DEVICE_PATH",
                    JSONObject().put("client_id", CLIENT_ID).put("supports_org_scope", true)
                )
                val verificationUrl = runCatching {
                    resolveVerificationUrl(server, device.getString("verification_uri_complete"))
                }.getOrElse { throw IOException("opencode_invalid_verification_url", it) }
                val userCode = device.optString("user_code").trim()
                val deviceCode = device.optString("device_code").trim()
                val expiresSeconds = device.optLong("expires_in", 600L).coerceIn(30L, 1800L)
                var pollSeconds = device.optLong("interval", 5L).coerceIn(1L, 60L)
                require(deviceCode.isNotBlank() && userCode.isNotBlank()) { "opencode_invalid_device_response" }

                state.value = state.value.copy(
                    verificationUrl = verificationUrl,
                    userCode = userCode
                )
                withContext(mainDispatcher) { openVerification(verificationUrl) }

                val deadline = System.currentTimeMillis() + expiresSeconds * 1000L
                var token: JSONObject? = null
                while (System.currentTimeMillis() < deadline) {
                    wait(pollSeconds * 1000L)
                    val result = requestJson(
                        "$server$TOKEN_PATH",
                        JSONObject()
                            .put("grant_type", "urn:ietf:params:oauth:grant-type:device_code")
                            .put("device_code", deviceCode)
                            .put("client_id", CLIENT_ID),
                        acceptClientError = true
                    )
                    if (result.has("access_token")) {
                        token = result
                        break
                    }
                    when (result.optString("error")) {
                        "authorization_pending" -> Unit
                        "slow_down" -> pollSeconds = (pollSeconds + 5L).coerceAtMost(90L)
                        "access_denied" -> throw IOException("opencode_login_declined")
                        "expired_token", "expired_device_code" -> throw IOException("opencode_device_code_expired")
                        else -> throw IOException(
                            result.optString("message").ifBlank {
                                "opencode_oauth_failed:${result.optString("error", "unknown")}"
                            }
                        )
                    }
                }
                val issued = token ?: throw IOException("opencode_device_code_expired")
                val access = issued.optString("access_token").trim()
                val refresh = issued.optString("refresh_token").trim()
                require(access.isNotBlank() && refresh.isNotBlank()) { "opencode_oauth_invalid_token" }

                val user = getJson("$server/api/user", access)
                require(user.optString("id").isNotBlank() && user.optString("email").isNotBlank()) {
                    "opencode_oauth_invalid_identity"
                }
                val organizations = getArray("$server/api/orgs", access)
                val requestedOrg = issued.optString("org_id").takeIf { it.isNotBlank() }
                val org = if (requestedOrg != null) {
                    (0 until organizations.length()).mapNotNull { organizations.optJSONObject(it) }
                        .firstOrNull { it.optString("id") == requestedOrg }
                        ?: throw IOException("opencode_oauth_organization_missing")
                } else {
                    (0 until organizations.length()).mapNotNull { organizations.optJSONObject(it) }
                        .sortedWith(compareBy<JSONObject> { it.optString("name") }.thenBy { it.optString("id") })
                        .firstOrNull()
                }

                val record = JSONObject()
                    .put("type", "oauth")
                    .put("access", access)
                    .put("refresh", refresh)
                    .put("expiresAt", System.currentTimeMillis() + issued.optLong("expires_in", 3600L).coerceAtLeast(60L) * 1000L)
                    .put("server", server)
                    .put("accountID", user.optString("id"))
                    .put("email", user.optString("email"))
                    .put("orgID", org?.optString("id").orEmpty())
                    .put("orgName", org?.optString("name").orEmpty())

                mutex.withLock {
                    persist(record)
                    publish(record)
                    state.value = state.value.copy(
                        busy = false,
                        verificationUrl = "",
                        userCode = "",
                        error = null
                    )
                }
            } catch (cancelled: CancellationException) {
                throw cancelled
            } catch (failure: Exception) {
                state.value = state.value.copy(
                    busy = false,
                    error = failure.message ?: "opencode_oauth_failed"
                )
            } finally {
                if (state.value.busy) state.value = state.value.copy(busy = false)
            }
        }
    }

    fun cancel() {
        loginJob?.cancel()
        loginJob = null
        state.value = state.value.copy(busy = false, verificationUrl = "", userCode = "")
    }

    suspend fun accessToken(): String = withContext(Dispatchers.IO) {
        mutex.withLock {
            val record = readRecord()
            check(record.optString("access").isNotBlank() && record.optString("refresh").isNotBlank()) {
                "opencode_sign_in_required"
            }
            if (record.optLong("expiresAt") <= System.currentTimeMillis() + 60_000L) {
                val refreshed = requestJson(
                    "${record.optString("server", DEFAULT_SERVER)}$TOKEN_PATH",
                    JSONObject()
                        .put("grant_type", "refresh_token")
                        .put("refresh_token", record.getString("refresh"))
                        .put("client_id", CLIENT_ID),
                    acceptClientError = true
                )
                if (refreshed.optString("error") == "invalid_grant" || refreshed.optString("_tag") == "Unauthorized") {
                    persist(JSONObject())
                    publish(JSONObject())
                    state.value = state.value.copy(error = "opencode_reauthorize_required")
                    throw IOException("opencode_reauthorize_required")
                }
                check(refreshed.optString("access_token").isNotBlank()) {
                    "opencode_reauthorize_required"
                }
                record.put("access", refreshed.getString("access_token"))
                if (refreshed.optString("refresh_token").isNotBlank()) {
                    record.put("refresh", refreshed.getString("refresh_token"))
                }
                val refreshedOrg = refreshed.optString("org_id").takeIf { it.isNotBlank() }
                if (refreshedOrg != null && refreshedOrg != record.optString("orgID")) {
                    record.put("orgID", refreshedOrg)
                    record.put("orgName", refreshedOrg)
                }
                record.put(
                    "expiresAt",
                    System.currentTimeMillis() + refreshed.optLong("expires_in", 3600L).coerceAtLeast(60L) * 1000L
                )
                persist(record)
                publish(record)
            }
            record.getString("access")
        }
    }

    fun organizationId(): String = state.value.organizationId

    suspend fun logout() = withContext(Dispatchers.IO) {
        cancel()
        mutex.withLock {
            val record = readRecord()
            val serverUrl = record.optString("server", DEFAULT_SERVER).trimEnd('/')
            val refresh = record.optString("refresh")
            var revoked = false
            if (refresh.isNotBlank()) {
                val body = FormBody.Builder()
                    .add("token", refresh)
                    .add("token_type_hint", "refresh_token")
                    .add("client_id", CLIENT_ID)
                    .build()
                runCatching {
                    http.newCall(
                        Request.Builder().url("$serverUrl/auth/oauth/revoke").post(body).build()
                    ).execute().use { revoked = it.isSuccessful }
                }
            }
            persist(JSONObject())
            publish(JSONObject())
            if (!revoked && refresh.isNotBlank()) {
                state.value = state.value.copy(error = "opencode_oauth_revoke_unconfirmed")
            }
        }
    }

    private fun requestJson(url: String, body: JSONObject, acceptClientError: Boolean = false): JSONObject {
        val request = Request.Builder()
            .url(url)
            .header("Accept", "application/json")
            .post(body.toString().toRequestBody("application/json; charset=utf-8".toMediaType()))
            .build()
        return http.newCall(request).execute().use { response ->
            val raw = response.body?.string().orEmpty()
            val json = runCatching { JSONObject(raw) }.getOrElse { JSONObject() }
            if (!response.isSuccessful && !(acceptClientError && response.code in 400..499)) {
                val detail = json.optString("message").ifBlank {
                    json.optString("_tag").ifBlank { "HTTP ${response.code}" }
                }
                throw IOException("OpenCode OAuth: $detail")
            }
            json
        }
    }

    private fun getJson(url: String, token: String): JSONObject {
        val request = Request.Builder()
            .url(url)
            .header("Accept", "application/json")
            .header("Authorization", "Bearer $token")
            .get()
            .build()
        return http.newCall(request).execute().use { response ->
            val raw = response.body?.string().orEmpty()
            if (!response.isSuccessful) throw IOException("OpenCode account check failed (HTTP ${response.code})")
            JSONObject(raw)
        }
    }

    private fun getArray(url: String, token: String): JSONArray {
        val request = Request.Builder()
            .url(url)
            .header("Accept", "application/json")
            .header("Authorization", "Bearer $token")
            .get()
            .build()
        return http.newCall(request).execute().use { response ->
            val raw = response.body?.string().orEmpty()
            if (!response.isSuccessful) throw IOException("OpenCode organization check failed (HTTP ${response.code})")
            JSONArray(raw)
        }
    }
}
