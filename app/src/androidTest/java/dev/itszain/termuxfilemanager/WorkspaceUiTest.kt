package dev.itszain.termuxfilemanager

import androidx.compose.ui.test.*
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.test.ext.junit.runners.AndroidJUnit4
import kotlinx.coroutines.runBlocking
import org.junit.*
import org.junit.runner.RunWith

@RunWith(AndroidJUnit4::class)
class WorkspaceUiTest {
    @get:Rule val compose = createAndroidComposeRule<MainActivity>()
    @Before fun ready() {
        compose.waitUntil(60000) { compose.activity.graph().ready.value }
        runBlocking { compose.activity.graph().settings.set("language", "en") }
        compose.waitForIdle()
    }
    private fun navigate(label:String, menu:String="Navigation") {
        compose.onNodeWithContentDescription(menu).performClick()
        compose.waitForIdle()
        compose.onAllNodesWithText(label)[0].performScrollTo().performClick()
        compose.waitForIdle()
    }
    @Test fun allMainDestinationsAndSettingsAreReachable() {
        navigate("Terminal")
        compose.onNodeWithText("Shell command").assertExists()
        navigate("Assistant")
        compose.onNodeWithText("What are you working on?").assertExists()
        navigate("Tools")
        compose.onNodeWithText("Working directory").assertExists()
        navigate("Settings")
        compose.onNodeWithText("Appearance").assertExists()
    }
    @Test fun languageAndThemeSurviveActivityRecreation() {
        runBlocking { compose.activity.graph().settings.set("language", "ar"); compose.activity.graph().settings.set("theme", "amoled") }
        compose.waitForIdle()
        compose.activityRule.scenario.recreate()
        compose.waitUntil(60000) { compose.onAllNodesWithText("الملفات").fetchSemanticsNodes().isNotEmpty() }
        navigate("الطرفية","التنقل")
        compose.onNodeWithText("أمر Shell").assertExists()
        runBlocking { compose.activity.graph().settings.set("language", "en"); compose.activity.graph().settings.set("theme", "system") }
    }
    @Test fun toolHubPreparesAnEditableRequestWithoutSendingIt() {
        navigate("Tools")
        compose.onNodeWithTag("tools-list").performScrollToNode(hasText("Active model and session"))
        compose.onNodeWithText("Active model and session").performClick()
        compose.onNodeWithText("Prepare assistant request").performClick()
        compose.onNode(hasSetTextAction()).assertTextContains("Active model and session", substring = true)
        compose.onNodeWithContentDescription("Send").assertIsEnabled()
    }

}
