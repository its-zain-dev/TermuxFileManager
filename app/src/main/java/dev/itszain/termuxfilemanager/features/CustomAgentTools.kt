package dev.itszain.termuxfilemanager.features

import android.content.Context
import dev.itszain.termuxfilemanager.AgentWorkspace
import dev.itszain.termuxfilemanager.AiSecureStore
import dev.itszain.termuxfilemanager.R
import dev.itszain.termuxfilemanager.core.shellQuote
import org.json.JSONArray
import org.json.JSONObject

data class CustomAgentTool(
    val name: String,
    val description: String,
    val script: String,
    val parameters: List<String>,
    val enabled: Boolean
) {
    fun spec() = AgentTool(name, R.string.agent_custom_tools, R.string.agent_custom_desc, true, parameters, description)

    fun json() = JSONObject().put("name", name).put("description", description).put("script", script)
        .put("parameters", JSONArray(parameters)).put("enabled", enabled)

    fun command(action: AgentAction): String {
        val args = JSONObject(action.json)
        val nested = args.optJSONObject("arguments")
        require(parameters.all { args.opt(it) is String || nested?.opt(it) is String }) { "Missing custom tool argument." }
        return (listOf("sh", "-c", script, name) + parameters.map(action::value)).joinToString(" ", transform = ::shellQuote)
    }
}

object CustomAgentTools {
    const val KEY = "agent_custom_tools"
    private val identifier = Regex("[a-z][a-z0-9_]{0,63}")
    @Volatile private var cached = "" to emptyList<CustomAgentTool>()

    fun parse(obj: JSONObject): CustomAgentTool {
        val name = obj.getString("name").trim()
        require(identifier.matches(name) && AgentTools.canonical(name) == name &&
            AgentTools.find(name) == null && name !in setOf("continue", "finish")) {
            "Use a unique lowercase tool name containing letters, digits or underscores."
        }
        val description = obj.getString("description").trim()
        val script = obj.getString("script")
        val fields = obj.optJSONArray("parameters") ?: JSONArray()
        val parameters = List(fields.length()) { fields.getString(it) }
        require(parameters.distinct() == parameters && parameters.all { identifier.matches(it) &&
            it !in setOf("tool", "arguments", "name") }) { "Parameters must be unique identifiers. tool, arguments and name are reserved." }
        require(description.isNotBlank() && description.length <= 1024) { "Enter a description of 1 to 1,024 characters." }
        require(script.isNotBlank() && script.length <= 32_000 && '\u0000' !in script) { "Enter a shell script of 1 to 32,000 characters." }
        return CustomAgentTool(name, description, script, parameters, obj.optBoolean("enabled", true))
    }

    fun list(context: Context): List<CustomAgentTool> {
        val raw = AiSecureStore.settings(context).getString(KEY, "[]").orEmpty()
        val snapshot = cached
        if (snapshot.first == raw) return snapshot.second
        val array = runCatching { JSONArray(raw) }.getOrElse { JSONArray() }
        val tools = List(array.length()) { array.optJSONObject(it) }.mapNotNull { obj ->
            obj?.let { runCatching { parse(it) }.getOrNull() }
        }.distinctBy { it.name }
        cached = raw to tools
        return tools
    }

    @Synchronized
    fun save(context: Context, tools: List<CustomAgentTool>, replace: String? = null, createOnly: Boolean = false) {
        require(tools.map { it.name }.distinct().size == tools.size) { "The import contains duplicate tool names." }
        val existing = list(context).filterNot { it.name == replace }
        require(!createOnly || tools.none { new -> existing.any { it.name == new.name } }) {
            "A tool with this name exists. Edit it from the Tools page."
        }
        val names = tools.map { it.name }.toSet()
        store(context, existing.filterNot { it.name in names } + tools)
    }

    @Synchronized
    fun delete(context: Context, name: String) = store(context, list(context).filterNot { it.name == name })

    private fun store(context: Context, tools: List<CustomAgentTool>) {
        AiSecureStore.settings(context).edit().putString(KEY, JSONArray(tools.map { it.json() }).toString()).apply()
        AgentWorkspace.persistSettings(context)
    }
}
