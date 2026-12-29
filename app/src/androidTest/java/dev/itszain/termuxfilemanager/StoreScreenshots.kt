package dev.itszain.termuxfilemanager

import android.graphics.Bitmap
import android.os.SystemClock
import androidx.compose.ui.test.*
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import dev.itszain.termuxfilemanager.data.ChatRecord
import dev.itszain.termuxfilemanager.data.MessageRecord
import java.io.File
import kotlinx.coroutines.runBlocking
import org.junit.Assume.assumeTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith

/** Run only in a fresh emulator with -e gallery yes, never on an existing profile. */
@RunWith(AndroidJUnit4::class)
class StoreScreenshots {
    @get:Rule val compose = createAndroidComposeRule<MainActivity>()

    private fun navigate(name: String) {
        compose.onNodeWithContentDescription("Navigation").performClick()
        compose.waitForIdle()
        choose(name)
    }

    private fun choose(name: String) {
        val targets = compose.onAllNodesWithText(name)
        try {
            compose.waitUntil(15000) { targets.fetchSemanticsNodes().isNotEmpty() }
        } catch (e: Throwable) {
            throw AssertionError("Cannot find $name\n" + compose.onAllNodes(isRoot()).onLast().printToString(), e)
        }
        targets[0].performScrollTo().performClick()
        compose.waitForIdle()
        SystemClock.sleep(500)
    }

    private fun snap(name: String) {
        compose.waitForIdle()
        SystemClock.sleep(1200)
        val instrumentation = InstrumentationRegistry.getInstrumentation()
        val file = File(instrumentation.targetContext.filesDir, "$name.jpg")
        val image = requireNotNull(instrumentation.uiAutomation.takeScreenshot())
        file.outputStream().use { check(image.compress(Bitmap.CompressFormat.JPEG, 94, it)) }
        image.recycle()
    }

    @Test fun gallery() {
        assumeTrue(InstrumentationRegistry.getArguments().getString("gallery") == "yes")
        val graph = compose.activity.graph()
        compose.waitUntil(60000) { graph.ready.value }
        runBlocking {
            graph.settings.set("language","en")
            graph.settings.set("theme","tokyo")
            graph.dao.saveChat(ChatRecord("gallery","Guest checkout","openai",sessionId="default"))
            graph.dao.saveMessage(MessageRecord("prompt","gallery","user","Why does the app crash when a guest signs in?"))
            graph.dao.saveMessage(MessageRecord("answer","gallery","assistant",
                "The guest profile has no display name. Use a fallback before showing the welcome message.\n\n" +
                    "```kotlin\nval user = name?.trim() ?: \"Guest\"\n```\n\n" +
                    "Check both paths\n\n- A guest sees **Welcome, Guest**\n- A member sees their own name"))
        }
        compose.waitForIdle()
        navigate("Assistant")
        snap("assistant")
        navigate("Terminal")
        snap("terminal")
        navigate("Tools")
        snap("tools")
        compose.onNodeWithContentDescription("Commands and files").performClick()
        snap("palette")
        InstrumentationRegistry.getInstrumentation().sendKeyDownUpSync(android.view.KeyEvent.KEYCODE_BACK)
        compose.waitForIdle()
        navigate("Project studio")
        snap("studio")
        navigate("Mission control")
        snap("mission")
        navigate("Settings")
        choose("Appearance & theme")
        snap("appearance")
    }
}
