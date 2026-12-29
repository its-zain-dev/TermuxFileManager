package dev.itszain.termuxfilemanager.features

import android.content.Context
import dev.itszain.termuxfilemanager.AiSecureStore
import org.json.JSONObject

/** A grant only applies to a named project. A shell is not a path sandbox, so
 * additional unattended commands must match the user's complete command lines. */
data class ApprovalPolicy(
    val mode: String = "ask",
    val tools: Set<String> = defaults,
    val roots: Set<String> = emptySet(),
    val review: Set<String> = emptySet(),
    val commands: Set<String> = emptySet(),
    val workers: Boolean = false,
    val expires: Long = 0L
) {
    fun needsReview(action: AgentAction, directory: String, worker: Boolean, now: Long = System.currentTimeMillis()): Boolean {
        val tool = action.tool
        if (tool == "update_plan") return false
        if (AgentTools.needsReview(action, true) || tool in review || tool == "install_skill") return true
        if (worker && !workers) return AgentTools.needsReview(action, false)
        val raw = if (tool == "run_shell") action.value("workdir") else action.value("path")
        val path = AgentPaths.resolve(raw, directory)
        if (!worker && (raw.isNotBlank() || tool == "run_shell")) {
            if (".." in raw.split('/') || !roots.ifEmpty { setOf(directory) }.any {
                    it.startsWith('/') && (path == it || path.startsWith(it.trimEnd('/') + "/"))
                }) return true
            if (path.split('/').any { it in privatePaths || it.startsWith(".env.") }) return true
        }
        if (!AgentTools.needsReview(action, false)) return false
        if (mode !in setOf("smart","auto") || (expires != 0L && expires <= now) || tool !in tools) return true
        if (tool == "run_shell") {
            val command = action.value("command")
            return command !in checks && (mode != "auto" || command !in commands)
        }
        return mode == "smart" && tool !in defaults
    }

    fun json() = JSONObject().put("mode", mode).put("tools", tools.joinToString("\n"))
        .put("roots", roots.joinToString("\n")).put("review", review.joinToString("\n"))
        .put("commands", commands.joinToString("\n")).put("workers", workers).put("expires", expires)

    companion object {
        val defaults = setOf("write_file", "edit_file", "create_file", "run_shell")
        val checks = setOf("./gradlew test", "./gradlew assembleDebug", "./gradlew build", "npm test",
            "npm run build", "pytest", "python3 -m pytest", "cargo test", "cargo build", "go test ./...")
        val privatePaths = setOf(".env", ".ssh", ".aws", ".gnupg", ".tfm-agent", ".netrc", "credentials.json")
        fun parse(raw: String): ApprovalPolicy {
            val data = JSONObject(raw)
            fun values(key: String) = data.optString(key).lines().map(String::trim).filter { it.isNotBlank() }.toSet()
            return ApprovalPolicy(data.optString("mode", "ask"), values("tools"), values("roots"), values("review"),
                values("commands"), data.optBoolean("workers"), data.optLong("expires"))
        }
        fun load(context: Context, project: String, legacy: Boolean? = null): ApprovalPolicy {
            val prefs = AiSecureStore.settings(context)
            val saved = prefs.getString("approval:$project", null) ?: prefs.getString("approval:*", null)
            if (saved != null) return runCatching { parse(saved) }.getOrDefault(ApprovalPolicy())
            return ApprovalPolicy(if (legacy ?: prefs.getBoolean("agent_auto_execute", false)) "auto" else "ask")
        }
    }
}

object Secrets {
    private val pem = Regex("-----BEGIN [^\\n]*PRIVATE KEY-----[\\s\\S]*?(?:-----END [^\\n]*PRIVATE KEY-----|$)")
    private val credentials = Regex("""(?i)(["']?(?:api[_-]?key|access[_-]?token|token|authorization|password|passwd|passphrase|secret|cookie|private[_-]?key)["']?\s*[:=]\s*)(?:"(?:\\.|[^"])*"|'[^']*'|(?:bearer\s+)?[^\s,}]+)""")
    private val token = Regex("""(?i)(?:bearer\s+|sk-|gh[pousr]_|github_pat_|AIza)[a-z0-9._~+/-]{8,}""")
    fun redactJson(value: String): String {
        fun clean(node: Any?): Any? = when (node) {
            is JSONObject -> node.apply {
                keys().asSequence().toList().forEach { k ->
                    put(k, if (k.lowercase() in setOf("password", "passphrase", "secret", "api_key", "token", "authorization", "private_key"))
                        "••••" else clean(opt(k)))
                }
            }
            is org.json.JSONArray -> node.apply { for (i in 0 until length()) put(i, clean(opt(i))) }
            is String -> mask(node)
            else -> node
        }
        return runCatching { clean(JSONObject(value)).toString() }.getOrElse { mask(value) }
    }
    fun mask(value: String): String = credentials.replace(token.replace(pem.replace(value, "••••"), "••••")) {
        it.groupValues[1] + "\"••••\""
    }
}
