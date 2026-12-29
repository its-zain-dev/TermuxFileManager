package dev.itszain.termuxfilemanager.features

import dev.itszain.termuxfilemanager.data.MessageRecord
import org.json.JSONObject

enum class MessageKind { UserMessage, AssistantMessage, ProgressUpdate, ToolCall, ToolResult, TaskPlan, TaskStatus, Error, FinalResponse }

data class TranscriptItem(val row: MessageRecord, val kind: MessageKind, val meta: JSONObject,
                          val tools: List<Activity> = emptyList()) {
    val id get() = row.id
}

data class Activity(val id: String, val call: String, val name: String, val args: JSONObject, val state: String,
                    val started: Long, val elapsed: Long, val output: String, val preview: String) {
    val target = listOf("path","query","workdir","repository","recipient","url","name").firstNotNullOfOrNull {
        args.optString(it).takeIf(String::isNotBlank)
    }.orEmpty()
    val running = state in setOf("pending","running","awaiting_approval","retrying")
    val failed = state in setOf("failed","declined")
}

/** Projection cache is scoped to one selected conversation. Old data is normalized on read. */
class Transcript {
    private val cache = mutableMapOf<String, Pair<MessageRecord, TranscriptItem?>>()

    private fun decode(row: MessageRecord, example: Boolean): TranscriptItem? {
        if (row.status == "invalid" || row.role in setOf("agent_run","agent_control","queued")) return null
        val meta = runCatching { JSONObject(row.metadata) }.getOrDefault(JSONObject())
        var visible = row.copy(thinking = "")
        val kind = when (row.role) {
            "user", "team_message" -> MessageKind.UserMessage
            "plan" -> MessageKind.TaskPlan
            "progress" -> {
                visible = visible.copy(text = AssistantStream.historical(row.text))
                if (visible.text.isBlank()) return null
                MessageKind.ProgressUpdate
            }
            "error" -> MessageKind.Error
            "status" -> if (row.text == "agent_progress_guidance") return null else MessageKind.TaskStatus
            "summary" -> MessageKind.AssistantMessage
            "assistant" -> {
                if (meta.optBoolean("tool_request")) return null
                if (!meta.optBoolean("decoded")) visible = visible.copy(text = AssistantStream.historical(row.text, example))
                if (visible.text.isBlank() && row.status != "streaming") return null
                if (meta.optBoolean("public_update") || meta.optJSONArray("response_output")?.let { a ->
                        (0 until a.length()).any { a.optJSONObject(it)?.optString("type") == "function_call" }
                    } == true || row.status == "partial") MessageKind.ProgressUpdate
                else if (row.status == "complete") MessageKind.FinalResponse else MessageKind.AssistantMessage
            }
            "tool_output" -> MessageKind.ToolResult
            "tool_call" -> {
                val args = runCatching { JSONObject(Secrets.redactJson(row.text)) }.getOrDefault(JSONObject())
                val name = meta.optString("tool_name", args.optString("tool"))
                if (name == "update_plan" && row.status == "complete") return null
                val tool = Activity(row.id, meta.optString("call_id"),name,args,meta.optString("tool_status",row.status),
                    meta.optLong("started_at",row.time),meta.optLong("elapsed_ms",-1),"",Secrets.mask(meta.optString("review_preview")))
                return TranscriptItem(visible,MessageKind.ToolCall,meta,listOf(tool))
            }
            else -> return null
        }
        return TranscriptItem(visible,kind,meta)
    }

    fun project(rows: List<MessageRecord>): List<TranscriptItem> {
        val result = mutableListOf<TranscriptItem>()
        val outputs = mutableMapOf<String, String>()
        val unpaired = mutableMapOf<String, ArrayDeque<String>>()
        val items = mutableListOf<TranscriptItem>()
        var example = false
        for (row in rows) {
            if (row.role == "user") example = AssistantStream.wantsJson(row.text)
            val prev = cache[row.id]
            val item = if (prev?.first == row) prev.second else decode(row, example).also { cache[row.id] = row to it }
            if (item == null) continue
            if (item.kind == MessageKind.ToolResult) {
                val key = item.meta.optString("call_id")
                if (key.isEmpty()) unpaired.getOrPut(item.meta.optString("tool_name")) { ArrayDeque() }.add(row.text)
                else outputs[key] = row.text
            } else items += item
        }
        if (cache.size > rows.size + 50) cache.keys.retainAll(rows.mapTo(hashSetOf()) { it.id })
        var plan = -1
        val group = mutableListOf<Activity>()
        var first: TranscriptItem? = null
        fun flush() {
            first?.let { result += it.copy(tools = group.toList()) }
            group.clear()
            first = null
        }
        for (item in items) {
            if (item.kind == MessageKind.ToolCall) {
                val tool = item.tools.single()
                if (group.lastOrNull()?.name != tool.name) flush()
                if (first == null) first = item
                group += tool.copy(output = outputs[tool.call] ?: unpaired[tool.name]?.removeFirstOrNull().orEmpty())
            } else {
                flush()
                if (item.kind == MessageKind.UserMessage && !item.meta.optBoolean("steering")) plan = -1
                if (item.kind == MessageKind.TaskPlan) {
                    if (plan >= 0) {
                        result[plan] = item.copy(row = item.row.copy(id=result[plan].id,time=result[plan].row.time))
                        continue
                    }
                    plan = result.size
                }
                result += item
            }
        }
        flush()
        return result
    }
}
