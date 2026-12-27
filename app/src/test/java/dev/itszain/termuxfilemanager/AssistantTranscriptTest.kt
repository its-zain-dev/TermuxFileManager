package dev.itszain.termuxfilemanager

import android.app.Application
import dev.itszain.termuxfilemanager.data.MessageRecord
import dev.itszain.termuxfilemanager.ui.collapseAgentActivity
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [28], application = Application::class)
class AssistantTranscriptTest {
    private val waiting = MessageRecord("reply", "chat", "assistant", "", status = "streaming")

    @Test fun waitingAndRetryRowsStayVisibleUntilTheReplyArrives() {
        val retry = waiting.copy(metadata = """{"retry_attempt":1,"retry_delay_seconds":3,"retry_max":2}""")
        for (message in listOf(waiting, retry, waiting.copy(text = "Hello"))) {
            assertEquals(message, collapseAgentActivity(listOf(message)).single())
        }
        assertTrue(collapseAgentActivity(listOf(waiting.copy(status = "interrupted"))).isEmpty())
    }

    @Test fun thinkingReplacesThePlaceholderAndKeepsPartialTextAfterStop() {
        val thinking = waiting.copy(thinking = "Checking")
        assertEquals("activity", collapseAgentActivity(listOf(thinking)).single().role)
        val stopped = thinking.copy(text = "Partial", status = "interrupted")
        val rows = collapseAgentActivity(listOf(stopped))
        assertEquals(listOf("activity", "assistant"), rows.map { it.role })
        assertEquals("Partial", rows.last().text)
        assertEquals("interrupted", rows.last().status)
    }
}
