package dev.itszain.termuxfilemanager

import android.app.Application
import androidx.test.core.app.ApplicationProvider
import dev.itszain.termuxfilemanager.core.*
import dev.itszain.termuxfilemanager.data.*
import dev.itszain.termuxfilemanager.features.*
import dev.itszain.termuxfilemanager.ui.*
import kotlinx.coroutines.*
import kotlinx.coroutines.flow.*
import org.json.JSONObject
import org.junit.Assert.*
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [28], application = Application::class)
class WorkbenchTest {
    @Test fun projectChangesHandlePlainFoldersAndGitWorkTrees() {
        val folder = java.nio.file.Files.createTempDirectory("CodeSkiff diff ").toFile()
        fun command(vararg args: String): String {
            val process = ProcessBuilder(*args).directory(folder).redirectErrorStream(true).start()
            val output = process.inputStream.bufferedReader().readText()
            assertEquals(output, 0, process.waitFor())
            return output
        }
        fun diff() = command("sh", "-c", AssistantDiff.projectDiffCommand).trim()
        try {
            assertEquals("TFM_OUTSIDE_WORK_TREE", diff())
            command("git","init","-q")
            assertEquals("", diff())
            val file = java.io.File(folder, "project.txt")
            file.writeText("first\n")
            command("git","add","project.txt")
            assertTrue(diff().contains("+first"))
            command("git","-c","user.name=Fixture","-c","user.email=test@example.invalid","commit","-qm","Initial")
            file.writeText("second\n")
            assertTrue(diff().contains("+second"))
        } finally {
            folder.deleteRecursively()
        }
    }

    @Test fun toolTabsCanBeClosedAndReopenedIndependently() {
        val all = DeskLayout().open("codex").open("opencode").open("antigravity")
        val saved = DeskLayout.read(all.close("opencode").close("antigravity").json())
        assertEquals(listOf("files", "codex"), saved.tabs)
        assertEquals(listOf("opencode", "antigravity"), saved.closed)
        assertEquals(all, saved.open("opencode").open("antigravity"))
    }

    @Test fun tabOrderPinsAndSplitsPersist() {
        val initial = DeskLayout(split="assistant",ratio=.4f).open("/work/a.kt").open("terminal").open("terminal")
        val layout = initial.copy(pinned=initial.pinned+"/work/a.kt").move("terminal",-1)
        assertEquals(listOf("files","terminal","/work/a.kt"),layout.tabs)
        assertEquals(layout, layout.close("/work/a.kt"))
        assertEquals(layout, DeskLayout.read(layout.json()))
        assertEquals(.75f, DeskLayout.read(layout.json().put("ratio",2)).ratio)
        assertEquals("", DeskLayout.read(layout.json().put("split","unknown")).split)
    }

    @Test fun diffKeepsContextAlignedAndExtensionsRejectUnknownActions() {
        val diff = splitDiff("@@\n-old\n+new\n+extra\n context")
        assertEquals("-old" to "+new", diff[1])
        assertEquals(null to "+extra", diff[2])
        assertEquals(" context" to " context", diff[3])
        val valid = """{"title":"Demo","actions":[{"type":"note","label":"Help","value":"ok"}]}"""
        assertEquals("Demo", parseExtension(valid).getString("title"))
        assertTrue(runCatching { parseExtension(valid.replace("note","auto")) }.isFailure)
    }

    @Test fun nestedFoldsAndSimultaneousReplacements() {
        val lines = listOf("top", "  child", "    body", "  sibling", "end")
        assertEquals(mapOf(0 to 4, 1 to 3), foldEnds(lines))
        assertEquals("xyz a xyz", replaceLocations("a a a", setOf(4,0), "a", "xyz"))
        assertTrue(runCatching { replaceLocations("abc", setOf(0), "x", "") }.isFailure)
    }

    @Test fun livePreviewAndCompletions() {
        val code = "Greeting Greetings Gre"
        assertEquals(listOf("Greeting","Greetings"),completions(code,code.length))
        assertTrue(completions("",0).isEmpty())
        val blocks = artifacts("before\n```html\n<h1>Title</h1>\n```\n```js\nlet i=2\n```")
        assertEquals(listOf("html","js"),blocks.map { it.language })
        assertTrue(blocks.first().source.contains("Title"))
    }

    @Test fun queuedTasksStayOutOfContextUntilClaimedAndPinsSurviveCompaction() {
        val rows = listOf(
            MessageRecord("a","chat","user","Keep this",metadata="""{"context_pin":true}"""),
            MessageRecord("b","chat","assistant","old response"),
            MessageRecord("c","chat","summary","Summary",metadata="""{"upto":"b"}"""),
            MessageRecord("d","chat","queued","future task"))
        val visible = AgentHistory.activeRows(rows)
        assertEquals(listOf("c","a"),visible.map { it.id })
    }

    @Test fun queuedTurnConsumedOnceAndAskPreventsToolExecution() = runBlocking {
        val graph=AppGraph(ApplicationProvider.getApplicationContext<Application>())
        val prefs=AiSecureStore.settings(graph.context)
        prefs.edit().putString("workspace_mode","Ask").putInt("rate_gap_seconds",0).commit()
        val row=MessageRecord("queued-task","chat","queued","inspect",status="pending")
        graph.dao.saveChat(ChatRecord("chat","Chat","openai"))
        graph.dao.saveMessage(row)
        var ran=false
        val agent=AgentController(graph,object: AiGateway {
            override fun stream(request: AiRequest) = flow {
                assertTrue(request.nativeTools.isEmpty())
                assertTrue(request.context.contains("No actions"))
                ran=true
                emit(AiEvent.Complete("Answer",inputTokens=20,outputTokens=5))
            }
        })
        try {
            assertTrue(agent.dequeue(row))
            withTimeout(10000) { agent.join("chat") }
            assertTrue(ran)
            assertTrue(graph.dao.queued().first().isEmpty())
            assertEquals(20,JSONObject(graph.dao.usage().first().single().metadata).getInt("usage_in"))
            assertEquals(0,graph.dao.takeQueued(row.id))
            assertEquals(1,graph.dao.history("chat").count { it.role=="user" })
        } finally {
            agent.stopAll()
            graph.scope.cancel()
            graph.database.close()
        }
    }
}
