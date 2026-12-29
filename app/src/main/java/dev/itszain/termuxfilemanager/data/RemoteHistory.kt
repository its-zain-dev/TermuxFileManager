package dev.itszain.termuxfilemanager.data

import androidx.room.withTransaction
import dev.itszain.termuxfilemanager.features.Secrets
import org.json.JSONObject

/** Cursor and rows commit together. Stream updates replace the same primary key. */
class RemoteHistory(private val database: AppDatabase) {
    private val dao = database.dao()

    suspend fun cursor(agent: String): Long = dao.chat(agent)?.legacy?.toLongOrNull() ?: 0L

    suspend fun merge(agent: String, page: JSONObject) = database.withTransaction {
        val next = page.getLong("cursor")
        if (cursor(agent) > next) return@withTransaction
        val events = page.getJSONArray("events")
        val members = page.getJSONArray("members")
        val title = (0 until members.length()).map { members.getJSONObject(it) }.find { it.optString("id") == agent }
        dao.saveChat(ChatRecord(agent,title?.optString("name") ?: agent,"ssh",legacy=next.toString()))
        for (i in 0 until events.length()) {
            val e = events.getJSONObject(i)
            val id = e.getLong("id")
            val meta = JSONObject()
            var body = e.optString("body")
            var state = "complete"
            val role = when (val type = e.getString("role")) {
                "control" -> continue
                "interrupted" -> { state = "interrupted"; "assistant" }
                "stream" -> { state = "streaming"; "assistant" }
                "activity" -> {
                    if (!e.has("call_id")) continue
                    body = e.optString("args")
                    state = e.optString("state")
                    meta.put("tool_name",e.getString("name")).put("call_id",e.getString("call_id"))
                        .put("started_at",(e.optDouble("started") * 1000).toLong())
                        .put("elapsed_ms",e.optLong("elapsed",-1))
                    "tool_call"
                }
                "tool" -> {
                    if (!e.has("name")) continue
                    meta.put("call_id",e.optString("call_id")).put("tool_name",e.optString("name"))
                    body = Secrets.redactJson(e.optString("output"))
                    "tool_output"
                }
                "plan" -> {
                    val plan = JSONObject(body)
                    meta.put("title",plan.optString("title")).put("steps",plan.optJSONArray("steps"))
                    body = ""
                    "plan"
                }
                "peer" -> "team_message"
                "progress" -> { body = dev.itszain.termuxfilemanager.features.AssistantStream.historical(body); "progress" }
                else -> type
            }
            // Server ids are monotonic even for concurrent workers and same-second events.
            dao.saveMessage(MessageRecord("ssh:$agent:$id",agent,role,body,id,status=state,
                metadata=meta.put("timestamp", (e.optDouble("stamp",0.0)*1000).toLong()).toString()))
        }
    }
}
