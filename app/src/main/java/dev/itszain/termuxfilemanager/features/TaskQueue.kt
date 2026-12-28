package dev.itszain.termuxfilemanager.features

import dev.itszain.termuxfilemanager.AppGraph
import dev.itszain.termuxfilemanager.data.MessageRecord
import kotlinx.coroutines.*
import kotlinx.coroutines.flow.*
import org.json.JSONObject
import java.util.UUID

/** A queued row is consumed in the same transaction that checkpoints its turn. */
class TaskQueue(private val graph: AppGraph) {
    private val changes = MutableStateFlow(0)
    fun wake() { changes.update { it + 1 } }

    fun schedule(chat: String, text: String, minutes: Int, urgent: Boolean, after: String = "") {
        require(text.isNotBlank() && !text.startsWith("/") && minutes >= 0)
        graph.scope.launch {
            graph.dao.saveMessage(MessageRecord(UUID.randomUUID().toString(), chat, "queued", text,
                status = "pending", metadata = JSONObject().put("urgent", urgent).put("after", after)
                    .put("due", System.currentTimeMillis() + minutes * 60000L).toString()))
        }
    }

    fun start() = graph.scope.launch {
        combine(graph.dao.queued().distinctUntilChanged(), graph.agent.active, changes) { rows, _, _ -> rows }.collectLatest { rows ->
            if (rows.isEmpty()) return@collectLatest
            val ordered = rows.filter { it.status == "pending" }
                .sortedByDescending { JSONObject(it.metadata).optBoolean("urgent") }
            val waitingIds = rows.mapTo(hashSetOf()) { it.id }
            val ready = ordered.filter { JSONObject(it.metadata).optString("after") !in waitingIds }
            while (isActive) {
                val now = System.currentTimeMillis()
                ready.filter { JSONObject(it.metadata).getLong("due") <= now }.distinctBy { it.chatId }
                    .forEach { if (!graph.agent.isRunning(it.chatId)) graph.agent.dequeue(it) }
                val wait = ready.map { JSONObject(it.metadata).getLong("due") - now }.filter { it > 0 }.minOrNull() ?: break
                delay(wait)
            }
        }
    }
}
