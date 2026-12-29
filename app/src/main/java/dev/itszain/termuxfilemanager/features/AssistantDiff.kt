package dev.itszain.termuxfilemanager.features

import dev.itszain.termuxfilemanager.core.CommandSpec
import dev.itszain.termuxfilemanager.data.TerminalChoice

data class WorkspaceDiff(val name: String, val patch: String, val revision: String = "")

data class WorkspaceChanges(
    val diffs: List<WorkspaceDiff>,
    val untracked: List<String>,
    val limited: Boolean,
    val outsideWorkTree: Boolean = false
)

internal object AssistantDiff {
    private const val LIMIT = 48_000
    private const val LIMIT_MARKER = "TFM_DIFF_OUTPUT_LIMIT"

    internal const val OUTSIDE_TREE = "TFM_OUTSIDE_WORK_TREE"

    // Keep missing Git, unsafe ownership and disk errors distinct from ordinary folders.
    internal val requireGitTree = """
        if tree=${'$'}(LC_ALL=C git rev-parse --is-inside-work-tree 2>&1); then
            if [ "${'$'}tree" != true ]; then echo "$OUTSIDE_TREE"; exit 0; fi
        else
            case "${'$'}tree" in
                *"not a git repository"*) echo "$OUTSIDE_TREE"; exit 0 ;;
                *) printf '%s\n' "${'$'}tree" >&2; exit 1 ;;
            esac
        fi
    """.trimIndent()

    internal val projectDiffCommand = requireGitTree + "\n" + """
        base=${'$'}(git rev-parse --verify HEAD 2>/dev/null || git hash-object -t tree /dev/null) || exit
        git -c core.quotepath=false --no-pager diff --no-ext-diff --no-textconv --no-color "${'$'}base" --
    """.trimIndent()

    suspend fun load(model: WorkspaceModel, workdir: String): WorkspaceChanges {
        val diff = read(model, workdir, projectDiffCommand)
        if (diff.trim() == OUTSIDE_TREE) {
            return WorkspaceChanges(emptyList(), emptyList(), limited = false, outsideWorkTree = true)
        }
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
            bounded, if (model.graph.remote) path else AgentPaths.sessionWorkdir(path), "Assistant changes", "assistant-diff",
            terminal = TerminalChoice.TERMUX
        ))
        check(result.exitCode == 0) { result.stderr.lineSequence().firstOrNull { it.isNotBlank() }?.take(320) ?: "git_diff_failed" }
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
