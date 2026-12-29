package dev.itszain.termuxfilemanager.data

/** Scripts run on the target so the package manager or vendor installer detects its ABI. */
enum class CliTool(val title: String, val executable: String) {
    CODEX("Codex", "codex"),
    OPENCODE("OpenCode", "opencode"),
    ANTIGRAVITY("Antigravity", "agy");

    // Prefer Bionic packages over leftover Linux binaries in the home directory.
    private val path get() = when (this) {
        OPENCODE -> "export PATH=\"\${PREFIX:+\$PREFIX/bin:}\$HOME/.opencode/bin:\$PATH\""
        else -> "export PATH=\"\${PREFIX:+\$PREFIX/bin:}\$HOME/.local/bin:\$PATH\""
    }

    private val installer get() = when (this) {
        CODEX -> "https://chatgpt.com/codex/install.sh"
        OPENCODE -> "https://opencode.ai/install"
        ANTIGRAVITY -> "https://antigravity.google/cli/install.sh"
    }

    private fun vendorInstall(): String {
        val interpreter = if (this == CODEX) "sh" else "bash"
        return """
            script=$(mktemp)
            trap 'rm -f "${'$'}script"' EXIT
            curl -fsSL --proto '=https' --proto-redir '=https' '$installer' -o "${'$'}script"
            $interpreter "${'$'}script"
            rm -f "${'$'}script"
            trap - EXIT
        """.trimIndent()
    }

    fun install(termux: Boolean): String {
        val native = if (this == ANTIGRAVITY) {
            """[ "$(dpkg --print-architecture)" = aarch64 ] || { echo 'Antigravity requires arm64 Termux'; exit 1; }
""" + vendorInstall()
        } else "pkg update -y\npkg install -y $executable"
        val body = if (termux) native else """
            if [ "$(uname -o 2>/dev/null)" = Android ] || [ "${'$'}{PREFIX:-}" = /data/data/com.termux/files/usr ]; then
                ${native.replace("\n", "\n    ")}
            else
                ${vendorInstall().replace("\n", "\n    ")}
            fi
        """.trimIndent()
        return "set -e\n$body\n$path\n$executable --version"
    }

    fun launch(termux: Boolean, installFirst: Boolean): String {
        val setup = if (installFirst) install(termux) else path
        return "$setup\nexec $executable"
    }

    companion object {
        fun matches(command: String) = entries.any {
            command.trim().substringBefore(' ') == it.executable
        }
    }
}
