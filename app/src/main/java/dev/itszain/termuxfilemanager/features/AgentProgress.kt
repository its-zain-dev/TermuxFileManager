package dev.itszain.termuxfilemanager.features

import dev.itszain.termuxfilemanager.data.AgentEmbeddings
import org.json.JSONArray
import org.json.JSONObject
import java.util.concurrent.TimeUnit

internal data class ToolObservation(val action: AgentAction, val output: String, val failed: Boolean)

internal class AgentProgress(private val embeddings: AgentEmbeddings) {
    private data class Entry(
        val key: String, val output: Int, val failed: Boolean, val description: String, val vector: DoubleArray?
    )

    private val recent = ArrayDeque<Entry>()
    private val denied = mutableSetOf<String>()
    private var emptyRounds = 0

    fun refused(action: AgentAction) { denied += signature(action) }

    fun blocked(action: AgentAction): Boolean = signature(action) in denied

    fun idle(): String? {
        emptyRounds++
        if (emptyRounds < 2) return null
        return "You have made no observable progress across $emptyRounds responses. " +
            "Take a concrete step that produces a new result, complete the user-facing response if ready, " +
            "or explain the specific information you need from the user."
    }

    suspend fun evaluate(observations: List<ToolObservation>): String? {
        if (observations.isEmpty()) return idle()
        emptyRounds = 0
        val descriptions = observations.map { description(it.action) }
        val vectors = if (observations.any { it.failed }) embeddings.vectors(descriptions) else descriptions.map { null }
        val warnings = linkedSetOf<String>()
        observations.forEachIndexed { index, item ->
            if (item.action.tool in setOf("team_wait", "team_message")) return@forEachIndexed
            val output = canonical(runCatching { JSONObject(item.output) }.getOrNull() ?: item.output).hashCode()
            val entry = Entry(signature(item.action), output, item.failed, descriptions[index], vectors[index])
            val previous = recent.filter { it.key == entry.key }
            val identical = previous.takeLastWhile { it.output == entry.output && it.failed == entry.failed }.size
            val similarFailures = if (entry.failed) recent.takeLast(6).count {
                it.failed && it.key != entry.key && AgentEmbeddings.similarity(entry.vector, it.vector) >= 0.92
            } else 0
            if (identical >= if (item.failed) 1 else 2) {
                warnings += "${entry.description} returned the same ${if (entry.failed) "error" else "result"} repeatedly."
            } else if (similarFailures >= 2) {
                warnings += "Several similar attempts around ${entry.description} failed."
            }
            recent.addLast(entry)
            if (recent.size > 16) recent.removeFirst()
        }
        if (warnings.isEmpty()) return null
        return warnings.joinToString(" ") + " Use the results you already have. Change your approach or arguments, " +
            "inspect the underlying cause, or delegate a distinct task. If blocked, explain what is needed."
    }

    companion object {
        fun description(action: AgentAction): String {
            val target = listOf("path", "workdir", "repository", "server", "name").firstNotNullOfOrNull {
                action.value(it).takeIf(String::isNotBlank)
            }
            val command = if (action.tool == "run_shell") action.value("command").trim().takeWhile { it.isLetterOrDigit() || it in "_-" }
                .take(40).let { if (it.isBlank()) action.tool else "${action.tool} ($it)" }
            else action.tool
            return if (target == null) command else "$command on ${target.take(250)}"
        }

        private fun signature(action: AgentAction) = action.tool + canonical(JSONObject(action.json).apply {
            remove("reason")
            optJSONObject("arguments")?.remove("reason")
        })

        private fun canonical(value: Any?): String = when (value) {
            is JSONObject -> value.keys().asSequence().sorted().joinToString(",", "{", "}") { key ->
                JSONObject.quote(key) + ":" + canonical(value.opt(key))
            }
            is JSONArray -> (0 until value.length()).joinToString(",", "[", "]") { canonical(value.opt(it)) }
            is String -> JSONObject.quote(value)
            else -> value.toString()
        }
    }
}

internal class TeamProgress {
    private data class Recent(val chatId: String, val path: String, val at: Long)
    private val teams = linkedMapOf<String, ArrayDeque<Recent>>()

    @Synchronized
    fun note(teamId: String, chatId: String, action: AgentAction, directory: String): Boolean {
        if (action.tool !in setOf("write_file", "edit_file", "create_file")) return false
        val path = AgentPaths.resolve(action.value("path").ifBlank { directory }, directory)
        val now = android.os.SystemClock.elapsedRealtime()
        val entries = teams.getOrPut(teamId) { ArrayDeque() }
        while (entries.firstOrNull()?.at?.let { now - it > TimeUnit.MINUTES.toMillis(5) } == true) {
            entries.removeFirst()
        }
        val overlap = entries.any { it.chatId != chatId && it.path == path }
        entries.addLast(Recent(chatId, path, now))
        if (entries.size > 100) entries.removeFirst()
        if (teams.size > 100) teams.remove(teams.keys.first())
        return overlap
    }
}
