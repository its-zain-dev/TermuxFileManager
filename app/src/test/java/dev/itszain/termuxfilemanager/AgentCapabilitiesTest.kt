package dev.itszain.termuxfilemanager

import android.app.Application
import android.content.Context
import androidx.test.core.app.ApplicationProvider
import dev.itszain.termuxfilemanager.core.AiEvent
import dev.itszain.termuxfilemanager.core.AiGateway
import dev.itszain.termuxfilemanager.core.AiRequest
import dev.itszain.termuxfilemanager.data.AgentMcp
import dev.itszain.termuxfilemanager.data.ChatRecord
import dev.itszain.termuxfilemanager.data.MessageRecord
import dev.itszain.termuxfilemanager.features.AgentAssignment
import dev.itszain.termuxfilemanager.features.AgentController
import dev.itszain.termuxfilemanager.features.AgentTools
import dev.itszain.termuxfilemanager.features.ConversationSearch
import dev.itszain.termuxfilemanager.features.CustomAgentTool
import dev.itszain.termuxfilemanager.features.CustomAgentTools
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.awaitCancellation
import kotlinx.coroutines.cancel
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withTimeout
import okhttp3.mockwebserver.MockResponse
import okhttp3.mockwebserver.MockWebServer
import org.json.JSONArray
import org.json.JSONObject
import org.junit.Assert.*
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import java.util.concurrent.atomic.AtomicInteger

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [28], application = Application::class)
class AgentCapabilitiesTest {
    private val context get() = ApplicationProvider.getApplicationContext<Context>()

    @Test fun toolRoundsContinuePast24AndRepeatedResultsTriggerGuidance() = runBlocking {
        val graph = AppGraph(context)
        AiSecureStore.settings(context).edit().putInt("rate_gap_seconds", 0).commit()
        val chat = ChatRecord("long-turn", "Long task", "openai")
        graph.dao.saveChat(chat)
        var round = 0
        val model = gateway { request -> flow {
            when (++round) {
                in 1..3 -> {
                    emit(AiEvent.ToolCall("call-$round", "app_info", "{}"))
                    emit(AiEvent.Complete(""))
                }
                4 -> {
                    assertTrue(request.history.any { it.second.contains("returned the same result repeatedly") })
                    repeat(25) { index ->
                        val args = JSONObject().put("query", "term-$index").put("scope", "current")
                        emit(AiEvent.ToolCall("search-$index", "search_conversations", args.toString()))
                    }
                    emit(AiEvent.Complete(""))
                }
                else -> emit(AiEvent.Complete("Completed the long task."))
            }
        } }
        val agent = AgentController(graph, model)
        try {
            assertTrue(agent.start(chat.id, "Inspect this project and find relevant conversations."))
            withTimeout(15_000) { agent.join(chat.id) }
            val rows = graph.dao.history(chat.id)
            assertEquals(28, rows.count { it.role == "tool_output" })
            assertTrue(rows.any { it.text == "agent_progress_guidance" })
            assertEquals("Completed the long task.", rows.last().text)
        } finally {
            agent.stopAll()
            graph.scope.cancel()
            graph.database.close()
        }
    }

    @Test fun steeringCancelsInFlightGenerationAndDiscardsPartialToolCalls() = runBlocking {
        val graph = AppGraph(context)
        AiSecureStore.settings(context).edit().putInt("rate_gap_seconds", 0).commit()
        val chat = ChatRecord("steering", "Steering", "chatgpt")
        graph.dao.saveChat(chat)
        val streaming = CompletableDeferred<Unit>()
        val cancelled = CompletableDeferred<Unit>()
        val model = gateway { request -> flow {
            if (streaming.isCompleted) {
                assertTrue(request.history.any { it.first == "user" && it.second.contains("Use the new branch.") })
                emit(AiEvent.Complete("Working on the new branch."))
            } else {
                try {
                    emit(AiEvent.ToolCall("abandoned", "app_info", "{}"))
                    streaming.complete(Unit)
                    awaitCancellation()
                } finally {
                    cancelled.complete(Unit)
                }
            }
        } }
        val agent = AgentController(graph, model)
        try {
            agent.start(chat.id, "Read the repository.")
            withTimeout(5000) { streaming.await() }
            assertTrue(agent.steer(chat.id, "Use the new branch."))
            withTimeout(5000) { cancelled.await(); agent.join(chat.id) }
            val rows = graph.dao.history(chat.id)
            assertTrue(rows.none { it.role == "tool_call" || it.role == "tool_output" })
            assertTrue(rows.any { it.role == "assistant" && it.status == "interrupted" })
            assertEquals("Working on the new branch.", rows.last().text)
        } finally {
            agent.stopAll()
            graph.scope.cancel()
            graph.database.close()
        }
    }

    @Test fun twentyTeammatesRunConcurrentlyAndReportToTheLeader() = runBlocking {
        val graph = AppGraph(context)
        val leader = ChatRecord("leader", "Lead", "openai")
        graph.dao.saveChat(leader)
        val ready = CompletableDeferred<Unit>()
        val release = CompletableDeferred<Unit>()
        val count = AtomicInteger()
        val model = gateway { request -> flow {
            assertTrue(request.context.contains("Leader chat ID: leader"))
            if (count.incrementAndGet() == 20) ready.complete(Unit)
            release.await()
            emit(AiEvent.Complete("Report from ${request.sessionTitle}"))
        } }
        val agent = AgentController(graph, model)
        try {
            val workers = agent.team.spawn(leader.id, List(20) { AgentAssignment("Worker $it", "Inspect module $it.") }).workers
            withTimeout(10_000) { ready.await() }
            assertEquals(20, agent.active.value.size)
            release.complete(Unit)
            withTimeout(10_000) { workers.forEach { agent.join(it.id) } }
            val reports = mutableListOf<String>()
            var offset = 0
            do {
                val status = agent.team.status(leader, offset = offset)
                assertEquals(21, status.getInt("total"))
                val members = status.getJSONArray("members")
                repeat(members.length()) { reports += members.getJSONObject(it).getString("report") }
                offset = status.optInt("next_offset", -1)
            } while (offset >= 0)
            assertEquals(20, reports.count { it.startsWith("Report from") })
        } finally {
            agent.stopAll()
            graph.scope.cancel()
            graph.database.close()
        }
    }

    @Test fun customToolAppearsInTheProviderSchemaAndConfigAndCanBeEdited() {
        val tool = CustomAgentTool("count_files", "Count files under a path", "printf '%s' \"\$1\"", listOf("target"), true)
        CustomAgentTools.save(context, listOf(CustomAgentTools.parse(tool.json())), createOnly = true)
        val schema = AgentTools.openAiSchemas(context, setOf(tool.name)).getJSONObject(0).getJSONObject("function")
        assertEquals(tool.name, schema.getString("name"))
        assertEquals("target", schema.getJSONObject("parameters").getJSONArray("required").getString(0))
        CustomAgentTools.save(context, listOf(tool.copy(description = "Count project files")), replace = tool.name)
        val config = JSONObject(AgentWorkspace.localConfigBytes(context).decodeToString())
        assertEquals("Count project files", config.getJSONObject("tools").getJSONArray("custom").getJSONObject(0).getString("description"))
    }

    @Test fun budgetsArePassedToProvidersWithoutAn8192TokenClamp() {
        AiSecureStore.settings(context).edit().putInt("thinking_budget_tokens", 50_000)
            .putString("thinking_level", "max").commit()
        val openAi = AiApiClient.payload(context, AiProvider.byId("openai"), "gpt-5.4", JSONArray(), "", 50_000)
        assertEquals(100_000, openAi.getInt("max_completion_tokens"))
        assertEquals("xhigh", openAi.getString("reasoning_effort"))
        val claude = AiApiClient.payload(context, AiProvider.byId("anthropic"), "claude-sonnet-4-5", JSONArray(), "", 50_000)
        assertEquals(100_000, claude.getInt("max_tokens"))
        assertEquals(50_000, claude.getJSONObject("thinking").getInt("budget_tokens"))
    }

    @Test fun historySearchFindsOlderChats() = runBlocking {
        val graph = AppGraph(context)
        try {
            graph.dao.saveChat(ChatRecord("old-chat", "Project notes", "openai"))
            graph.dao.saveChat(ChatRecord("current-chat", "Current work", "openai"))
            graph.dao.saveMessage(MessageRecord("match", "old-chat", "user", "The migration lives in Module Alpha."))
            val result = ConversationSearch(graph).search("module alpha").getJSONArray("results").getJSONObject(0)
            assertEquals("old-chat", result.getString("chat_id"))
            assertEquals("match", result.getString("message_id"))
            assertEquals(0, ConversationSearch(graph).search("module alpha", "current-chat").getJSONArray("results").length())
        } finally {
            graph.scope.cancel()
            graph.database.close()
        }
    }

    @Test fun embeddingsFindAConversationWithoutKeywordOverlap() = runBlocking {
        val graph = AppGraph(context)
        try {
            MockWebServer().use { server ->
                server.enqueue(MockResponse().setBody(
                    """{"data":[{"index":1,"embedding":[0.99,0.01]},{"index":0,"embedding":[1.0,0.0]}]}"""
                ))
                AiSecureStore.settings(context).edit().putString("agent_embedding_endpoint", server.url("/embeddings").toString())
                    .putString("agent_embedding_model", "test-model").commit()
                graph.dao.saveChat(ChatRecord("old-design", "Design review", "openai"))
                graph.dao.saveMessage(MessageRecord("semantic-match", "old-design", "assistant", "We picked the blue layout."))
                val result = ConversationSearch(graph).search("interface palette")
                assertTrue(result.getBoolean("semantic"))
                assertEquals("semantic-match", result.getJSONArray("results").getJSONObject(0).getString("message_id"))
                assertEquals("test-model", JSONObject(server.takeRequest().body.readUtf8()).getString("model"))
            }
        } finally {
            graph.scope.cancel()
            graph.database.close()
        }
    }

    @Test fun mcpDiscoversAndCallsToolsWithTheNegotiatedSession() = runBlocking {
        MockWebServer().use { server ->
            server.enqueue(MockResponse().setHeader("Mcp-Session-Id", "session-1")
                .setBody("""{"jsonrpc":"2.0","id":1,"result":{"protocolVersion":"2025-06-18"}}"""))
            server.enqueue(MockResponse().setResponseCode(202))
            server.enqueue(MockResponse().setHeader("Content-Type", "text/event-stream")
                .setBody("data: {\"jsonrpc\":\"2.0\",\"id\":2,\"result\":{\"tools\":[{\"name\":\"inspect\"}]}}\n\n"))
            server.enqueue(MockResponse().setBody("""{"jsonrpc":"2.0","id":3,"result":{"content":[{"type":"text","text":"Ready"}]}}"""))
            val servers = JSONArray().put(JSONObject().put("name", "local").put("url", server.url("/mcp").toString()))
            AiSecureStore.settings(context).edit().putBoolean("agent_mcp_enabled", true)
                .putString("agent_mcp_servers", servers.toString()).commit()
            val mcp = AgentMcp(context)
            assertTrue(mcp.list("local").getBoolean("ok"))
            assertTrue(mcp.call("local", "inspect", JSONObject()).getBoolean("ok"))
            server.takeRequest()
            server.takeRequest()
            assertEquals("session-1", server.takeRequest().getHeader("Mcp-Session-Id"))
            val call = server.takeRequest()
            assertEquals("2025-06-18", call.getHeader("MCP-Protocol-Version"))
            assertEquals("tools/call", JSONObject(call.body.readUtf8()).getString("method"))
        }
    }

    private fun gateway(get: (AiRequest) -> Flow<AiEvent>): AiGateway = object : AiGateway {
        override fun stream(request: AiRequest) = get(request)
    }
}
