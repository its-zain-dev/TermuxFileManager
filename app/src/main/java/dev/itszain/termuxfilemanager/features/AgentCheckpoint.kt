package dev.itszain.termuxfilemanager.features

import dev.itszain.termuxfilemanager.AppGraph
import dev.itszain.termuxfilemanager.core.FileContent
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import org.json.JSONObject
import java.io.File

internal object AgentCheckpoint {
    private fun location(graph: AppGraph, id: String) =
        File(graph.context.noBackupFilesDir, "revisions/${WorkerSpace.digest(id)}")

    suspend fun capture(graph: AppGraph, action: AgentAction, path: String, id: String, meta: JSONObject,
                        write: suspend () -> String): String {
        val created = action.tool == "create_file"
        val before = if (created) "" else graph.files.read(path).also {
            check(it.fingerprint == action.value("fingerprint")) { "File changed. Read again." }
        }.text
        val file = location(graph, id)
        file.parentFile!!.mkdirs()
        file.writeText(before)
        val result = JSONObject(write())
        val after = result.getString("fingerprint")
        meta.put("revision", id).put("created", created).put("after", after)
        if (!result.has("diff")) {
            fun lines(value: String, prefix: String) = value.take(3800).lineSequence().joinToString("\n") { prefix + it }
            result.put("diff", "--- $path\n+++ $path\n" + lines(before, "-") + "\n" + lines(action.value("text"), "+"))
        }
        return result.toString()
    }

    suspend fun forget(graph: AppGraph, chatId: String) = withContext(Dispatchers.IO) {
        graph.dao.history(chatId).filter { it.role == "tool_call" }.forEach { location(graph, it.id).delete() }
    }

    suspend fun restore(graph: AppGraph, change: WorkspaceDiff) = withContext(Dispatchers.IO) {
        val data = JSONObject(change.revision)
        val file = location(graph, data.getString("revision"))
        check(file.isFile) { "Snapshot unavailable" }
        val hash = data.getString("after")
        if (data.getBoolean("created")) graph.files.action("delete", change.name, mapOf("fingerprint" to hash))
        else graph.files.write(FileContent(change.name, file.readText(), hash))
        file.delete()
    }
}
