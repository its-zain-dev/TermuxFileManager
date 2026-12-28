package dev.itszain.termuxfilemanager.features

import dev.itszain.termuxfilemanager.core.CommandSpec
import dev.itszain.termuxfilemanager.data.TerminalChoice

data class WorkspaceDiff(val name: String, val patch: String, val revision: String = "")

data class WorkspaceChanges(
    val diffs: List<WorkspaceDiff>,
    val untracked: List<String>,
    val limited: Boolean
)

internal object AssistantDiff {
    private const val LIMIT = 48_000
    private const val LIMIT_MARKER = "TFM_DIFF_OUTPUT_LIMIT"

    suspend fun load(model: WorkspaceModel, workdir: String): WorkspaceChanges {
        val diff = read(model, workdir, """
            base=${'$'}(git rev-parse --verify HEAD 2>/dev/null || git hash-object -t tree /dev/null) || exit
            git -c core.quotepath=false --no-pager diff --no-ext-diff --no-textconv --no-color "${'$'}base" --
        """.trimIndent())
        val files = read(model, workdir, "git -c core.quotepath=false ls-files --others --exclude-standard --full-name")
        return WorkspaceChanges(
            split(diff.removeSuffix("$LIMIT_MARKER\n").removeSuffix(LIMIT_MARKER)),
            files.lineSequence().filter { it.isNotBlank() && it != LIMIT_MARKER }.toList(),
            diff.lineSequence().any { it == LIMIT_MARKER } || files.lineSequence().any { it == LIMIT_MARKER }
        )
    }

    private suspend fun read(model: WorkspaceModel, path: String, command: String): String {
        // Drain the command while bounding the string the Termux IPC result must carry.
        val bounded = """
            set -o pipefail
            ( $command
            ) | awk -v limit=$LIMIT 'length(${'$'}0) + count + 1 <= limit && !truncated {
                print; count += length(${'$'}0) + 1; next
            } { truncated = 1 } END { if (truncated) print "$LIMIT_MARKER" }'
        """.trimIndent()
        val result = model.graph.commands.execute(CommandSpec(
            bounded, AgentPaths.sessionWorkdir(path), "Assistant changes", "assistant-diff",
            terminal = TerminalChoice.TERMUX
        ))
        check(result.exitCode == 0) { result.stderr.ifBlank { "git_diff_failed" } }
        return result.stdout
    }

    internal fun split(diff: String): List<WorkspaceDiff> {
        val blocks = diff.split(Regex("(?m)(?=^diff --git )")).filter(String::isNotBlank)
        return blocks.map { block ->
            val lines = block.lineSequence().takeWhile { !it.startsWith("@@") }.toList()
            val newPath = lines.firstOrNull { it.startsWith("+++ ") }?.removePrefix("+++ ")
            val oldPath = lines.firstOrNull { it.startsWith("--- ") }?.removePrefix("--- ")
            val name = newPath?.takeUnless { it == "/dev/null" }?.substringBefore('\t')?.trim('"')?.removePrefix("b/")
                ?: oldPath?.substringBefore('\t')?.trim('"')?.removePrefix("a/")
                ?: lines.firstOrNull { it.startsWith("rename to ") }?.removePrefix("rename to ")
                ?: lines.firstOrNull().orEmpty().substringAfter(" b/", "")
            WorkspaceDiff(name, block)
        }
    }
}
