package dev.itszain.termuxfilemanager.data

import android.content.Context
import dev.itszain.termuxfilemanager.*
import dev.itszain.termuxfilemanager.core.*
import kotlinx.coroutines.channels.awaitClose
import kotlinx.coroutines.channels.trySendBlocking
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.callbackFlow
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlinx.coroutines.withTimeoutOrNull
import okhttp3.*
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.RequestBody.Companion.toRequestBody
import org.json.JSONArray
import org.json.JSONObject
import java.io.IOException
import java.net.URLEncoder
import java.util.Locale
import java.util.UUID
import java.util.concurrent.TimeUnit
import kotlin.coroutines.resume
import kotlin.coroutines.resumeWithException

class ApiFailure(val status: Int, val detail: String, val retryAfter: String = "") : IOException(detail)

class ProviderGateway(
    private val context: Context,
    private val client: OkHttpClient = OkHttpClient.Builder()
        .connectTimeout(18, TimeUnit.SECONDS).readTimeout(90, TimeUnit.SECONDS)
        .followRedirects(false).followSslRedirects(false).build(),
    private val keyFor: (String) -> String = { AiSecureStore.getKey(context, it) },
    private val allowRequest: (String) -> Boolean = { AiSecureStore.allowRequest(context, it) },
    private val planToken: suspend () -> String = { context.graph().chatGpt.accessToken() },
    private val openCode: OpenCodeGateway? = null,
    private val openCodeAuth: OpenCodeConsoleAuth? = null
) : AiGateway {
    val modelNames = java.util.concurrent.ConcurrentHashMap<String, String>()
    private val openCodeFreeModels: MutableSet<String> =
        java.util.Collections.newSetFromMap(java.util.concurrent.ConcurrentHashMap<String, Boolean>())

    init {
        runCatching {
            val stored = JSONArray(AiSecureStore.settings(context).getString("opencode_console_free_models", "[]"))
            for (index in 0 until stored.length()) {
                stored.optString(index).takeIf(String::isNotBlank)?.let {
                    openCodeFreeModels.add(it.lowercase(Locale.ROOT))
                }
            }
        }
    }

    private fun isOpenCodeFreeModel(model: String): Boolean {
        val normalized = model.substringBefore('#').trim().lowercase(Locale.ROOT)
        val bareId = normalized.substringAfterLast('/')
        return normalized in openCodeFreeModels ||
            bareId in openCodeFreeModels ||
            bareId.endsWith("-free") ||
            bareId.endsWith(":free")
    }

    override fun stream(request: AiRequest): Flow<AiEvent> {
        if (request.provider == "opencode" && isOpenCodeFreeModel(request.model)) {
            return openCode?.stream(request) ?: callbackFlow {
                close(IOException("opencode_inference_unavailable"))
            }
        }
        return remoteStream(request)
    }

    private fun remoteStream(request: AiRequest): Flow<AiEvent> = callbackFlow {
        val provider = AiProvider.byId(request.provider)
        var address = if (provider.id == "chatgpt") "https://api.openai.com/v1/responses" else
            AiSecureStore.getEndpoint(context, provider.id).ifBlank { provider.endpoint }
        val loopback = AiProvider.isLoopbackEndpoint(address)
        val (key, openCodeOrganizationId) = when {
            provider.id == "chatgpt" -> planToken() to ""
            provider.id == "opencode" -> openCodeCredentials()
            else -> keyFor(provider.id) to ""
        }
        require(key.isNotBlank() || loopback) { "missing_key" }
        val model = request.model.ifBlank { AiSecureStore.getModel(context, provider.id) }
        require(model.isNotBlank()) { "missing_model" }
        check(loopback || allowRequest(provider.id)) { "rate_limit" }
        val history = JSONArray().apply { request.history.forEach { (role, text) -> put(JSONObject().put("role", role).put("text", text)) } }
        val body = if (provider.id == "chatgpt") {
            ResponsesCodec.payload(model, request, AiApiClient.systemPrompt(context, request.nativeTools.isNotEmpty()))
        } else {
            AiApiClient.payload(
                context, provider, model, history, request.imagePath,
                AiSecureStore.settings(context).getInt("output_budget_tokens", 8192),
                request.nativeTools
            ).also { completeBody(it, provider.type, request) }
        }
        if (provider.type == "gemini") {
            address = address.replace("{model}", URLEncoder.encode(model, "UTF-8")).replace(":generateContent", ":streamGenerateContent")
            address += (if ('?' in address) "&" else "?") + "alt=sse"
        }
        // Streaming responses must not be aborted by a total or idle timeout while the
        // model is still thinking or typing. The user can always stop the response.
        val requestClient = client.newBuilder()
            .callTimeout(0, TimeUnit.MILLISECONDS)
            .readTimeout(0, TimeUnit.MILLISECONDS)
            .build()
        val call = requestClient.newCall(
            requestBuilder(provider, address, key).apply {
                if (provider.id == "opencode") {
                    openCodeOrganizationId.takeIf { it.isNotBlank() }?.let { header("x-org-id", it) }
                }
            }.header("Accept", "text/event-stream, application/json")
                .post(body.toString().toRequestBody("application/json; charset=utf-8".toMediaType())).build()
        )
        call.enqueue(object : Callback {
            override fun onFailure(call: Call, error: IOException) {
                if (call.isCanceled()) close() else close(error)
            }
            override fun onResponse(call: Call, response: Response) {
                try {
                    response.use { reply ->
                        checkReply(reply)
                        val output = StringBuilder()
                        var completed = false
                        var hasToolCalls = false
                        var hasThinking = false
                        var providerDiagnostic = ""
                        val seenToolCalls = mutableSetOf<String>()
                        val openAiToolParts = linkedMapOf<Int, Array<StringBuilder>>()
                        val onCall: (AiEvent.ToolCall) -> Unit = {
                            val signature = it.id.takeIf(String::isNotBlank) ?: "${it.namespace}:${it.name}:${it.arguments}"
                            if (seenToolCalls.add(signature)) {
                                hasToolCalls = true
                                trySendBlocking(it)
                            }
                        }
                        fun flushOpenAiToolCalls() {
                            openAiToolParts.toSortedMap().values.forEach { parts ->
                                val id = parts[0].toString().ifBlank { UUID.randomUUID().toString() }
                                val name = parts[1].toString()
                                val arguments = parts[2].toString().ifBlank { "{}" }
                                if (name.isNotBlank()) onCall(AiEvent.ToolCall(id, name, arguments, "termux"))
                            }
                            openAiToolParts.clear()
                        }
                        val onOutput: (List<String>) -> Unit = { items ->
                            if (items.any { runCatching { JSONObject(it).optString("type") == "reasoning" }.getOrDefault(false) }) hasThinking = true
                            trySendBlocking(AiEvent.ResponseOutput(items))
                        }
                        var eventName = ""
                        val listener = object : AiApiClient.StreamListener {
                            override fun onText(fragment: String) { trySendBlocking(AiEvent.Text(fragment)) }
                            override fun onThinking(fragment: String) {
                                if (fragment.isNotBlank()) hasThinking = true
                                trySendBlocking(AiEvent.Thinking(fragment))
                            }
                            override fun onToolCall(name: String, arguments: String) {
                                onCall(AiEvent.ToolCall(UUID.randomUUID().toString(), name, arguments, "termux"))
                            }
                            override fun onToolCallDelta(index: Int, id: String, name: String, arguments: String) {
                                val parts = openAiToolParts.getOrPut(index) { Array(3) { StringBuilder() } }
                                parts[0].append(id)
                                parts[1].append(name)
                                parts[2].append(arguments)
                            }
                            override fun onToolCallsComplete() { flushOpenAiToolCalls() }
                        }
                        val source = requireNotNull(reply.body).source()
                        if (reply.header("Content-Type", "").orEmpty().contains("text/event-stream", ignoreCase = true) ||
                            source.peek().readUtf8Line()?.let { it.startsWith("data:") || it.startsWith("event:") || it.startsWith(":") } == true
                        ) {
                            val event = StringBuilder()
                            fun flush() {
                                val data = event.toString().trim()
                                event.setLength(0)
                                if (data.isBlank()) return
                                // The server can leave the HTTP body open after the last SSE event.
                                if (data == "[DONE]") {
                                    check(provider.id != "chatgpt") { "chatgpt_incomplete" }
                                    completed = true
                                } else if (provider.id == "chatgpt") {
                                    completed = ResponsesCodec.decode(data, listener, output, eventName, onCall, onOutput)
                                } else {
                                    val root = JSONObject(data)
                                    decode(provider.type, root, listener, output)?.let { providerDiagnostic = it }
                                    completed = isFinalEvent(provider.type, root, eventName)
                                }
                            }
                            while (!completed && !source.exhausted() && !call.isCanceled()) {
                                val line = source.readUtf8Line() ?: break
                                if (line.isEmpty()) { flush(); eventName = "" }
                                else if (line.startsWith("event:")) eventName = line.substring(6).trim()
                                else if (line.startsWith("data:")) {
                                    if (event.isNotEmpty()) event.append('\n')
                                    event.append(line.substring(5).trimStart())
                                }
                                check(event.length <= 2_000_000 && output.length <= 2_000_000) { "response_too_large" }
                            }
                            flush()
                        } else {
                            val raw = source.readUtf8()
                            if (provider.id == "chatgpt") completed = ResponsesCodec.decode(raw, listener, output, onCall = onCall, onOutput = onOutput)
                            else providerDiagnostic = decode(provider.type, JSONObject(raw), listener, output) ?: providerDiagnostic
                        }
                        if (!call.isCanceled()) {
                            flushOpenAiToolCalls()
                            check(provider.id != "chatgpt" || completed) { "chatgpt_incomplete" }
                            if (provider.type == "gemini" && providerDiagnostic.contains("MALFORMED_FUNCTION_CALL")) {
                                throw IOException(providerDiagnostic)
                            }
                            if (output.isBlank() && !hasToolCalls && !hasThinking) {
                                throw IOException(providerDiagnostic.ifBlank { "empty_response" })
                            }
                            trySendBlocking(AiEvent.Complete(output.toString()))
                            close()
                        }
                    }
                } catch (error: Exception) {
                    close(error)
                }
            }
        })
        awaitClose { call.cancel() }
    }

    /** Adds paired tool history and the per-request facts that the Java builders do not know about. */
    private fun completeBody(body: JSONObject, type: String, request: AiRequest) {
        val messages = body.optJSONArray("messages")
        val paired = request.chatMessages
        if (type == "openai" && messages != null && paired != null) {
            val rebuilt = JSONArray().put(messages.getJSONObject(0))
            paired.forEach { rebuilt.put(JSONObject(it)) }
            // Keep the attached image, which the builder placed on the last user message.
            val last = messages.getJSONObject(messages.length() - 1)
            val image = last.optJSONArray("content")?.optJSONObject(1)
            if (image != null) {
                for (i in rebuilt.length() - 1 downTo 1) {
                    val item = rebuilt.getJSONObject(i)
                    if (item.optString("role") == "user") {
                        item.put("content", JSONArray()
                            .put(JSONObject().put("type", "text").put("text", item.optString("content"))).put(image))
                        break
                    }
                }
            }
            body.put("messages", rebuilt)
        }
        if (request.context.isBlank()) return
        when (type) {
            "gemini" -> body.getJSONObject("systemInstruction").getJSONArray("parts")
                .put(JSONObject().put("text", request.context))
            "anthropic" -> body.put("system", body.optString("system") + "\n" + request.context)
            else -> body.optJSONArray("messages")?.optJSONObject(0)
                ?.let { it.put("content", it.optString("content") + "\n" + request.context) }
        }
    }

    private fun isFinalEvent(type: String, root: JSONObject, eventName: String): Boolean = when (type) {
        "anthropic" -> root.optString("type", eventName) == "message_stop"
        "cohere" -> root.optString("type", eventName) == "message-end"
        // TFM requests one candidate. Decode its final text/tool deltas before stopping.
        "openai" -> root.optJSONArray("choices")?.optJSONObject(0)?.let {
            !it.isNull("finish_reason") && it.optString("finish_reason").isNotBlank()
        } == true
        "gemini" -> root.optJSONArray("candidates")?.optJSONObject(0)?.let {
            !it.isNull("finishReason") && it.optString("finishReason") !in setOf("", "FINISH_REASON_UNSPECIFIED")
        } == true
        else -> false
    }

    private fun decode(type: String, root: JSONObject, listener: AiApiClient.StreamListener, output: StringBuilder): String? {
        val apiError = root.optJSONObject("error")
        if (apiError != null) {
            val rawCode = apiError.opt("code")
            val numericCode = (rawCode as? Number)?.toInt() ?: rawCode?.toString()?.toIntOrNull()
            val providerStatus = apiError.optString("status").uppercase(Locale.ROOT)
            val mappedStatus = when (providerStatus) {
                "RESOURCE_EXHAUSTED", "RATE_LIMIT_EXCEEDED" -> 429
                "UNAVAILABLE", "SERVICE_UNAVAILABLE", "OVERLOADED", "ABORTED" -> 503
                "INTERNAL", "INTERNAL_ERROR" -> 500
                "DEADLINE_EXCEEDED" -> 504
                else -> 0
            }
            val status = numericCode?.takeIf { it in 100..599 } ?: mappedStatus.takeIf { it != 0 } ?: 200
            val detail = apiError.optString("message").ifBlank {
                providerStatus.ifBlank { "provider_error" }
            }
            val retryAfter = apiError.optString("retryAfter", apiError.optString("retry_after"))
            throw ApiFailure(status, detail.take(1000), retryAfter)
        }

        AiApiClient.decode(type, root, listener, output)
        if (type == "gemini") {
            val blockReason = root.optJSONObject("promptFeedback")?.optString("blockReason").orEmpty()
            if (blockReason.isNotBlank() && blockReason != "BLOCK_REASON_UNSPECIFIED") {
                return "Gemini blocked the response: $blockReason"
            }
            val candidates = root.optJSONArray("candidates")
            if (candidates != null && candidates.length() == 0) return "Gemini returned no candidates"
            if (candidates != null) {
                for (index in 0 until candidates.length()) {
                    val reason = candidates.optJSONObject(index)?.optString("finishReason").orEmpty()
                    if (reason == "MALFORMED_FUNCTION_CALL") {
                        return "Gemini rejected a tool call because its function name or arguments did not match the declared tool schema (finishReason=MALFORMED_FUNCTION_CALL). The app now sends Gemini-native function declarations; check that the selected model supports function calling."
                    }
                    if (reason.isNotBlank() && reason !in setOf("STOP", "FINISH_REASON_UNSPECIFIED")) {
                        return "Gemini finished without text (finishReason=$reason)"
                    }
                }
            }
        }
        return null
    }

    private suspend fun openCodeCredentials(): Pair<String, String> {
        val auth = openCodeAuth
        if (auth?.state?.value?.connected == true) {
            try {
                return auth.accessToken() to auth.organizationId()
            } catch (cancelled: kotlinx.coroutines.CancellationException) {
                throw cancelled
            } catch (error: Exception) {
                val fallback = keyFor("opencode")
                if (fallback.isNotBlank()) return fallback to ""
                throw error
            }
        }
        return keyFor("opencode") to ""
    }

    private fun requestBuilder(provider: AiProvider, address: String, key: String): Request.Builder {
        require(AiProvider.isAllowedEndpoint(address)) { "https_required" }
        return Request.Builder().url(address).apply {
            if (key.isNotBlank()) {
                when (provider.type) {
                    "gemini" -> header("x-goog-api-key", key)
                    "anthropic" -> { header("x-api-key", key); header("anthropic-version", "2023-06-01") }
                    else -> header("Authorization", "Bearer $key")
                }
            }
            if (provider.id == "openrouter") {
                header("HTTP-Referer", "https://github.com/its-zain-dev/TermuxFileManager")
                header("X-Title", "Termux File Manager")
            }
        }
    }

    private fun checkReply(response: Response) {
        if (response.isSuccessful) return
        val raw = response.body?.string().orEmpty()
        val detail = runCatching { JSONObject(raw).optJSONObject("error")?.optString("message") }.getOrNull()
        throw ApiFailure(response.code, detail?.take(1000) ?: "HTTP ${response.code}", response.header("Retry-After").orEmpty())
    }

    // Only one-off checks have a deadline. Chat streams remain user-cancellable.
    private suspend fun <T : Any> providerCheck(block: suspend () -> T): T {
        val seconds = AiSecureStore.settings(context).getInt("provider_timeout_seconds", 90).coerceIn(15, 600)
        return withTimeoutOrNull(seconds * 1000L) { block() }
            ?: throw IOException(context.getString(R.string.provider_check_timeout, seconds))
    }

    suspend fun testConnection(providerId: String, model: String): String = providerCheck {
        var result = ""
        stream(AiRequest(providerId, listOf("user" to "Reply with exactly: OK"), model = model)).collect {
            if (it is AiEvent.Complete) result = it.value
        }
        result
    }

    suspend fun models(providerId: String): List<String> = providerCheck { fetchModels(providerId) }

    private suspend fun fetchModels(providerId: String): List<String> {
        val provider = AiProvider.byId(providerId)
        val endpoint = AiSecureStore.getEndpoint(context, providerId)
        val address = when (providerId) {
            "opencode" -> "https://opencode.ai/inference/v1/models"
            "opencode-go" -> "https://opencode.ai/inference/go/v1/models"
            else -> when (provider.type) {
            "chatgpt_plan" -> "https://api.openai.com/v1/models"
            "gemini" -> endpoint.substringBefore("/models/") + "/models"
            "anthropic" -> endpoint.replace("/messages", "/models")
            "cohere" -> endpoint.substringBefore("/v2/") + "/v1/models?endpoint=chat"
            else -> endpoint.replace("/chat/completions", "/models")
            }
        }
        val (key, openCodeOrganizationId) = when {
            providerId == "chatgpt" -> planToken() to ""
            providerId == "opencode" -> openCodeCredentials()
            else -> keyFor(providerId) to ""
        }
        val modelRequest = requestBuilder(provider, address, key).apply {
            if (providerId == "opencode") {
                openCodeOrganizationId.takeIf { it.isNotBlank() }?.let { header("x-org-id", it) }
            }
        }.get().build()
        val call = client.newBuilder()
            .readTimeout(0, TimeUnit.MILLISECONDS) // providerCheck bounds the entire lookup
            .build().newCall(modelRequest)
        val raw = suspendCancellableCoroutine<String> { continuation ->
            continuation.invokeOnCancellation { call.cancel() }
            call.enqueue(object : Callback {
                override fun onFailure(call: Call, error: IOException) { if (continuation.isActive) continuation.resumeWithException(error) }
                override fun onResponse(call: Call, response: Response) {
                    try {
                        response.use {
                            checkReply(it)
                            val data = it.body?.string().orEmpty()
                            if (continuation.isActive) continuation.resume(data)
                        }
                    } catch (error: Exception) {
                        if (continuation.isActive) continuation.resumeWithException(error)
                    }
                }
            })
        }
        val root = JSONObject(raw)
        val array = root.optJSONArray("data") ?: root.optJSONArray("models") ?: root.optJSONObject("data")?.optJSONArray("models") ?: JSONArray()
        val catalogFreeModels = linkedSetOf<String>()
        val models = (0 until array.length()).mapNotNull {
            val item = array.optJSONObject(it) ?: return@mapNotNull null
            if (providerId == "chatgpt") {
                if (item.optString("visibility") != "list") return@mapNotNull null
                val slug = item.getString("slug")
                modelNames[slug] = item.optString("display_name", slug)
                return@mapNotNull slug
            }
            if (provider.type == "gemini" && item.has("supportedGenerationMethods") && !item.getJSONArray("supportedGenerationMethods").toString().contains("generateContent")) return@mapNotNull null
            val modelId = item.optString("id", item.optString("name", item.optString("model"))).removePrefix("models/")
            if (providerId == "opencode" || providerId == "opencode-go") {
                // These are inference catalogs, so expose chat models only (not image,
                // embedding or decision endpoints that this assistant cannot call).
                if (item.optString("type", "chat") != "chat") return@mapNotNull null
                val inputPrice = item.optJSONObject("cost")?.optJSONObject("text")?.optJSONObject("input")?.opt("price")
                val free = (inputPrice as? Number)?.toDouble() == 0.0 ||
                    item.optBoolean("free", false) ||
                    item.optString("tier").equals("free", ignoreCase = true)
                // OpenCode Console Free models are exposed in TFM but routed through
                // the genuine local OpenCode runtime, never the direct Console endpoint.
                if (providerId == "opencode" && free) {
                    if (modelId.isNotBlank()) {
                        catalogFreeModels.add(modelId.lowercase(Locale.ROOT))
                        modelNames[modelId] = item.optString("name").ifBlank { modelId }
                    }
                    return@mapNotNull modelId.takeIf(String::isNotBlank)
                }
                modelNames[modelId] = item.optString("name").ifBlank { modelId }
                return@mapNotNull modelId.takeIf(String::isNotBlank)
            }
            modelId.takeIf(String::isNotBlank)
        }.distinct()
        if (providerId == "opencode") {
            openCodeFreeModels.clear()
            openCodeFreeModels.addAll(catalogFreeModels)
            AiSecureStore.settings(context).edit()
                .putString("opencode_console_free_models", JSONArray(openCodeFreeModels.toList()).toString())
                .apply()
        }
        return if (providerId == "chatgpt") models else models.sorted()
    }
}
