package dev.itszain.termuxfilemanager.features

import dev.itszain.termuxfilemanager.AppGraph
import dev.itszain.termuxfilemanager.core.CommandSpec
import dev.itszain.termuxfilemanager.core.shellQuote
import dev.itszain.termuxfilemanager.data.ChatRecord
import dev.itszain.termuxfilemanager.data.TerminalChoice
import org.json.JSONArray
import org.json.JSONObject

object AgentGit {
    suspend fun execute(graph: AppGraph, action: AgentAction, chat: ChatRecord, path: String): JSONObject {
        val github = action.tool.startsWith("github_")
        val arguments = if (github) githubArguments(action) else gitArguments(action)
        val command = arguments.joinToString(" ", transform = ::shellQuote)
        val setup = if (github) {
            "command -v gh >/dev/null || { echo 'Install GitHub CLI in Termux: pkg install git gh; then run gh auth login' >&2; exit 127; }; "
        } else ""
        val result = graph.commands.execute(CommandSpec(
            "command -v git >/dev/null || { echo 'Install Git in Termux: pkg install git' >&2; exit 127; }; " +
                setup + "GIT_TERMINAL_PROMPT=0 GH_PROMPT_DISABLED=1 $command",
            path, "AI · ${action.tool}", chat.sessionId.ifBlank { chat.id }, terminal = TerminalChoice.TERMUX
        ))
        val limit = 14_000
        return JSONObject().put("ok", result.exitCode == 0).put("exit_code", result.exitCode)
            .put(if (action.tool == "git_diff" || action.value("operation") == "pr_diff") "diff" else "stdout", result.stdout.take(limit))
            .put("truncated", result.stdout.length > limit).put("stderr", result.stderr.take(3000))
    }

    private fun gitArguments(action: AgentAction): List<String> {
        val command = when (action.tool) {
            "git_diff" -> buildList {
                addAll(listOf("diff", "--no-ext-diff", "--no-textconv"))
                if (action.value("staged").equals("true", true)) add("--cached")
                add("--")
                action.value("file").takeIf(String::isNotBlank)?.let(::add)
            }
            "git_stage" -> {
                val files = JSONArray(action.value("files"))
                require(files.length() > 0) { "Specify at least one file to stage." }
                listOf("--literal-pathspecs", "add", "--") + List(files.length()) { files.getString(it) }
            }
            "git_commit" -> listOf("commit", "-m", action.required("message"))
            "git_branch" -> {
                val branch = action.required("branch")
                require(!branch.startsWith("-")) { "Invalid branch name." }
                if (action.value("create").equals("true", true)) listOf("switch", "-c", branch)
                else listOf("switch", "--", branch)
            }
            "git_push" -> listOf("push")
            else -> error("Unknown Git operation.")
        }
        return listOf("git", "--no-pager") + command
    }

    private fun githubArguments(action: AgentAction): List<String> {
        val operation = action.required("operation")
        val repo = action.value("repository")
        require(repo.isBlank() || repo.matches(Regex("[A-Za-z0-9_.-]+/[A-Za-z0-9_.-]+")) && !repo.startsWith('-')) {
            "Use an owner/repository name."
        }
        fun number() = action.value("number").toIntOrNull()?.takeIf { it > 0 }?.toString()
            ?: error("Specify a positive issue or pull request number.")
        val command = when (action.tool) {
            "github_read" -> when (operation) {
                "auth_status" -> return listOf("gh", "auth", "status")
                "repo_view" -> return listOf("gh", "repo", "view") + listOf(repo).filter(String::isNotBlank) +
                    listOf("--json", "nameWithOwner,description,defaultBranchRef,url,visibility")
                "issue_list" -> listOf("issue", "list", "--limit", "30")
                "issue_view" -> listOf("issue", "view", number(), "--json", "number,title,body,state,url")
                "pr_list" -> listOf("pr", "list", "--limit", "30")
                "pr_view" -> listOf("pr", "view", number(), "--json", "number,title,body,state,url,files")
                "pr_diff" -> listOf("pr", "diff", number(), "--color", "never")
                else -> error("Unknown GitHub read operation.")
            }
            "github_write" -> when (operation) {
                "clone" -> return listOf("gh", "repo", "clone", action.required("repository"))
                "issue_create" -> listOf("issue", "create", "--title=" + action.required("title"), "--body=" + action.value("body"))
                "pr_create" -> listOf("pr", "create", "--title=" + action.required("title"), "--body=" + action.value("body")) +
                    listOf(action.value("base")).filter(String::isNotBlank).map { "--base=$it" }
                else -> error("Unknown GitHub write operation.")
            }
            else -> error("Unknown GitHub tool.")
        }
        return listOf("gh") + command + if (repo.isBlank()) emptyList() else listOf("--repo", repo)
    }

    private fun AgentAction.required(field: String): String =
        value(field).also { require(it.isNotBlank()) { "Missing $field." } }
}
