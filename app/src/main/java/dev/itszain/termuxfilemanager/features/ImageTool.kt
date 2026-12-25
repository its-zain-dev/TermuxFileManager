package dev.itszain.termuxfilemanager.features

import android.util.Base64
import dev.itszain.termuxfilemanager.*
import dev.itszain.termuxfilemanager.core.CommandSpec
import dev.itszain.termuxfilemanager.data.TerminalChoice
import kotlinx.coroutines.suspendCancellableCoroutine
import okhttp3.*
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.RequestBody.Companion.toRequestBody
import org.json.JSONObject
import java.io.File
import java.io.IOException
import java.util.UUID
import java.util.concurrent.TimeUnit
import kotlin.coroutines.resume
import kotlin.coroutines.resumeWithException

/** Optional image generation through any OpenAI-compatible /v1/images/generations endpoint. */
object ImageTool {
    private const val MAX_BYTES = 8L * 1024 * 1024
    private val client = OkHttpClient.Builder()
        .connectTimeout(20, TimeUnit.SECONDS).readTimeout(180, TimeUnit.SECONDS)
        .followSslRedirects(false).build()

    fun address(base: String): String {
        val trimmed = base.trim().trimEnd('/')
        return if (trimmed.endsWith("/images/generations")) trimmed else "$trimmed/images/generations"
    }

    private suspend fun fetch(request: Request, http: OkHttpClient = client): ByteArray =
        suspendCancellableCoroutine { continuation ->
            val call = http.newCall(request)
            continuation.invokeOnCancellation { call.cancel() }
            call.enqueue(object : Callback {
                override fun onFailure(call: Call, e: IOException) {
                    if (continuation.isActive) continuation.resumeWithException(e)
                }
                override fun onResponse(call: Call, response: Response) {
                    try {
                        response.use {
                            if (!it.isSuccessful) throw IOException("image_api_http_${it.code}")
                            val source = requireNotNull(it.body).source()
                            // Base64 JSON is about a third larger than the image itself.
                            if (source.request(MAX_BYTES * 3 / 2)) throw IOException("image_too_large")
                            val bytes = source.readByteArray()
                            if (continuation.isActive) continuation.resume(bytes)
                        }
                    } catch (e: Exception) {
                        if (continuation.isActive) continuation.resumeWithException(e)
                    }
                }
            })
        }

    private fun extension(bytes: ByteArray): String? = when {
        bytes.size < 12 -> null
        bytes[0] == 0x89.toByte() && bytes[1] == 'P'.code.toByte() -> "png"
        bytes[0] == 0xFF.toByte() && bytes[1] == 0xD8.toByte() -> "jpg"
        String(bytes, 8, 4) == "WEBP" -> "webp"
        else -> null
    }

    suspend fun generate(graph: AppGraph, prompt: String, ownerId: String): String {
        val preferences = AiSecureStore.settings(graph.context)
        val base = preferences.getString("image_endpoint", "").orEmpty()
        require(base.isNotBlank()) { "Image endpoint is not set. Ask the user to set it in Settings > AI." }
        val url = address(base)
        require(AiProvider.isAllowedEndpoint(url)) { "https_required" }
        val body = JSONObject().put("prompt", prompt).put("n", 1)
        preferences.getString("image_model", "").orEmpty().takeIf { it.isNotBlank() }?.let { body.put("model", it) }
        val key = AiSecureStore.getKey(graph.context, "image")
        val request = Request.Builder().url(url)
            .post(body.toString().toRequestBody("application/json".toMediaType()))
            .apply { if (key.isNotBlank()) header("Authorization", "Bearer $key") }
            .build()
        // The API call never follows redirects, so the key stays with the configured host.
        val reply = fetch(request, client.newBuilder().followRedirects(false).build())
        val item = JSONObject(String(reply)).getJSONArray("data").getJSONObject(0)
        val encoded = item.optString("b64_json")
        val bytes = if (encoded.isNotBlank()) Base64.decode(encoded, Base64.DEFAULT) else {
            val link = item.getString("url")
            require(AiProvider.isAllowedEndpoint(link)) { "https_required" }
            // No Authorization header here: the image may live on a third-party host.
            fetch(Request.Builder().url(link).build())
        }
        require(bytes.size <= MAX_BYTES) { "image_too_large" }
        val suffix = requireNotNull(extension(bytes)) { "The image API did not return a PNG, JPEG or WEBP image." }
        val name = "img-${UUID.randomUUID().toString().take(8)}.$suffix"

        val preview = File(graph.context.filesDir, "generated").apply { mkdirs() }.resolve(name)
        preview.writeBytes(bytes)
        // Android limits the size of one intent, so send the file to Termux in chunks.
        Base64.encodeToString(bytes, Base64.NO_WRAP).chunked(150_000).forEachIndexed { index, chunk ->
            val redirect = if (index == 0) ">" else ">>"
            val result = graph.commands.execute(
                CommandSpec("mkdir -p \"\$HOME/TFM-images\" && cat $redirect \"\$HOME/TFM-images/$name.b64\"",
                    ownerId = ownerId, label = "AI image", stdin = chunk, terminal = TerminalChoice.TERMUX)
            )
            check(result.exitCode == 0) { result.output }
        }
        val saved = graph.commands.execute(
            CommandSpec("cd \"\$HOME/TFM-images\" && base64 -d \"$name.b64\" > \"$name\" && rm \"$name.b64\"",
                ownerId = ownerId, label = "AI image", terminal = TerminalChoice.TERMUX)
        )
        check(saved.exitCode == 0) { saved.output }
        return JSONObject().put("ok", true)
            .put("path", "${AgentPaths.HOME}/TFM-images/$name")
            .put("preview", preview.absolutePath)
            .put("note", "The user already sees the image. To use it in a project, copy it from path with run_shell.")
            .toString()
    }
}
