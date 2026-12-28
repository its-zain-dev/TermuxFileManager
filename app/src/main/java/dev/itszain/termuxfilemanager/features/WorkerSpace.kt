package dev.itszain.termuxfilemanager.features

import java.io.File
import java.security.MessageDigest
import java.util.UUID
import org.json.JSONArray
import org.json.JSONObject

/** Only data files are exposed. No worker action can launch a process or resolve a host path. */
internal class WorkerSpace(base: File, id: String) {
    private val root = File(base.canonicalFile, "workers/${UUID.nameUUIDFromBytes(id.toByteArray())}")
    private val lock = locks[(root.hashCode() and Int.MAX_VALUE) % locks.size]

    companion object {
        private val locks = Array(64) { Any() }
        val files = setOf("read_file", "list_files", "search_files", "grep_files", "write_file", "create_file", "edit_file")
        val allowed = files + setOf("team_status", "team_message", "compact_context", "web_search")
        fun digest(text: String) = MessageDigest.getInstance("SHA-256").digest(text.toByteArray())
            .joinToString("") { "%02x".format(it) }
    }

    private fun resolve(path: String): File {
        require(!path.startsWith("/") || path == "/work" || path.startsWith("/work/")) { "Use /work only" }
        val parts = path.removePrefix("/work").split('/').filter { it != "" && it != "." }
        require(parts.none { it == ".." || '\u0000' in it }) { "Invalid workspace path" }
        return parts.fold(root) { dir, name -> File(dir, name) }.also {
            require(it.canonicalFile == it.absoluteFile) { "Links are forbidden" }
        }
    }

    fun clear() = synchronized(lock) {
        if (root.canonicalFile == root) root.deleteRecursively()
    }

    fun execute(a: AgentAction): String = synchronized(lock) {
        check(a.tool in files)
        root.mkdirs()
        val file = resolve(a.value("path"))
        fun display(f: File) = "/work/" + f.relativeTo(root).path
        val out = JSONObject().put("ok", true).put("path", display(file))
        if (a.tool in setOf("list_files", "search_files", "grep_files")) {
            check(file.isDirectory)
            val query = a.value("query")
            val entries = file.walkTopDown().onEnter { it.canonicalFile == it.absoluteFile }
                .maxDepth(if (a.tool == "list_files") 1 else 64).drop(1)
                .filter { it.canonicalFile == it.absoluteFile }
                .mapNotNull { f ->
                    when (a.tool) {
                        "grep_files" -> if (f.isFile) f.useLines { lines ->
                            lines.firstOrNull { it.contains(query, true) }?.let { display(f) + ": " + it.take(250) }
                        } else null
                        "search_files" -> display(f).takeIf { f.name.contains(query, true) }
                        else -> display(f)
                    }
                }.drop(a.value("offset").toIntOrNull()?.coerceAtLeast(0) ?: 0).take(40).toList()
            return@synchronized out.put("entries", JSONArray(entries)).toString()
        }
        require(file != root)
        val old = if (a.tool == "create_file") {
            check(!file.exists()) { "Already exists" }
            ""
        } else file.readText()
        val hash = digest(old)
        if (a.tool == "read_file") return@synchronized out.put("text", old).put("fingerprint", hash).toString()
        check(a.tool == "create_file" || hash == a.value("fingerprint")) { "Re-read the file first" }
        val next = if (a.tool == "edit_file") {
            val target = a.value("old_text")
            require(target.isNotEmpty() && old.contains(target) && old.indexOf(target) == old.lastIndexOf(target))
            old.replaceFirst(target, a.value("new_text"))
        } else a.value("text")
        require(next.toByteArray().size <= 262144)
        file.parentFile!!.mkdirs()
        val tmp = File.createTempFile("tfm", ".tmp", file.parentFile)
        try {
            tmp.writeText(next)
            check(tmp.renameTo(file))
        } finally { tmp.delete() }
        out.put("fingerprint", digest(next)).toString()
    }
}
