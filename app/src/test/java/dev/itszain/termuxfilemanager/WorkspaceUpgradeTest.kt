package dev.itszain.termuxfilemanager

import android.app.Application
import androidx.test.core.app.ApplicationProvider
import dev.itszain.termuxfilemanager.core.*
import dev.itszain.termuxfilemanager.data.*
import dev.itszain.termuxfilemanager.features.*
import dev.itszain.termuxfilemanager.ui.*
import kotlinx.coroutines.*
import kotlinx.coroutines.flow.*
import org.json.*
import org.junit.*
import org.junit.Assert.*
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk=[28], application=Application::class)
class WorkspaceUpgradeTest {
    @Test fun protocolIsNeverCommittedAtAnySplit() {
        val control = """{"status":"continue","content":"سأفحص الملف","tool_calls":[{"function":{"name":"run_shell","arguments":"{\"command\":\"echo }\"}"}}]}"""
        for (split in 0..control.length) {
            val stream=AssistantStream()
            stream.append("مرحبا " + control.take(split))
            assertFalse(stream.text().contains("{"))
            stream.append(control.drop(split))
            assertEquals("مرحبا سأفحص الملف",stream.text(true))
        }
        for ((key, value) in listOf("role" to "tool", "type" to "tool_result", "type" to "reasoning")) {
            val frame = """{"$key":"$value","status":"completed","content":"hidden"}"""
            assertEquals("", AssistantStream.historical(frame))
        }
        val broken=AssistantStream()
        broken.append("""{"tool_calls":[{"id":"abc","arg""")
        assertTrue(broken.incomplete())
        assertEquals("",broken.text(true))
        assertEquals("answer",AssistantStream.historical("<think>hidden</think>answer"))
        val sample="""{"status":"ok","values":[1,2,3]}"""
        assertEquals(sample,AssistantStream.historical(sample))
        assertEquals(control,AssistantStream.historical(control,true))
        val old=MessageRecord("old","1","assistant",control,thinking="private")
        val display=Transcript().project(listOf(old)).single().row
        assertEquals("سأفحص الملف",display.text)
        assertTrue(display.thinking.isEmpty())
    }

    @Test fun remoteReplayDoesNotDuplicateOrLeaveStreamingRows() = runBlocking {
        val context = ApplicationProvider.getApplicationContext<Application>()
        val db=AppDatabase.create(context,"replay")
        try {
            val store=RemoteHistory(db)
            val page=JSONObject("""{"cursor":1,"members":[],"events":[{"id":2,"role":"stream","body":"some text"}]}""")
            store.merge("chat",page)
            store.merge("chat",page)
            assertEquals(1,db.dao().history("chat").size)
            val next=JSONObject("""{"cursor":2,"members":[],"events":[{"id":2,"role":"interrupted","body":"some text"}]}""")
            store.merge("chat",next)
            store.merge("chat",page)
            assertEquals(2L,store.cursor("chat"))
            assertEquals("interrupted",db.dao().history("chat").single().status)
        } finally { db.close() }
    }

    @Test fun tabsProjectionAndRichBlocks() {
        val layout=DeskLayout().open("assistant").open("terminal").open("terminal").closeOthers("assistant")
        assertEquals(listOf("files","assistant"),layout.tabs)
        assertEquals("terminal",DeskLayout.read(layout.json()).closed.last())
        val history = List(600) { MessageRecord(it.toString(),"chat","user","مرحبا Android $it") }
        val cache=Transcript()
        assertEquals(600,cache.project(history).size)
        val rows=history+MessageRecord("stream","chat","assistant","abc ".repeat(25000),status="streaming")
        assertEquals(100000,cache.project(rows).last().row.text.length)
        for (type in listOf("area","pie","line","bar","scatter","progress")) {
            assertNotNull(RichBlock.parse("chart","""{"type":"$type","labels":["A","ب"],"values":[5,15]}"""))
        }
        assertNull(RichBlock.parse("chart","""{"type":"progress","labels":["a"],"values":[110]}"""))
        assertNull(RichBlock.parse("mermaid","flowchart TD\nA --> <script>"))
        assertNotNull(RichBlock.parse("mermaid","flowchart LR\nA --> B"))
        assertNull(RichBlock.parse("artifact","""{"type":"run_shell","items":["echo"]}"""))
    }

    @Test fun scopedGrantsAndSshParsing() {
        val server=ServerProfile.parse("ssh root@cz-prg04.altare.global -p 25332")
        assertEquals("root@cz-prg04.altare.global:25332",server.address)
        assertEquals("user@::1:2222",ServerProfile.parse("ssh -p 2222 user@[::1]").address)
        assertTrue(runCatching { ServerProfile.parse("ssh user@host ; pwd") }.isFailure)
        val project="/project"
        val rule=ApprovalPolicy("smart")
        val cmd=AgentAction("run_shell","""{"command":"./gradlew test","workdir":"/project"}""")
        assertTrue(ApprovalPolicy().needsReview(cmd,project,false))
        assertFalse(rule.needsReview(cmd,project,false))
        assertTrue(rule.needsReview(cmd.copy(json=cmd.json.replace("/project","/project2")),project,false))
        val other=AgentAction("run_shell","""{"command":"pwd","workdir":"/project"}""")
        assertTrue(rule.needsReview(other,project,false))
        val auto=rule.copy(mode="auto",commands=setOf("pwd"))
        assertFalse(auto.needsReview(other,project,false))
        assertTrue(auto.copy(expires=100).needsReview(other,project,false,101))
        assertTrue(auto.copy(review=setOf("run_shell")).needsReview(other,project,false))
        assertTrue(auto.needsReview(other,project,true))
        assertFalse(Secrets.redactJson("""{"password":"private","text":"Bearer abcd00001111"}""").contains("private"))
        assertFalse(Secrets.mask("token=abcd00001111").contains("abcd00001111"))
    }

    @Test fun parallelCallsAndRetriesStayPaired() = runBlocking {
        val ctx=ApplicationProvider.getApplicationContext<Application>()
        val graph=AppGraph(ctx)
        val id="batch-chat"
        AiSecureStore.settings(ctx).edit().putInt("rate_gap_seconds",0).commit()
        graph.dao.saveChat(ChatRecord(id,"test","openai"))
        var rounds=0
        val agent=AgentController(graph, object : AiGateway {
            override fun stream(request: AiRequest) = flow {
                if (++rounds==1) {
                    repeat(34) {
                        emit(AiEvent.ToolCall("call-$it","app_info","{}"))
                        emit(AiEvent.ToolCall("call-$it","app_info","{}"))
                    }
                    emit(AiEvent.Complete(""))
                } else {
                    emit(AiEvent.Thinking("hidden"))
                    val message="النتيجة Android ".repeat(1500)
                    message.chunked(11).forEach { emit(AiEvent.Text(it)) }
                    emit(AiEvent.Complete(message))
                }
            }
        })
        try {
            assertTrue(agent.start(id,"inspect model"))
            withTimeout(30000) { agent.join(id) }
            val rows=graph.dao.history(id)
            assertEquals(34,rows.count { it.role=="tool_call" && it.status=="complete" })
            assertEquals(34,rows.count { it.role=="tool_output" })
            val actions=Transcript().project(rows).flatMap { it.tools }
            assertEquals(34,actions.size)
            assertTrue(actions.all { it.output.isNotBlank() })
            assertTrue(rows.none { it.thinking.contains("hidden") })
            assertTrue(rows.last().text.length>15000)
        } finally { graph.scope.cancel(); graph.database.close() }
    }
}
