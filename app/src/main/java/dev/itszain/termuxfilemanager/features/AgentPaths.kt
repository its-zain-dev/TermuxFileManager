package dev.itszain.termuxfilemanager.features

/**
 * Normalizes paths supplied by the AI agent.
 *
 * The app cannot read the Android filesystem root and shell/file tools should receive
 * real absolute Termux paths. Models frequently send "/" or "~/" instead, so resolve
 * both to the absolute Termux home directory before invoking the bridge or shell.
 */
object AgentPaths {
    const val HOME = "/data/data/com.termux/files/home"
    const val PREFIX = "/data/data/com.termux/files/usr"

    fun sessionWorkdir(value: String): String = resolve(value, HOME)

    fun workdir(value: String, sessionDirectory: String): String =
        if (value.isBlank()) sessionWorkdir(sessionDirectory) else resolve(value, sessionDirectory)

    fun resolve(path: String, directory: String = HOME): String {
        val base = absolute(directory.ifBlank { HOME }, HOME)
        val raw = path.trim()
        val resolved = if (raw.isEmpty()) base else absolute(raw, base)
        val normalized = normalize(resolved)
        return if (normalized == "/") HOME else normalized
    }

    private fun absolute(raw: String, base: String): String {
        val expanded = expand(raw)
        return if (expanded.startsWith("/")) expanded
        else base.trimEnd('/').ifEmpty { "/" } + "/" + expanded
    }

    private fun expand(raw: String): String = when {
        raw == "~" || raw == "\$HOME" || raw == "\${HOME}" -> HOME
        raw.startsWith("~/") -> HOME + raw.substring(1)
        raw.startsWith("\$HOME/") -> HOME + raw.substring(5)
        raw.startsWith("\${HOME}/") -> HOME + raw.substring(7)
        raw == "\$PREFIX" || raw == "\${PREFIX}" -> PREFIX
        raw.startsWith("\$PREFIX/") -> PREFIX + raw.substring(7)
        raw.startsWith("\${PREFIX}/") -> PREFIX + raw.substring(9)
        else -> raw
    }

    private fun normalize(path: String): String {
        val parts = ArrayList<String>()
        for (part in path.split('/')) {
            when (part) {
                "", "." -> Unit
                ".." -> { if (parts.isNotEmpty()) parts.removeAt(parts.lastIndex) }
                else -> { parts.add(part) }
            }
        }
        return "/" + parts.joinToString("/")
    }
}
