package dev.itszain.termuxfilemanager

import android.app.Application
import android.content.Intent
import android.graphics.Bitmap
import androidx.core.graphics.drawable.toBitmap
import androidx.compose.foundation.layout.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import dev.itszain.termuxfilemanager.ui.*
import androidx.core.view.drawToBitmap
import androidx.compose.ui.test.*
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.test.core.app.ApplicationProvider
import dev.itszain.termuxfilemanager.data.*
import kotlinx.coroutines.*
import org.junit.*
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.*

@RunWith(RobolectricTestRunner::class)
@Config(sdk=[34], application=Application::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
class ChatLayoutTest {
    init {
        // Only debug bundles ui-test-manifest. Register the Compose host in Robolectric
        // before the rule launches it, without shipping a test activity in release.
        val app = ApplicationProvider.getApplicationContext<Application>()
        val host = android.content.ComponentName(app, androidx.activity.ComponentActivity::class.java)
        org.robolectric.Shadows.shadowOf(app.packageManager).addActivityIfNotPresent(host)
    }

    @get:Rule val ui = createComposeRule()

    @Test @Config(qualifiers="ar-rEG-ldrtl-w360dp-h800dp-port-mdpi") fun smallPhone() = render(360)
    @Test @Config(qualifiers="ar-rEG-ldrtl-w412dp-h900dp-port-mdpi") fun phone() = render(412)
    @Test @Config(qualifiers="ar-rEG-ldrtl-w600dp-h960dp-port-mdpi") fun tablet() = render(600)
    @Test @Config(qualifiers="en-rUS-ldltr-w840dp-h620dp-land-mdpi") fun landscape() = render(840)

    @Test @Config(qualifiers="ar-rEG-ldrtl-w412dp-h960dp-port-mdpi")
    fun mixedMediaAndInteractiveChart() {
        val app=ApplicationProvider.getApplicationContext<Application>()
        val file=java.io.File(app.filesDir,"attachment.png")
        val icon=requireNotNull(app.getDrawable(R.mipmap.ic_launcher)).toBitmap(96,96)
        file.outputStream().use { icon.compress(Bitmap.CompressFormat.PNG,100,it) }
        val fence="\u0060\u0060\u0060"
        val body="## زمن البناء\n\n| المهمة | الزمن |\n| --- | --- |\n| debug | 4 s |\n| release | 12 s |\n\n"+
            fence+"chart\n"+"""{"type":"bar","labels":["debug","release"],"values":[4,12]}"""+"\n"+fence+
            "\n\n"+fence+"bash\n./gradlew assembleDebug\n"+fence
        lateinit var screen:android.view.View
        ui.setContent {
            screen=androidx.compose.ui.platform.LocalView.current
            TfmTheme("dark") {
                androidx.compose.material3.Surface(Modifier.fillMaxSize()) {
                    Column(Modifier.padding(16.dp)) {
                        ChatImage(file.path,"Test attachment",true)
                        TfmMarkdownView(body)
                    }
                }
            }
        }
        ui.waitUntil(10000) { ui.onAllNodesWithContentDescription("Test attachment").fetchSemanticsNodes().isNotEmpty() }
        ui.onNodeWithText("./gradlew assembleDebug",substring=true).assertExists()
        ui.onAllNodesWithText("debug",substring=true).assertCountEquals(2)
        ui.waitForIdle()
        val capture=ui.runOnIdle { screen.drawToBitmap() }
        System.getProperty("tfm.screenshots")?.let { dir ->
            java.io.File(dir,"chat-rich.png").outputStream().use { capture.compress(Bitmap.CompressFormat.PNG,100,it) }
        }
    }

    @Test @Config(qualifiers="ar-rEG-ldrtl-w840dp-h620dp-land-mdpi")
    fun shortAndLongCodeOnTablet() {
        val source = "val message = " + "abcdefgh".repeat(40)
        val fence = "\u0060\u0060\u0060"
        ui.setContent {
            TfmTheme("dark") {
                Column(Modifier.fillMaxSize()) {
                    TfmMarkdownView(fence + "bash\nls\n" + fence) { }
                    TfmMarkdownView(fence + "kotlin\n" + source + "\n" + fence)
                }
            }
        }
        val short = ui.onNodeWithText("ls")
        short.assertIsDisplayed()
        Assert.assertTrue(short.getUnclippedBoundsInRoot().let { it.right - it.left } < 260.dp)
        val line = ui.onNodeWithText(source)
        line.assertWidthIsEqualTo(720.dp)
        line.performSemanticsAction(androidx.compose.ui.semantics.SemanticsActions.ScrollBy) {
            Assert.assertTrue(it(180f, 0f))
        }
        ui.onAllNodesWithContentDescription("خيارات الكود").onFirst().performClick()
        ui.onNodeWithText("أرقام الأسطر").performClick()
        ui.onNodeWithText("  1  ls").assertIsDisplayed()
    }

    @Test @Config(qualifiers="ar-rEG-ldrtl-w360dp-h800dp-port-mdpi")
    fun remoteHeaderAndExplicitReconnect() {
        val dir = System.getenv("TFM_LOOPBACK_DIR")
        Assume.assumeNotNull(dir)
        val config = org.json.JSONObject(java.io.File(requireNotNull(dir), "config").readText())
        val profile = ServerProfile(host = "127.0.0.1", user = "tfm", port = config.getInt("port"),
            fingerprint = config.getString("pin"))
        val ssh = SshConnection(profile) { config }
        val graph = AppGraph(ApplicationProvider.getApplicationContext<Application>(), ssh)
        runBlocking(Dispatchers.IO) {
            val remote = RemoteAgent(graph, "")
            remote.request(org.json.JSONObject().put("op","install"))
            java.io.File(dir, "project").mkdirs()
            remote.request(org.json.JSONObject().put("op","configure").put("workspace","~/project")
                .put("model","fixture").put("endpoint","http://127.0.0.1:8000/chat"))
            ssh.close()
            ssh.paused = true
        }
        graph.ready.value = true
        val intent = Intent().putExtra("route", "assistant")
        ui.setContent { TfmApp(graph, intent) }
        ui.waitUntil(15000) { ui.onAllNodesWithText("إعادة المحاولة").fetchSemanticsNodes().isNotEmpty() }
        ui.onNodeWithTag("desk-header").assertHeightIsEqualTo(48.dp)
        ui.onNodeWithText(profile.host).assertIsDisplayed().assertHasClickAction()
        ui.onNodeWithContentDescription("قائمة المحادثة").assertIsDisplayed()
        Assert.assertFalse(ssh.state.value.online)
        ui.onNodeWithText("إعادة المحاولة").performClick()
        ui.waitUntil(20000) {
            ui.onAllNodesWithText("إعادة المحاولة").fetchSemanticsNodes().isEmpty() && ssh.state.value.online
        }
        ui.onNodeWithContentDescription("متصل").assertIsDisplayed()
        runBlocking { ssh.close() }
        graph.scope.cancel()
    }

    @Test @Config(qualifiers="en-rUS-ldltr-w360dp-h800dp-port-mdpi")
    fun foldersUseOneToolbarAndKeepTabs() {
        val dir = System.getenv("TFM_LOOPBACK_DIR")
        Assume.assumeNotNull(dir)
        val base = java.io.File(requireNotNull(dir))
        val config = org.json.JSONObject(base.resolve("config").readText())
        val folder = base.resolve("sample-project")
        folder.mkdirs()
        folder.resolve("app").mkdirs()
        folder.resolve("docs").mkdirs()
        folder.resolve("settings.gradle").writeText("rootProject.name = \"Desk\"")
        folder.resolve("README.md").writeText("# Desk")
        val profile = ServerProfile(host="127.0.0.1", user="tfm", port=config.getInt("port"),
            fingerprint=config.getString("pin"), directory="~/sample-project")
        val ssh = SshConnection(profile) { config }
        val graph = AppGraph(ApplicationProvider.getApplicationContext<Application>(), ssh)
        graph.ready.value = true
        lateinit var screen: android.view.View
        ui.setContent { screen=androidx.compose.ui.platform.LocalView.current; TfmApp(graph, null) }
        ui.waitUntil(20000) { ui.onAllNodesWithText("settings.gradle").fetchSemanticsNodes().isNotEmpty() }
        ui.onNodeWithTag("folder-bar").assertHeightIsEqualTo(48.dp)
        ui.onNodeWithText("README.md").assertIsDisplayed()
        ui.waitForIdle()
        val capture = ui.runOnIdle { screen.drawToBitmap() }
        System.getProperty("tfm.screenshots")?.let { dir ->
            java.io.File(dir,"chat-files.png").outputStream().use { capture.compress(Bitmap.CompressFormat.PNG,100,it) }
        }
        ui.onNodeWithContentDescription("Folder tabs").performClick()
        ui.onNodeWithText("New folder tab").performClick()
        ui.waitUntil(15000) { ui.onAllNodesWithText("settings.gradle").fetchSemanticsNodes().isNotEmpty() }
        val restored = dev.itszain.termuxfilemanager.features.FilesModel(graph)
        Assert.assertEquals(2, restored.tabs.value.size)
        Assert.assertEquals(1, restored.activeTabIndex.value)
        val id = restored.tabs.value[1].id
        restored.closeTab(0)
        Assert.assertEquals(0, restored.activeTabIndex.value)
        Assert.assertEquals(id, restored.tabs.value[0].id)
        ui.onNodeWithContentDescription("Search this folder and its children").performClick()
        val query = ui.onNode(hasSetTextAction())
        query.performTextInput("README")
        query.performImeAction()
        ui.waitUntil(15000) {
            ui.onAllNodesWithText("settings.gradle").fetchSemanticsNodes().isEmpty() &&
                ui.onAllNodesWithText("README.md").fetchSemanticsNodes().isNotEmpty()
        }
        ui.onAllNodesWithContentDescription("Close").onFirst().performClick()
        ui.waitUntil(15000) { ui.onAllNodesWithText("settings.gradle").fetchSemanticsNodes().isNotEmpty() }
        ui.onNodeWithContentDescription("Folder options").performClick()
        ui.onNodeWithText("Code").assertIsDisplayed()
        runBlocking { ssh.close() }
        graph.scope.cancel()
    }

    private fun render(width: Int) {
        val app=ApplicationProvider.getApplicationContext<Application>()
        val graph=AppGraph(app)
        val id="ui"
        graph.prefs.edit().putString("active_ai_chat",id).commit()
        runBlocking(Dispatchers.IO) {
            graph.settings.set("theme",if (width==412) "light" else "dark")
            graph.dao.saveChat(ChatRecord(id,"Workspace","openai"))
            graph.dao.saveSession(SessionRecord("default","Termux"))
            val now=System.currentTimeMillis()
            suspend fun row(n: Int, role: String, text: String, meta: String="{}") {
                graph.dao.saveMessage(MessageRecord("ui$n",id,role,text,now+n,metadata=meta))
            }
            row(1,"user","كيف أختبر تطبيق Android؟")
            row(2,"progress","سأراجع إعدادات المشروع لأحدد أمر الاختبار المناسب.")
            row(3,"tool_call","""{"path":"app/build.gradle","reason":"تحديد مهام الاختبار المتاحة"}""",
                """{"tool_name":"read_file","call_id":"file","elapsed_ms":364}""")
            row(4,"tool_output","""{"text":"testImplementation 'junit:junit:4.13.2'"}""","""{"call_id":"file"}""")
            row(5,"assistant","## اختبار التطبيق\n\nشغّل الأمر التالي من مجلد المشروع لتشغيل اختبارات **JUnit**.\n\n\u0060\u0060\u0060bash\n./gradlew testDebugUnitTest\n\u0060\u0060\u0060")
        }
        graph.ready.value=true
        val intent=if (width==412) {
            graph.prefs.edit().putString("desk_layouts",org.json.JSONObject().put("default",
                dev.itszain.termuxfilemanager.ui.DeskLayout().open("assistant").json()).toString())
                .putString("active_tab","assistant").commit()
            null
        } else Intent().putExtra("route","assistant")
        lateinit var screen: android.view.View
        ui.setContent { screen=androidx.compose.ui.platform.LocalView.current; TfmApp(graph,intent) }
        ui.waitUntil(15000) { ui.onAllNodesWithText("اختبار التطبيق",substring=true).fetchSemanticsNodes().isNotEmpty() }
        ui.waitForIdle()
        val capture=ui.runOnIdle { screen.drawToBitmap() }
        Assert.assertEquals(width,capture.width)
        val code = ui.onNodeWithText("./gradlew testDebugUnitTest", substring = true)
        code.assertIsDisplayed().assertWidthIsAtLeast(140.dp)
        Assert.assertTrue("Short code must wrap on both phones and tablets",
            code.getUnclippedBoundsInRoot().let { it.right - it.left } < 320.dp)
        System.getProperty("tfm.screenshots")?.let { dir ->
            java.io.File(dir,"chat-$width.png").outputStream().use { capture.compress(Bitmap.CompressFormat.PNG,100,it) }
        }
        val header = ui.onNodeWithTag("desk-header")
        header.assertHeightIsEqualTo(48.dp)
        val top = header.getUnclippedBoundsInRoot().bottom
        val first = ui.onNodeWithText("كيف أختبر تطبيق Android؟").getUnclippedBoundsInRoot()
        Assert.assertTrue("No secondary row between tabs and chat", first.top - top < 36.dp)
        val menu = if (width == 840) "Chat menu" else "قائمة المحادثة"
        val history = if (width == 840) "Conversations" else "المحادثات"
        ui.onNodeWithContentDescription(history).assertIsDisplayed()
        ui.onNodeWithContentDescription(menu).performClick()
        ui.onNodeWithText("Workspace").assertIsDisplayed()
        ui.onNodeWithText(if (width == 840) "Agents" else "الوكلاء").performClick()
        ui.onNodeWithContentDescription(if (width == 840) "Back to chat" else "العودة للمحادثة")
            .assertIsDisplayed().performClick()
        ui.onNodeWithContentDescription(history).performClick()
        ui.onNodeWithText("Workspace").assertIsDisplayed().performClick()
        val field=ui.onAllNodes(hasSetTextAction()).onFirst()
        field.performClick()
        field.performTextInput("توجيه Kotlin")
        field.assertTextContains("توجيه Kotlin")
        val focus=if (width==840) "Focus" else "تركيز"
        val exit=if (width==840) "Exit focus" else "الخروج من التركيز"
        ui.onNodeWithContentDescription(focus).performClick()
        ui.onNodeWithContentDescription(exit).assertIsDisplayed().performClick()
        field.assertTextContains("توجيه Kotlin")
        val tabs=if (width==840) "Open tabs" else "التبويبات المفتوحة"
        ui.onNodeWithContentDescription(tabs).assertIsDisplayed()
        if (width==840 || width==600) {
            val files=if (width==840) "Files" else "الملفات"
            val assistant=if (width==840) "Assistant" else "المساعد"
            ui.onNodeWithContentDescription(tabs).performClick()
            ui.onAllNodesWithText(files).onLast().performClick()
            ui.waitForIdle()
            ui.onNodeWithContentDescription(tabs).performClick()
            ui.onAllNodesWithText(assistant).onLast().performClick()
            ui.waitUntil(10000) { ui.onAllNodesWithText("توجيه Kotlin").fetchSemanticsNodes().isNotEmpty() }
        }
        graph.scope.cancel()
    }
}
