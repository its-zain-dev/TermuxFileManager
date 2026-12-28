package dev.itszain.termuxfilemanager.features

import dev.itszain.termuxfilemanager.data.MessageRecord
import dev.itszain.termuxfilemanager.data.RemoteAgent
import org.json.JSONObject
import org.junit.Assert.*
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [28], application = android.app.Application::class)
class WorkerSpaceTest {
    @get:Rule val tmp = TemporaryFolder()

    @Test fun privateFilesAndToolRestrictions() {
        val one = WorkerSpace(tmp.root, "one")
        val two = WorkerSpace(tmp.root, "two")
        fun request(tool: String, path: String) =
            AgentAction(tool, JSONObject().put("path", path).put("text", "ok").toString())
        one.execute(request("create_file", "/work/src/test"))
        assertEquals("ok", JSONObject(one.execute(request("read_file", "src/test"))).getString("text"))
        assertTrue(runCatching { two.execute(request("read_file", "src/test")) }.isFailure)
        for (path in listOf("../x", "/work/../a", "/work2/x", "/etc/passwd")) {
            assertTrue(runCatching { one.execute(request("create_file", path)) }.isFailure)
        }
        for (tool in listOf("run_shell", "mcp_call", "team_file", "install_skill", "search_conversations", "browser")) {
            assertFalse(tool in WorkerSpace.allowed)
        }
    }

    @Test fun peerMessagesReachChatCompletions() {
        val note = MessageRecord("note", "worker", "team_message", "input ready",
            metadata = JSONObject().put("expanded_prompt", "[peer] input ready").toString())
        assertEquals("[peer] input ready", JSONObject(AgentHistory.chatMessages(listOf(note)).single()).getString("content"))
    }

    @Test fun timeLimitsAndIndependentReviews() {
        val effort = AgentEffort(120, 0)
        assertEquals(4, List(5) { effort.next(0) }.filterNotNull().distinct().size)
        assertNull(AgentEffort(5, 0).next(300000))
        assertNull(AgentEffort(0, 0).next(0))
    }

    @Test fun sshDestinationCannotSupplyOptions() {
        assertEquals(listOf("-p","2222","dev@host"), RemoteAgent.destination("dev@host:2222"))
        listOf("-oProxyCommand=x", "host;echo", "host:99999", "user:pass@host", "host x").forEach {
            assertTrue(runCatching { RemoteAgent.destination(it) }.isFailure)
        }
    }
}
