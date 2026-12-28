package dev.itszain.termuxfilemanager

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.requiredSize
import androidx.compose.material3.TextField
import androidx.compose.runtime.mutableStateOf
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.test.*
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.unit.dp
import androidx.test.ext.junit.runners.AndroidJUnit4
import dev.itszain.termuxfilemanager.ui.DeskLayout
import dev.itszain.termuxfilemanager.ui.DeskPanes
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith

@RunWith(AndroidJUnit4::class)
class TabletInputTest {
    @get:Rule val compose = createComposeRule()

    @Test fun resizingForKeyboardKeepsFieldAndSelection() {
        val height = mutableStateOf(800.dp)
        val input = mutableStateOf("")
        compose.setContent {
            // Approximate a portrait tablet with a navigation rail. Only IME height changes.
            Box(Modifier.requiredSize(570.dp, height.value)) {
                DeskPanes(DeskLayout(), {}, primary = {
                    TextField(input.value, { input.value = it }, Modifier.testTag("input"))
                }, secondary = {})
            }
        }
        val field = compose.onNodeWithTag("input")
        field.performSemanticsAction(SemanticsActions.RequestFocus)
        field.assertIsFocused().performTextInput("val ")
        compose.runOnIdle { height.value = 420.dp }
        field.assertIsFocused().performTextInput("n")
        compose.runOnIdle { height.value = 800.dp }
        field.assertIsFocused().assertTextEquals("val n")
    }
}
