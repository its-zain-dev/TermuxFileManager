package dev.itszain.termuxfilemanager.features

import org.json.JSONArray
import org.json.JSONObject
import org.json.JSONTokener

/** Per-attempt decoder. Only committed text can reach Room, notifications or Compose.
 * Hold ambiguous frames across deltas, including escaped strings and nested arrays.
 * Fenced examples are presentation-only and never eligible for execution.
 */
class AssistantStream(private val example: Boolean = false) {
    private val visible = StringBuilder()
    private val frame = StringBuilder()
    private var depth = 0
    private var quoted = false
    private var escaped = false
    private var ticks = 0
    private var fenced = false
    private var frameInCode = false
    private var hidden = false
    private var tag = ""
    private var count = 0
    var protocol = false
        private set
    var legacy: String? = null
        private set

    fun append(fragment: String) {
        for (ch in fragment) {
            if (depth > 0) {
                frame.append(ch)
                if (quoted) {
                    if (escaped) escaped = false
                    else if (ch == '\\') escaped = true
                    else if (ch == '"') quoted = false
                } else when (ch) {
                    '"' -> quoted = true
                    '[', '{' -> depth++
                    ']', '}' -> if (--depth == 0) commitFrame()
                }
                continue
            }
            if (!fenced && (ch == '<' || tag.isNotEmpty())) {
                tag += ch
                if (tag == "<think>" || tag == "</think>") {
                    hidden = tag == "<think>"
                    tag = ""
                    continue
                }
                if ("<think>".startsWith(tag) || "</think>".startsWith(tag)) continue
                if (!hidden) visible.append(tag.dropLast(1))
                tag = ""
            }
            if (hidden) continue
            ticks = if (ch == backtick) ticks + 1 else 0
            if (ticks == 3) fenced = !fenced
            if (ch == '{' || ch == '[') {
                frameInCode = fenced
                depth = 1
                frame.append(ch)
            } else visible.append(ch)
        }
    }

    private fun commitFrame() {
        val raw = frame.toString()
        frame.clear()
        val value = runCatching { JSONTokener(raw).nextValue() }.getOrNull()
        if (example && value != null || !control(value) && (value != null || !suspect(raw))) {
            visible.append(raw)
            return
        }
        protocol = true
        count++
        legacy = if (count == 1 && !frameInCode && value is JSONObject && value.length() == 1 &&
            value.optJSONObject("tfm_action") != null) raw else null
        if (value is JSONObject && !value.has("tfm_action") &&
            value.optString("role") !in setOf("tool","function") &&
            value.optString("type") !in setOf("reasoning","tool_use","tool_result") && value.optString("status") in
            setOf("final", "done", "completed", "continue") && value.opt("content") is String) {
            visible.append(AssistantStream().apply { append(value.getString("content")) }.text())
        }
    }

    private fun control(value: Any?, level: Int = 0): Boolean {
        if (level > 32) return true
        return when (value) {
            is JSONArray -> (0 until value.length()).any { control(value.opt(it), level + 1) }
            is JSONObject -> value.has("tfm_action") || value.has("tool_calls") || value.has("call_id") ||
                value.has("tool_call_id") || value.has("function_call") ||
                value.has("reasoning_content") || value.has("tool_use_id") ||
                value.optString("role") in setOf("tool","function") ||
                value.has("choices") && value.optJSONArray("choices")?.optJSONObject(0)?.has("delta") == true ||
                value.optString("type").startsWith("response.") ||
                value.optString("type") in setOf("function_call","reasoning","tool_use","tool_result") ||
                value.has("arguments") && (value.has("name") || value.has("tool") || value.has("command")) ||
                value.has("workdir") && value.has("command") ||
                value.has("tool") && AgentTools.find(value.optString("tool")) != null ||
                value.optString("status") in setOf("continue","final","done","completed") && value.has("content") ||
                value.keys().asSequence().any { control(value.opt(it), level + 1) }
            else -> false
        }
    }

    private fun suspect(raw: String): Boolean {
        val first = raw.drop(1).trimStart()
        return first.startsWith('"') || first.startsWith('{') || first.startsWith('[') ||
            first.startsWith("tool") || first.startsWith("tfm_action")
    }

    fun text(final: Boolean = false): String = buildString {
        append(visible)
        if (final && frame.isNotEmpty() && !suspect(frame.toString())) append(frame)
    }

    fun incomplete() = frame.isNotEmpty() && suspect(frame.toString())

    companion object {
        private const val backtick = '\u0060'
        fun wantsJson(prompt: String) = prompt.contains("json", ignoreCase = true) &&
            listOf("example","sample","show","schema","return","output","give","مثال","اعرض","أعطني","أرسل","بصيغة","اكتب").any {
                prompt.contains(it, ignoreCase = true)
            }

        fun historical(text: String, example: Boolean = false): String =
            AssistantStream(example).apply { append(text) }.text(true)
    }
}
