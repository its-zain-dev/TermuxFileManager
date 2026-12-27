package dev.itszain.termuxfilemanager.data

import dev.itszain.termuxfilemanager.AiProvider
import kotlinx.coroutines.suspendCancellableCoroutine
import okhttp3.Call
import okhttp3.Callback
import okhttp3.HttpUrl
import okhttp3.HttpUrl.Companion.toHttpUrlOrNull
import okhttp3.OkHttpClient
import okhttp3.Response
import java.io.IOException
import java.security.MessageDigest
import java.util.concurrent.TimeUnit
import kotlin.coroutines.resume
import kotlin.coroutines.resumeWithException

internal object AgentHttp {
    val client = OkHttpClient.Builder().followRedirects(false).followSslRedirects(false)
        .callTimeout(35, TimeUnit.SECONDS).build()

    fun endpoint(value: String): HttpUrl {
        val url = value.trim().toHttpUrlOrNull() ?: error("Enter a valid HTTPS or loopback URL.")
        require(AiProvider.isAllowedEndpoint(value) && url.username.isEmpty() && url.password.isEmpty() &&
            url.fragment == null) { "Use HTTPS or a loopback URL without embedded credentials." }
        return url
    }

    fun credentialKey(namespace: String, url: HttpUrl): String {
        val hash = MessageDigest.getInstance("SHA-256").digest(url.toString().toByteArray(Charsets.UTF_8))
            .joinToString("") { "%02x".format(it) }
        return "${namespace}_$hash"
    }

    suspend fun <T> Call.read(read: (Response) -> T): T = suspendCancellableCoroutine { result ->
        result.invokeOnCancellation { cancel() }
        enqueue(object : Callback {
            override fun onFailure(call: Call, e: IOException) { result.resumeWithException(e) }
            override fun onResponse(call: Call, response: Response) {
                try {
                    result.resume(response.use(read))
                } catch (error: Exception) {
                    result.resumeWithException(error)
                }
            }
        })
    }

    fun Response.readText(limit: Long = 1_000_000): String {
        val source = body?.source() ?: return ""
        check(!source.request(limit + 1)) { "Integration response is too large." }
        return source.readUtf8()
    }
}
