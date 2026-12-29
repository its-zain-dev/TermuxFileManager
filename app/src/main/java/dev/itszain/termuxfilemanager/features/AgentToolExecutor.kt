package dev.itszain.termuxfilemanager.features

import dev.itszain.termuxfilemanager.*
import dev.itszain.termuxfilemanager.core.*
import dev.itszain.termuxfilemanager.data.ChatRecord
import dev.itszain.termuxfilemanager.data.TerminalChoice
import kotlinx.coroutines.CancellationException
import org.json.JSONArray
import org.json.JSONObject

class AgentToolExecutor(private val graph: AppGraph, private val team: AgentTeam = graph.agent.team) {
    internal val browser = AgentBrowser()

    suspend fun execute(action: AgentAction, chat: ChatRecord, model: String): String {
        if (AgentTeamLink.from(chat) != null) {
            check(action.tool in WorkerSpace.allowed) { "Unavailable in a private workspace" }
            if (action.tool in WorkerSpace.files) return kotlinx.coroutines.withContext(kotlinx.coroutines.Dispatchers.IO) {
                WorkerSpace(graph.context.filesDir, chat.id).execute(action)
            }
        }
        if (action.tool == "update_plan") {
            val steps = JSONArray(action.value("steps"))
            require(steps.length() in 1..24)
            var active = 0
            for (i in 0 until steps.length()) {
                val step = steps.getJSONObject(i)
                require(step.getString("label").length in 1..160)
                val state = step.getString("status")
                require(state in setOf("running", "pending", "complete", "blocked", "failed"))
                if (state == "running") active++
            }
            require(active <= 1)
            val plan = JSONObject().put("steps", steps).put("title", action.value("title").take(120))
            graph.dao.saveMessage(dev.itszain.termuxfilemanager.data.MessageRecord(
                java.util.UUID.randomUUID().toString(), chat.id, "plan", "", metadata = Secrets.redactJson(plan.toString())
            ))
            return JSONObject().put("ok", true).put("plan", plan).toString()
        }
        val directory = AgentPaths.sessionWorkdir(graph.dao.session(chat.sessionId)?.workdir.orEmpty())
        val requested = action.value("path").ifBlank { directory }
        val path = AgentPaths.resolve(requested, directory)
        val terminalPrefs = AiSecureStore.settings(graph.context)
        val agentTerminal = TerminalChoice.normalizeAgent(terminalPrefs.getString(TerminalChoice.KEY_AGENT, TerminalChoice.PRIMARY))
        val requestedTerminal = when (agentTerminal) {
            TerminalChoice.TERMUX -> TerminalChoice.TERMUX
            TerminalChoice.BUILTIN -> TerminalChoice.BUILTIN
            else -> TerminalChoice.AUTO
        }
        return when (action.tool) {
            "app_info" -> JSONObject().put("ok", true).put("provider", chat.provider).put("model", model)
                .put("identity_source", "Configured model ID sent in this request; backend weights are not independently attested.")
                .put("session", graph.dao.session(chat.sessionId)?.let { JSONObject().put("name", it.name).put("workdir", AgentPaths.sessionWorkdir(it.workdir)) } ?: JSONObject.NULL)
                .put("termux_permission", TermuxCommandRunner.hasPermission(graph.context))
                .put("terminal_primary", TerminalChoice.normalizePrimary(terminalPrefs.getString(TerminalChoice.KEY_PRIMARY, TerminalChoice.BUILTIN)))
                .put("terminal_agent", agentTerminal)
                .put("tools", JSONArray(AgentTools.catalog(graph.context).filter { AgentTools.enabled(graph.context, it.name) }.map { it.name })).toString()
            "list_files", "search_files" -> {
                val page = graph.files.list(
                    path,
                    query = if (action.tool == "search_files") action.value("query") else "",
                    offset = action.value("offset").toIntOrNull()?.coerceAtLeast(0) ?: 0
                )
                JSONObject().put("ok", true).put("path", page.path).put("total", page.total).put("more", page.more || page.entries.size > 40)
                    .put("next_offset", (action.value("offset").toIntOrNull() ?: 0) + page.entries.take(40).size).put("truncated", page.truncated)
                    .put("git_branch", page.gitBranch)
                    .put("entries", JSONArray().apply {
                        page.entries.take(40).forEach {
                            put(JSONObject().put("name", it.name).put("path", it.path).put("directory", it.directory).put("size", it.size))
                        }
                    }).toString()
            }
            "grep_files" -> {
                val res = graph.files.grep(path, action.value("query"))
                JSONObject().put("ok", true).put("path", res.path).put("total", res.total)
                    .put("files_searched", res.filesSearched).put("truncated", res.truncated)
                    .put("matches", JSONArray().apply {
                        res.matches.take(40).forEach { m ->
                            put(JSONObject().put("path", m.path).put("line", m.line).put("preview", m.preview))
                        }
                    }).toString()
            }
            "read_file" -> {
                val file = graph.files.read(path)
                val json = JSONObject().put("ok", true).put("path", path).put("text", file.text).put("fingerprint", file.fingerprint)
                check(json.toString().length <= 15000) { "File exceeds assistant read limit; inspect a smaller range with a reviewed shell command." }
                json.toString()
            }
            "edit_file" -> {
                require(action.value("fingerprint").isNotBlank()) { "Read the file first and provide its fingerprint." }
                val patched = graph.files.patch(path, action.value("old_text"), action.value("new_text"), action.value("fingerprint"))
                JSONObject().put("ok", true).put("path", patched.path)
                    .put("fingerprint", patched.fingerprint)
                    .put("replacements", patched.replacements)
                    .put("diff", patched.diff.take(8000)).toString()
            }
            "write_file" -> {
                require(action.value("fingerprint").isNotBlank()) { "Read the file first and provide its fingerprint." }
                val result = graph.files.write(FileContent(path, action.value("text"), action.value("fingerprint")))
                JSONObject().put("ok", true).put("path", path).put("fingerprint", result.fingerprint).toString()
            }
            "create_file" -> {
                val parent = path.substringBeforeLast('/', "~").ifBlank { "/" }
                val created = graph.files.action("create", parent, mapOf("name" to path.substringAfterLast('/')))
                val current = graph.files.read(created)
                val written = try {
                    graph.files.write(current.copy(text = action.value("text")))
                } catch (cancelled: CancellationException) {
                    throw cancelled
                } catch (error: Exception) {
                    throw IllegalStateException("Created $created, but writing its contents failed: ${error.message}", error)
                }
                JSONObject().put("ok", true).put("path", created).put("fingerprint", written.fingerprint).toString()
            }
            "run_shell", "git_status", "git_log", "project_inspect" -> {
                val command = when (action.tool) {
                    "git_status" -> "git status --short --branch && git diff --stat"
                    "git_log" -> "git log --oneline --decorate -n 20"
                    "project_inspect" -> "pwd; ls -la; for c in git python node npm java javac clang make cargo go; do command -v \"\$c\" || true; done"
                    else -> action.value("command")
                }
                val dir = if (action.tool == "run_shell") AgentPaths.workdir(action.value("workdir"), directory) else path
                require(action.tool != "run_shell" || !AgentHistory.blocksForever(command)) {
                    "This server command never exits. Run it as: nohup CMD > ~/server.log 2>&1 < /dev/null & then check it with curl."
                }
                val result = graph.commands.execute(CommandSpec(command, dir, "AI · ${action.tool}", chat.sessionId.ifBlank { chat.id }, terminal = requestedTerminal))
                JSONObject().put("ok", result.exitCode == 0).put("exit_code", result.exitCode)
                    .put("stdout", result.stdout.takeLast(12000)).put("stderr", result.stderr.takeLast(3000)).toString()
            }
            "search_conversations" -> {
                val scope = action.value("scope")
                require(scope in setOf("", "all", "current")) { "Use current or all as the search scope." }
                ConversationSearch(graph).search(action.value("query"), chat.id.takeIf { scope == "current" }).toString()
            }
            "spawn_agents" -> {
                val array = JSONArray(action.value("assignments"))
                val tasks = List(array.length()) {
                    val assignment = array.getJSONObject(it)
                    AgentAssignment(assignment.optString("name"), assignment.getString("task"))
                }
                val teamResult = team.spawn(chat.id, tasks)
                JSONObject().put("ok", true).put("workers", JSONArray(teamResult.workers.map {
                    JSONObject().put("id", it.id).put("name", it.name)
                })).put("guidance", JSONArray(teamResult.guidance)).toString()
            }
            "team_file" -> {
                val id = action.value("recipient")
                check(graph.dao.chat(id)?.let { AgentTeamLink.from(it)?.leaderId } == chat.id)
                val op = action.value("operation")
                require(op in setOf("list_files", "read_file", "create_file"))
                kotlinx.coroutines.withContext(kotlinx.coroutines.Dispatchers.IO) {
                    WorkerSpace(graph.context.filesDir, id).execute(action.copy(tool = op))
                }
            }
            "browser" -> browser.execute(graph.context, chat.id, action)
            "team_status" -> team.status(chat, action.value("recipient"),
                action.value("offset").toIntOrNull()?.coerceAtLeast(0) ?: 0).toString()
            "team_stop" -> team.stopWorkers(chat, action.value("recipient")).toString()
            "team_message" -> team.send(chat, action.value("recipient"), action.value("message")).toString()
            "team_wait" -> team.waitForWorkers(chat).toString()
            "git_diff", "git_stage", "git_commit", "git_branch", "git_push", "github_read", "github_write" ->
                AgentGit.execute(graph, action, chat, path).toString()
            "mcp_list_tools" -> graph.mcp.list(action.value("server"), action.value("cursor")).toString()
            "mcp_call" -> graph.mcp.call(action.value("server"), action.value("name"), JSONObject(action.value("arguments"))).toString()
            "save_custom_tool" -> {
                val definition = CustomAgentTools.parse(JSONObject(action.value("definition")))
                CustomAgentTools.save(graph.context, listOf(definition), createOnly = true)
                JSONObject().put("ok", true).put("tool", definition.name).toString()
            }
            "generate_image" -> ImageTool.generate(graph, action.value("prompt"), chat.id)
            "compact_context" -> JSONObject().put("ok", true).put("note", "The conversation will be summarized now.").toString()
            "web_search" -> AgentWebSearch.search(action.value("query"))
            "save_memory" -> {
                val result = graph.commands.execute(CommandSpec(AgentWorkspace.appendMemoryCommand(action.value("content")), ownerId = chat.id, label = "Memory", kind = "workspace", terminal = TerminalChoice.TERMUX))
                if (result.exitCode == 0) {
                    val old = AiSecureStore.settings(graph.context).getString("agent_workspace_memory", "").orEmpty()
                    graph.settings.set("agent_workspace_memory", old + "\n" + action.value("content"))
                }
                JSONObject().put("ok", result.exitCode == 0).put("exit_code", result.exitCode).put("output", result.output.take(12000)).toString()
            }
            "activate_skill" -> (AgentSkillManager.findInstalled(graph.context, action.value("name")) ?: error("unknown_skill")).optString("content").take(14000)
            "install_skill" -> {
                val skill = AgentSkillManager.installFromUrl(graph.context, action.value("url"), action.value("name"))
                graph.settings.refreshWorkspace()
                JSONObject().put("ok", true).put("name", skill.name).put("description", skill.description).toString()
            }
            else -> {
                val custom = action.reviewedTool ?: error("Custom tool requires review.")
                check(custom.enabled && CustomAgentTools.list(graph.context).any { it == custom }) {
                    "The custom tool changed while awaiting approval. Request it again to review the current script."
                }
                val result = graph.commands.execute(CommandSpec(
                    custom.command(action), directory, "AI · ${custom.name}", chat.sessionId.ifBlank { chat.id },
                    terminal = requestedTerminal
                ))
                JSONObject().put("ok", result.exitCode == 0).put("exit_code", result.exitCode)
                    .put("stdout", result.stdout.takeLast(12000)).put("stderr", result.stderr.takeLast(3000)).toString()
            }
        }
    }
}
