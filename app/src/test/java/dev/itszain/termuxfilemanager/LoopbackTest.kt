package dev.itszain.termuxfilemanager

import android.app.Application
import androidx.test.core.app.ApplicationProvider
import dev.itszain.termuxfilemanager.core.*
import dev.itszain.termuxfilemanager.data.*
import kotlinx.coroutines.*
import org.json.JSONObject
import org.junit.*
import org.junit.Assert.*
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import java.io.File

@RunWith(RobolectricTestRunner::class)
@Config(sdk=[28], application=Application::class)
class LoopbackTest {
    @Test fun disconnectWhileModelWorksAndSyncAfterReopening() = runBlocking {
        val fixture=System.getenv("TFM_LOOPBACK_DIR")
        Assume.assumeNotNull(fixture)
        val dir=File(requireNotNull(fixture))
        val config=JSONObject(dir.resolve("config").readText())
        val profile=ServerProfile(host="127.0.0.1",user="tfm",port=config.getInt("port"),fingerprint=config.getString("pin"))
        val ctx=ApplicationProvider.getApplicationContext<Application>()
        fun connect()=AppGraph(ctx,SshConnection(profile){ config })
        suspend fun close(graph: AppGraph) {
            graph.ssh?.close()
            graph.scope.cancel()
            graph.database.close()
        }
        val provider=okhttp3.mockwebserver.MockWebServer()
        provider.start()
        val filename="offline-"+java.util.UUID.randomUUID()+".txt"
        val args=JSONObject().put("path",filename).put("text","complete")
        val tool=JSONObject().put("index",0).put("id","call").put("function",
            JSONObject().put("name","create_file").put("arguments",args.toString()))
        val change=JSONObject().put("tool_calls",org.json.JSONArray().put(tool))
        fun response(body:JSONObject)=okhttp3.mockwebserver.MockResponse().setHeader("Content-Type","text/event-stream")
            .setBody("data: {\"choices\":[{\"delta\":$body,\"finish_reason\":\"stop\"}]}\n\ndata: [DONE]\n\n")
        provider.enqueue(response(change).setBodyDelay(2,java.util.concurrent.TimeUnit.SECONDS))
        provider.enqueue(response(JSONObject().put("content","انتهى العمل")))
        var graph=connect()
        try {
            val client=RemoteAgent(graph,"")
            client.request(JSONObject().put("op","install"))
            dir.resolve("project").mkdirs()
            client.request(JSONObject().put("op","configure").put("workspace","~/project").put("model","fixture")
                .put("endpoint","http://127.0.0.1:"+provider.port+"/chat"))
            val chat=client.request(JSONObject().put("op","start").put("text","تحقق من الملف")
                .put("browser",false).put("minutes",0)
                .put("policy",dev.itszain.termuxfilemanager.features.ApprovalPolicy(mode="auto").json())).getString("agent")
            close(graph)
            val file=dir.resolve("project").resolve(filename)
            withTimeout(15000) { while (!file.exists()) delay(100) }
            assertEquals("complete",file.readText())
            graph=connect()
            val again=RemoteAgent(graph,"")
            val history=RemoteHistory(graph.database)
            withTimeout(15000) {
                do {
                    val page=again.request(JSONObject().put("op","sync").put("agent",chat).put("cursor",history.cursor(chat)))
                    history.merge(chat,page)
                    delay(100)
                } while (page.getJSONArray("members").getJSONObject(0).getString("status")!="done")
            }
            val rows=graph.dao.history(chat)
            assertEquals(1,rows.count { it.role=="tool_output" })
            assertEquals("انتهى العمل",rows.last().text)
            val events=again.request(JSONObject().put("op","watch")).getJSONArray("entries")
            val event=List(events.length()) { events.getJSONObject(it) }.first { it.optString("agent")==chat }
            assertEquals("done",event.getString("kind"))
            repeat(2) { TaskNotifications.emit(ctx,"done",event.getString("id"),chat,profile.id) }
            val alerts=ctx.getSystemService(android.app.NotificationManager::class.java).activeNotifications
            assertEquals(1,alerts.count { it.tag=="task" })
            assertEquals(android.app.Notification.VISIBILITY_PRIVATE, alerts.first { it.tag=="task" }.notification.visibility)
        } finally {
            close(graph)
            provider.shutdown()
        }
    }

    @Test fun interactivePtyPreservesBytesAndSize() = runBlocking {
        val fixture = System.getenv("TFM_LOOPBACK_DIR")
        Assume.assumeNotNull(fixture)
        val config = JSONObject(File(requireNotNull(fixture), "config").readText())
        val profile = ServerProfile(host="127.0.0.1", user="tfm", port=config.getInt("port"), fingerprint=config.getString("pin"))
        val ssh = SshConnection(profile) { config }
        val bytes = java.io.ByteArrayOutputStream()
        val terminal = RemoteTerminal(ssh, this, "test") { bytes.write(it) }
        fun text() = bytes.toString("UTF-8")
        try {
            terminal.resize(52, 30)
            terminal.start("~/")
            withTimeout(10000) {
                while (!text().contains("xterm-256color 52x30")) delay(20)
                val input = "سلام\r\u001b[?1049h\u001b[A"
                input.forEach { terminal.send(it.toString()) }
                while (!text().contains(input)) delay(20)
                terminal.resize(72, 18)
                while (!text().contains("72x18")) {
                    terminal.send("\u0005")
                    delay(100)
                }
            }
        } finally {
            terminal.close()
            ssh.close()
        }
    }

    @Test fun testSsh() = runBlocking {
        val fixture=System.getenv("TFM_LOOPBACK_DIR")
        Assume.assumeNotNull(fixture)
        val dir=File(requireNotNull(fixture))
        val config=JSONObject(dir.resolve("config").readText())
        val profile=ServerProfile(host="127.0.0.1",user="tfm",port=config.getInt("port"),fingerprint=config.getString("pin"))
        val ctx=ApplicationProvider.getApplicationContext<Application>()
        val first = SshConnection(profile.copy(fingerprint="")) { config }
        val challenge = runCatching { first.open() }.exceptionOrNull()
        assertEquals(profile.fingerprint, (challenge as VerifyHost).fingerprint)
        val changed=SshConnection(profile.copy(fingerprint="wrong")) { config }
        assertTrue(runCatching { changed.open() }.isFailure)
        val password=SshConnection(profile) { config }
        val session = password.open()
        assertEquals(config.getString("host_type"), session.hostKey.type)
        assertTrue(password.probe().contains("Linux"))
        // A transport deadline must reach WorkManager as a retryable error.
        // Cancelling the caller, in contrast, should still cancel the work.
        val timeout = runCatching { password.exec("sleep 1", timeout = 100) }.exceptionOrNull()
        assertTrue(timeout is java.net.SocketTimeoutException)
        assertEquals("tfm-test",password.exec("printf tfm-test").stdout)
        password.close()
        val ssh=SshConnection(profile) { JSONObject().put("key",dir.resolve("key.pem").readText()) }
        val graph=AppGraph(ctx,ssh)
        try {
            assertTrue(ssh.probe().isNotEmpty())
            assertTrue(graph.files.list("~/").entries.any { it.name=="hello.txt" })
            val old=graph.files.read("~/hello.txt")
            graph.files.write(old.copy(text="After SSH"))
            assertEquals("After SSH",graph.files.read("~/hello.txt").text)
            assertEquals("After SSH",dir.resolve("hello.txt").readText())
            val info=graph.commands.execute(CommandSpec("pwd",terminal="builtin"))
            assertEquals(dir.absolutePath,info.stdout.trim())
            assertTrue(runCatching { graph.termux.submit(CommandSpec("pwd")) }.isFailure)
            val client = RemoteAgent(graph, "")
            dir.resolve(".tfm-agent/remote_agent.py").delete()
            val missing = runCatching { client.request(JSONObject().put("op","tasks")) }.exceptionOrNull()
            assertTrue(missing is MissingRemoteAgent)
            assertEquals(2, client.request(JSONObject().put("op","install")).getInt("version"))
            assertTrue(client.request(JSONObject().put("op","tasks")).has("tasks"))
            ssh.close()
            assertEquals(dir.absolutePath,graph.commands.execute(CommandSpec("pwd",terminal="termux")).stdout.trim())
            assertEquals(0,graph.commands.execute(CommandSpec("printf ok")).exitCode)
        } finally {
            ssh.close()
            graph.scope.cancel()
            graph.database.close()
        }
    }
}
