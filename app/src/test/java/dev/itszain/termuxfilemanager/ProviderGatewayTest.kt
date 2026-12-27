package dev.itszain.termuxfilemanager

import android.app.Application
import android.content.Context
import androidx.test.core.app.ApplicationProvider
import dev.itszain.termuxfilemanager.core.*
import dev.itszain.termuxfilemanager.data.*
import kotlinx.coroutines.*
import kotlinx.coroutines.flow.*
import okhttp3.*
import okhttp3.mockwebserver.*
import okhttp3.tls.*
import org.json.JSONObject
import org.junit.*
import org.junit.Assert.*
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import java.util.concurrent.TimeUnit

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [28], application = Application::class)
class ProviderGatewayTest {
    private lateinit var context: Context
    private lateinit var server: MockWebServer
    private lateinit var client: OkHttpClient
    @Before fun setup() {
        context = ApplicationProvider.getApplicationContext()
        val certificate = HeldCertificate.Builder().addSubjectAlternativeName("localhost").build()
        val serverTls = HandshakeCertificates.Builder().heldCertificate(certificate).build()
        val clientTls = HandshakeCertificates.Builder().addTrustedCertificate(certificate.certificate).build()
        server = MockWebServer(); server.useHttps(serverTls.sslSocketFactory(), false); server.start()
        client = OkHttpClient.Builder().sslSocketFactory(clientTls.sslSocketFactory(), clientTls.trustManager).build()
    }
    @After fun close() { server.shutdown(); client.dispatcher.executorService.shutdownNow(); client.connectionPool.evictAll() }
    private fun gateway(provider: String, path: String = "/v1/chat/completions"): ProviderGateway {
        AiSecureStore.settings(context).edit().putString("model_$provider", "test-model").putString("endpoint_$provider", server.url(path).toString()).commit()
        return ProviderGateway(context, client, { "test-key" }, { true })
    }
    @Test fun parsesOpenAiSseAndUsesBearerHeader() = runBlocking {
        server.enqueue(MockResponse().setHeader("Content-Type", "text/event-stream").setBody("data: {\"choices\":[{\"delta\":{\"content\":\"hello\"}}]}\n\ndata: {\"choices\":[{\"delta\":{\"content\":\" world\"}}]}\n\ndata: [DONE]\n\n"))
        val events = gateway("openai").stream(AiRequest("openai", listOf("user" to "Hi"))).toList()
        assertEquals("hello world", (events.last() as AiEvent.Complete).value)
        val request = server.takeRequest(); assertEquals("Bearer test-key", request.getHeader("Authorization"))
        assertEquals("test-model", JSONObject(request.body.readUtf8()).getString("model"))
    }
    @Test fun slowStreamSurvivesBothCallAndIdleDeadlines() = runBlocking {
        client = client.newBuilder().callTimeout(100, TimeUnit.MILLISECONDS)
            .readTimeout(100, TimeUnit.MILLISECONDS).build()
        val first = "data: {\"choices\":[{\"delta\":{\"content\":\"wait\"},\"finish_reason\":null}]}\n\n"
        val last = "data: {\"choices\":[{\"delta\":{\"content\":\"ed\"},\"finish_reason\":\"stop\"}]}\n\n"
        // QueueDispatcher also throttles the request body. Start throttling only
        // once the server has received the entire prompt.
        server.dispatcher = object : okhttp3.mockwebserver.Dispatcher() {
            override fun dispatch(request: RecordedRequest) = MockResponse()
                .setHeader("Content-Type", "text/event-stream")
                .setBody(first + last).throttleBody(first.length.toLong(), 300, TimeUnit.MILLISECONDS)
        }
        val events = withTimeout(5000) {
            gateway("openai").stream(AiRequest("openai", listOf("user" to "Hi"))).toList()
        }
        assertEquals("waited", events.filterIsInstance<AiEvent.Complete>().single().value)
    }

    @Test fun terminalEventsCompleteWithoutWaitingForSocketEof() = runBlocking {
        client = client.newBuilder().protocols(listOf(Protocol.HTTP_1_1)).build()
        for ((provider, body) in listOf(
            "openai" to "data: {\"choices\":[{\"delta\":{\"content\":\"OK\"}}]}\n\ndata: [DONE]\n\n",
            "ollama" to "data: {\"choices\":[{\"delta\":{\"content\":\"OK\"},\"finish_reason\":\"stop\"}]}\n\n",
            "gemini" to "data: {\"candidates\":[{\"content\":{\"parts\":[{\"text\":\"OK\"}]},\"finishReason\":\"STOP\"}]}\n\n",
            "anthropic" to "data: {\"delta\":{\"type\":\"text_delta\",\"text\":\"OK\"}}\n\nevent: message_stop\ndata: {}\n\n",
            "cohere" to "data: {\"text\":\"OK\"}\n\ndata: {\"type\":\"message-end\"}\n\n"
        )) {
            // Advertise another byte so reading past the terminal event would block.
            server.enqueue(MockResponse().setHeader("Content-Type", "text/event-stream")
                .setBody(body).setHeader("Content-Length", body.length + 1))
            val events = withTimeout(5000) {
                gateway(provider).stream(AiRequest(provider, listOf("user" to "Hi"))).toList()
            }
            assertEquals(provider, "OK", events.filterIsInstance<AiEvent.Complete>().single().value)
        }
    }

    @Test fun doneAloneCannotCompleteAnUnfinishedResponsesRequest() = runBlocking {
        server.enqueue(MockResponse().setHeader("Content-Type", "text/event-stream")
            .setBody("data: [DONE]\n\n"))
        val routed = client.newBuilder().addInterceptor { chain ->
            chain.proceed(chain.request().newBuilder().url(server.url("/v1/responses")).build())
        }.build()
        val api = ProviderGateway(context, routed, { "unused" }, { true }, { "plan-token" })
        val failure = runCatching { api.testConnection("chatgpt", "test-model") }.exceptionOrNull()
        assertEquals("chatgpt_incomplete", failure?.message)
    }

    @OptIn(ExperimentalCoroutinesApi::class)
    @Test fun providerChecksUseTheSavedDeadlineAndReleaseTheirCalls() = kotlinx.coroutines.test.runTest {
        AiSecureStore.settings(context).edit().putInt("provider_timeout_seconds", 26).commit()
        val api = gateway("openai")
        repeat(2) { server.enqueue(MockResponse().setSocketPolicy(SocketPolicy.NO_RESPONSE)) }
        val start = testScheduler.currentTime
        for (i in 1..2) {
            val failure = runCatching {
                if (i == 1) api.testConnection("openai", "test-model") else api.models("openai")
            }.exceptionOrNull()
            assertEquals(context.getString(R.string.provider_check_timeout, 26), failure?.message)
            assertEquals(start + 26_000L * i, testScheduler.currentTime)
        }
        withContext(Dispatchers.IO) {
            withTimeout(3000) { while (client.dispatcher.runningCallsCount() != 0) delay(10) }
        }
    }

    @Test fun openCodeExecutionCanFinishBeforePromptAcknowledgement() = runBlocking {
        server.enqueue(MockResponse().setSocketPolicy(SocketPolicy.NO_RESPONSE))
        val call = client.newCall(Request.Builder().url(server.url("/prompt")).build())
        val done = CompletableDeferred<Unit>()
        val task = async(start = CoroutineStart.UNDISPATCHED) {
            awaitOpenCodeExecution(call, done) { java.io.IOException("rejected") }
        }
        assertNotNull(server.takeRequest(5, TimeUnit.SECONDS))
        done.complete(Unit)
        withTimeout(3000) { task.await() }
        assertTrue(call.isCanceled())
    }

    @Test fun openCodePromptFailureDoesNotWaitForSessionEvent() = runBlocking {
        server.enqueue(MockResponse().setResponseCode(401))
        val call = client.newCall(Request.Builder().url(server.url("/prompt")).build())
        val failure = runCatching {
            withTimeout(3000) {
                awaitOpenCodeExecution(call, CompletableDeferred()) { java.io.IOException("HTTP ${it.code}") }
            }
        }.exceptionOrNull()
        assertEquals("HTTP 401", failure?.message)
    }

    @Test fun geminiUsesHeaderAuthAndSeparatesExposedThinking() = runBlocking {
        server.enqueue(MockResponse().setHeader("Content-Type", "text/event-stream").setBody("data: {\"candidates\":[{\"content\":{\"parts\":[{\"thought\":true,\"text\":\"summary\"},{\"text\":\"answer\"}]}}]}\n\n"))
        val events = gateway("gemini", "/v1/models/{model}:generateContent").stream(AiRequest("gemini", listOf("user" to "Hi"))).toList()
        assertEquals("summary", (events.first() as AiEvent.Thinking).value)
        assertEquals("answer", (events.last() as AiEvent.Complete).value)
        val request = server.takeRequest(); assertEquals("test-key", request.getHeader("x-goog-api-key")); assertFalse(request.path!!.contains("test-key"))
        assertTrue(JSONObject(request.body.readUtf8()).has("contents"))
    }
    @Test fun anthropicAndCoherePayloadsAndStreams() = runBlocking {
        val cases = listOf("anthropic" to "{\"type\":\"content_block_delta\",\"delta\":{\"type\":\"text_delta\",\"text\":\"answer\"}}", "cohere" to "{\"delta\":{\"message\":{\"content\":{\"text\":\"answer\"}}}}")
        for((provider, chunk) in cases) {
            server.enqueue(MockResponse().setHeader("Content-Type", "text/event-stream").setBody("data: $chunk\n\n"))
            val result = gateway(provider).stream(AiRequest(provider, listOf("user" to "Hi"))).toList()
            assertEquals("answer", (result.last() as AiEvent.Complete).value)
            val request = server.takeRequest(); val body = JSONObject(request.body.readUtf8()); assertTrue(body.has("messages"))
            if(provider == "anthropic") { assertEquals("test-key", request.getHeader("x-api-key")); assertTrue(body.has("system")) }
        }
    }
    @Test fun rateLimitRetainsRetryAfter() = runBlocking {
        server.enqueue(MockResponse().setResponseCode(429).setHeader("Retry-After", "20").setBody("{\"error\":{\"message\":\"wait\"}}"))
        try { gateway("openai").stream(AiRequest("openai", listOf("user" to "hi"))).toList(); fail("Expected HTTP error") }
        catch(error: ApiFailure) { assertEquals(429, error.status); assertEquals("20", error.retryAfter) }
    }
    @Test fun geminiStreamingErrorPreservesProviderStatusForRetryPolicy() = runBlocking {
        server.enqueue(MockResponse().setHeader("Content-Type", "text/event-stream")
            .setBody("""data: {"error":{"code":503,"status":"UNAVAILABLE","message":"This model is currently experiencing high demand."}}

"""))
        try {
            gateway("gemini", "/v1/models/{model}:generateContent")
                .stream(AiRequest("gemini", listOf("user" to "Hi"))).toList()
            fail("Expected provider overload")
        } catch (error: ApiFailure) {
            assertEquals(503, error.status)
            assertTrue(ProviderRetryPolicy.shouldRetry(error))
        }
        assertNotNull(server.takeRequest())
    }

    @Test fun normalJsonFallbackAndMalformedEvents() = runBlocking {
        server.enqueue(MockResponse().setHeader("Content-Type", "application/json").setBody("{\"choices\":[{\"message\":{\"content\":\"answer\"}}]}"))
        assertEquals("answer", (gateway("openai").stream(AiRequest("openai", listOf("user" to "hi"))).toList().last() as AiEvent.Complete).value)
        server.enqueue(MockResponse().setHeader("Content-Type", "text/event-stream").setBody("data: not-json\n\n"))
        try { gateway("openai").stream(AiRequest("openai", listOf("user" to "hi"))).toList(); fail("Expected malformed event") } catch(_: org.json.JSONException) { }
    }
    @Test fun openAiReasoningOnlyStreamIsAccepted() = runBlocking {
        server.enqueue(MockResponse().setHeader("Content-Type", "text/event-stream").setBody(
            "data: {\"choices\":[{\"delta\":{\"reasoning_content\":\"working through the problem\"}}]}\n\n" +
            "data: {\"choices\":[{\"delta\":{},\"finish_reason\":\"stop\"}]}\n\n" +
            "data: [DONE]\n\n"))
        val events = gateway("openai").stream(AiRequest("openai", listOf("user" to "Solve this"))).toList()
        assertEquals("working through the problem", events.filterIsInstance<AiEvent.Thinking>().joinToString("") { it.value })
        assertEquals("", (events.last() as AiEvent.Complete).value)
    }

    @Test fun chatGptReasoningOnlyResponseIsAcceptedForContinuation() = runBlocking {
        val final = "{\"response\":{\"status\":\"completed\",\"output\":[{\"type\":\"reasoning\",\"id\":\"rs-1\",\"summary\":[]}]}}"
        server.enqueue(MockResponse().setHeader("Content-Type", "text/event-stream")
            .setBody("event: response.completed\ndata: $final\n\n"))
        val routed = client.newBuilder().addInterceptor { chain ->
            chain.proceed(chain.request().newBuilder().url(server.url("/v1/responses")).build())
        }.build()
        AiSecureStore.settings(context).edit().putString("model_chatgpt", "test-model").commit()
        val api = ProviderGateway(context, routed, { "unused" }, { true }, { "plan-token" })
        val events = api.stream(AiRequest("chatgpt", listOf("user" to "Think through this"),
            nativeTools = setOf("app_info"))).toList()
        assertEquals("", (events.last() as AiEvent.Complete).value)
        assertEquals("reasoning", JSONObject(events.filterIsInstance<AiEvent.ResponseOutput>().single().items.single()).getString("type"))
        assertNotNull(server.takeRequest())
    }

    @Test fun cancellationClosesTheInFlightRequest() = runBlocking {
        server.enqueue(MockResponse().setSocketPolicy(SocketPolicy.NO_RESPONSE))
        val job = launch(Dispatchers.IO) { gateway("openai").stream(AiRequest("openai", listOf("user" to "hi"))).collect() }
        assertNotNull(server.takeRequest(5, TimeUnit.SECONDS))
        withTimeout(3000) { job.cancelAndJoin() }
        withTimeout(3000) { while(client.dispatcher.runningCallsCount() != 0) delay(10) }
        assertTrue(job.isCancelled)
    }
    @Test fun allExistingProviderIdsRemainSupported() {
        assertEquals(setOf("chatgpt","gemini","anthropic","openai","openrouter","groq","mistral","cohere","deepseek","xai","together","ollama","opencode","opencode-go"), AiProvider.all().map { it.id }.toSet())
    }
    @Test fun endpointPolicyAllowsLoopbackHttpAndEnforcesHttpsRemotely() {
        assertTrue(AiProvider.isAllowedEndpoint("https://api.openai.com/v1/chat/completions"))
        assertTrue(AiProvider.isAllowedEndpoint("http://127.0.0.1:11434/v1/chat/completions"))
        assertTrue(AiProvider.isAllowedEndpoint("http://localhost:8080/v1/chat/completions"))
        assertFalse(AiProvider.isAllowedEndpoint("http://example.com/v1/chat/completions"))
        assertFalse(AiProvider.isAllowedEndpoint("http://192.168.1.5:11434/v1/chat/completions"))
        assertFalse(AiProvider.isLoopbackEndpoint("https://127.0.0.1.evil.com/v1"))
    }
    @Test fun chatGptNativeToolOnlyResponseIsNotAnEmptyResponse() = runBlocking {
        val final = "{\"response\":{\"status\":\"completed\",\"output\":[{\"type\":\"function_call\",\"namespace\":\"termux\",\"name\":\"app_info\",\"call_id\":\"call-1\",\"arguments\":\"{}\"}]}}"
        server.enqueue(MockResponse().setHeader("Content-Type","text/event-stream").setBody("event: response.completed\ndata: $final\n\n"))
        val routed = client.newBuilder().addInterceptor { chain -> chain.proceed(chain.request().newBuilder().url(server.url("/v1/responses")).build()) }.build()
        AiSecureStore.settings(context).edit().putString("model_chatgpt","test-model").commit()
        val api = ProviderGateway(context,routed,{ "unused" },{ true },{ "plan-token" })
        val events = api.stream(AiRequest("chatgpt",listOf("user" to "Inspect your model"),nativeTools=setOf("app_info"))).toList()
        assertEquals("app_info",events.filterIsInstance<AiEvent.ToolCall>().single().name)
        assertEquals("",(events.last() as AiEvent.Complete).value)
        val request = server.takeRequest();assertEquals("Bearer plan-token",request.getHeader("Authorization"))
        val body=JSONObject(request.body.readUtf8())
        assertEquals("termux",body.getJSONArray("tools").getJSONObject(0).getString("name"))
        assertTrue(body.getString("instructions").contains("Never print tfm_action"))
    }


    @Test fun geminiNativeFunctionCallIsDecodedAndSentWithGoogleSchema() = runBlocking {
        AiSecureStore.settings(context).edit().putInt("rate_gap_seconds", 0).commit()
        server.enqueue(
            MockResponse().setHeader("Content-Type", "text/event-stream")
                .setBody("""data: {"candidates":[{"content":{"parts":[{"functionCall":{"name":"app_info","args":{}}}]},"finishReason":"STOP"}]}

""")
        )
        val events = gateway("gemini", "/v1/models/{model}:generateContent")
            .stream(AiRequest("gemini", listOf("user" to "Inspect your configured model"), nativeTools = setOf("app_info", "read_file")))
            .toList()
        assertEquals("app_info", events.filterIsInstance<AiEvent.ToolCall>().single().name)
        assertEquals("", (events.last() as AiEvent.Complete).value)
        val request = server.takeRequest()
        val body = JSONObject(request.body.readUtf8())
        val declarations = body.getJSONArray("tools").getJSONObject(0).getJSONArray("functionDeclarations")
        assertEquals(2, declarations.length())
        assertFalse(declarations.getJSONObject(0).has("parameters"))
        val instructions = body.getJSONObject("systemInstruction").getJSONArray("parts").getJSONObject(0).getString("text")
        assertTrue(instructions.contains("provided termux namespace functions"))
    }

    @Test fun malformedGeminiFunctionCallReturnsAnActionableDiagnostic() = runBlocking {
        server.enqueue(
            MockResponse().setHeader("Content-Type", "text/event-stream")
                .setBody("""data: {"candidates":[{"content":{"parts":[]},"finishReason":"MALFORMED_FUNCTION_CALL"}]}

""")
        )
        try {
            gateway("gemini", "/v1/models/{model}:generateContent")
                .stream(AiRequest("gemini", listOf("user" to "Use a tool"), nativeTools = setOf("app_info"))).toList()
            fail("Expected malformed function-call diagnostic")
        } catch (error: java.io.IOException) {
            assertTrue(error.message!!.contains("function name or arguments"))
            assertTrue(error.message!!.contains("MALFORMED_FUNCTION_CALL"))
        }
    }


    @Test fun openCodeDirectInferenceUsesNativeParallelToolsAndDecodesMultipleCalls() = runBlocking {
        AiSecureStore.settings(context).edit().putInt("rate_gap_seconds", 0).commit()
        server.enqueue(
            MockResponse().setHeader("Content-Type", "text/event-stream").setBody(
                """data: {"choices":[{"delta":{"tool_calls":[{"index":0,"id":"call-a","type":"function","function":{"name":"app_info","arguments":"{}"}}]}}]}

data: {"choices":[{"delta":{"tool_calls":[{"index":1,"id":"call-b","type":"function","function":{"name":"read_file","arguments":"{\"path\":\"~/README.md\"}"}}]}}]}

data: {"choices":[{"delta":{},"finish_reason":"tool_calls"}]}

"""
            )
        )
        val events = gateway("opencode", "/v1/chat/completions")
            .stream(
                AiRequest(
                    "opencode",
                    listOf("user" to "Inspect the workspace"),
                    nativeTools = setOf("app_info", "read_file")
                )
            ).toList()
        val calls = events.filterIsInstance<AiEvent.ToolCall>()
        assertEquals(2, calls.size)
        assertEquals(setOf("call-a", "call-b"), calls.map { it.id }.toSet())
        assertEquals(setOf("app_info", "read_file"), calls.map { it.name }.toSet())
        assertEquals("{\"path\":\"~/README.md\"}", calls.single { it.name == "read_file" }.arguments)
        assertEquals("", (events.last() as AiEvent.Complete).value)
        val request = server.takeRequest()
        assertEquals("Bearer test-key", request.getHeader("Authorization"))
        val body = JSONObject(request.body.readUtf8())
        assertTrue(body.getBoolean("parallel_tool_calls"))
        assertEquals("auto", body.getString("tool_choice"))
        assertEquals(2, body.getJSONArray("tools").length())
        assertTrue(body.getJSONArray("messages").getJSONObject(0).getString("content").contains("provided termux namespace functions"))
    }

    @Test fun openCodeCatalogExposesFreeModelsForLocalRuntimeAndKeepsGoIncludedModels() = runBlocking {
        val paths = mutableListOf<String>()
        val routed = client.newBuilder().addInterceptor { chain ->
            paths += chain.request().url.encodedPath
            chain.proceed(chain.request().newBuilder().url(server.url("/catalog")).build())
        }.build()
        val api = ProviderGateway(context, routed, { "test-key" }, { true })
        server.enqueue(
            MockResponse().setBody(
                """{"data":[
                    {"id":"paid-chat","type":"chat","name":"Paid chat","cost":{"text":{"input":{"price":0.5}}}},
                    {"id":"free-chat","type":"chat","name":"Free chat","cost":{"text":{"input":{"price":0}}}},
                    {"id":"image-model","type":"image","name":"Image model","cost":{"text":{"input":{"price":0.5}}}}
                ]}"""
            )
        )
        assertEquals(listOf("free-chat", "paid-chat"), api.models("opencode"))
        try {
            api.stream(AiRequest("opencode", listOf("user" to "test"), model = "free-chat")).toList()
            fail("Free Console models must be routed through the local OpenCode runtime")
        } catch (error: java.io.IOException) {
            assertEquals("opencode_inference_unavailable", error.message)
        }
        val coreRequest = server.takeRequest()
        assertEquals("Bearer test-key", coreRequest.getHeader("Authorization"))

        server.enqueue(
            MockResponse().setBody(
                """{"data":[
                    {"id":"go-included","type":"chat","name":"Go included","cost":{"text":{"input":{"price":0}}}},
                    {"id":"go-image","type":"image","name":"Go image","cost":{"text":{"input":{"price":0}}}}
                ]}"""
            )
        )
        assertEquals(listOf("go-included"), api.models("opencode-go"))
        val goRequest = server.takeRequest()
        assertEquals("Bearer test-key", goRequest.getHeader("Authorization"))
        assertEquals(
            listOf("/inference/v1/models", "/inference/go/v1/models"),
            paths
        )
    }


    @Test fun openCodeOAuthAccessAndOrganizationHeadersAreUsedForChatAndModelDiscovery() = runBlocking {
        var savedCredential = ""
        val auth = OpenCodeConsoleAuth(
            context,
            kotlinx.coroutines.CoroutineScope(kotlinx.coroutines.SupervisorJob() + Dispatchers.IO),
            client = client,
            server = server.url("/console").toString().trimEnd('/'),
            openVerification = {},
            wait = { },
            readStoredCredential = { savedCredential },
            writeStoredCredential = { savedCredential = it }
        )
        val saved = JSONObject()
            .put("access", "oauth-access")
            .put("refresh", "oauth-refresh")
            .put("expiresAt", System.currentTimeMillis() + 3_600_000)
            .put("server", server.url("/console").toString().trimEnd('/'))
            .put("email", "oauth@example.com")
            .put("orgID", "org-123")
            .put("orgName", "Test Org")
        savedCredential = saved.toString()
        auth.load()
        server.enqueue(MockResponse().setHeader("Content-Type", "text/event-stream").setBody("data: {\"choices\":[{\"delta\":{\"content\":\"OK\"},\"finish_reason\":\"stop\"}]}\n\ndata: [DONE]\n\n"))
        val api = ProviderGateway(
            context,
            client.newBuilder().addInterceptor { chain ->
                chain.proceed(chain.request().newBuilder().url(server.url("/chat/completions")).build())
            }.build(),
            { AiSecureStore.getKey(context, it) },
            { true },
            { "unused" },
            openCodeAuth = auth
        )
        api.stream(AiRequest("opencode", listOf("user" to "Say OK"), model = "test-model")).toList()
        val request = server.takeRequest()
        assertEquals("Bearer oauth-access", request.getHeader("Authorization"))
        assertEquals("org-123", request.getHeader("x-org-id"))
        server.enqueue(MockResponse().setBody("""{"data":[{"id":"paid-chat","type":"chat","name":"Paid chat","cost":{"text":{"input":{"price":0.5}}}}]}"""))
        api.models("opencode")
        val modelsRequest = server.takeRequest()
        assertEquals("Bearer oauth-access", modelsRequest.getHeader("Authorization"))
        assertEquals("org-123", modelsRequest.getHeader("x-org-id"))
    }


    @Test fun openCodeUsesSavedApiKeyWhenOAuthRefreshIsRevoked() = runBlocking {
        var storedCredential = JSONObject()
            .put("access", "expired-access")
            .put("refresh", "revoked-refresh")
            .put("expiresAt", System.currentTimeMillis() - 1000)
            .put("server", server.url("/console").toString().trimEnd('/'))
            .put("email", "oauth@example.com")
            .put("orgID", "org-revoked")
            .toString()
        val auth = OpenCodeConsoleAuth(
            context,
            kotlinx.coroutines.CoroutineScope(kotlinx.coroutines.SupervisorJob() + Dispatchers.IO),
            client = client,
            server = server.url("/console").toString().trimEnd('/'),
            openVerification = {},
            wait = { },
            readStoredCredential = { storedCredential },
            writeStoredCredential = { storedCredential = it }
        )
        auth.load()
        server.enqueue(MockResponse().setResponseCode(400).setBody("""{"error":"invalid_grant"}"""))
        server.enqueue(
            MockResponse().setHeader("Content-Type", "text/event-stream").setBody(
                """data: {"choices":[{"delta":{"content":"Recovered with API key"},"finish_reason":"stop"}]}

data: [DONE]

"""
            )
        )
        val routed = client.newBuilder().addInterceptor { chain ->
            val path = chain.request().url.encodedPath
            if (path.startsWith("/console/")) chain.proceed(chain.request())
            else chain.proceed(chain.request().newBuilder().url(server.url("/chat/completions")).build())
        }.build()
        val api = ProviderGateway(
            context,
            routed,
            { if (it == "opencode") "backup-key" else "" },
            { true },
            { "unused" },
            openCodeAuth = auth
        )
        val events = api.stream(
            AiRequest("opencode", listOf("user" to "Say hello"), model = "paid-model")
        ).toList()

        assertEquals("Recovered with API key", (events.last() as AiEvent.Complete).value)
        val refreshRequest = server.takeRequest()
        assertEquals("/console/auth/device/token", refreshRequest.path)
        val inferenceRequest = server.takeRequest()
        assertEquals("Bearer backup-key", inferenceRequest.getHeader("Authorization"))
        assertNull(inferenceRequest.getHeader("x-org-id"))
        assertFalse(auth.state.value.connected)
        assertEquals("opencode_reauthorize_required", auth.state.value.error)
    }

}
