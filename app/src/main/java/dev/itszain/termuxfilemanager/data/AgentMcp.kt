package dev.itszain.termuxfilemanager.data

import android.content.Context
import dev.itszain.termuxfilemanager.AiSecureStore
import dev.itszain.termuxfilemanager.data.AgentHttp.read
import dev.itszain.termuxfilemanager.data.AgentHttp.readText
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import okhttp3.HttpUrl
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody
import okhttp3.Response
import org.json.JSONArray
import org.json.JSONObject
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.atomic.AtomicLong

data class McpServer(val name: String, val url: HttpUrl)

class AgentMcp(private val context: Context) {
    private data class Session(val version: String, val id: String)
    private data class Reply(val message: JSONObject, val sessionId: String)
    private class ExpiredSession : Exception("MCP session expired")
    private val ids = AtomicLong()
    private val sessions = ConcurrentHashMap<McpServer, Session>()
    private val locks = ConcurrentHashMap<McpServer, Mutex>()

    fun servers(): List<McpServer> {
        val prefs = AiSecureStore.settings(context)
        if (!prefs.getBoolean("agent_mcp_enabled", false)) return emptyList()
        return runCatching { parseServers(prefs.getString("agent_mcp_servers", "[]").orEmpty()) }.getOrDefault(emptyList())
    }

    fun reset() { sessions.clear() }

    suspend fun list(name: String, cursor: String = ""): JSONObject {
        val servers = servers().filter { name.isBlank() || name == it.name }
        require(servers.isNotEmpty()) { "Enable and configure an MCP server in the AI settings." }
        if (name.isBlank() && servers.size > 1) return JSONObject().put("ok", true)
            .put("servers", JSONArray(servers.map { it.name }))
            .put("guidance", "Specify a server to discover its tools.")
        val server = servers.single()
        val position = if (cursor.isBlank()) JSONObject() else JSONObject(cursor)
        val remoteCursor = position.optString("remote")
        val page = operation(server, "tools/list", JSONObject().apply {
            if (remoteCursor.isNotEmpty()) put("cursor", remoteCursor)
        })
        val available = page.getJSONArray("tools")
        val tools = JSONArray()
        var offset = position.optInt("offset", 0)
        require(offset in 0..available.length()) { "MCP tool list changed. Start a new discovery request." }
        var size = 0
        while (offset < available.length()) {
            val tool = available.getJSONObject(offset)
            val length = tool.toString().length
            if (tools.length() > 0 && size + length > 11_000) break
            if (length > 11_000) {
                tools.put(JSONObject().put("name", tool.getString("name"))
                    .put("description", tool.optString("description").take(1500))
                    .put("schema_note", "Input schema exceeds the assistant tool-output budget."))
                size += 1600
            } else {
                tools.put(tool)
                size += length
            }
            offset++
        }
        val next = when {
            offset < available.length() -> JSONObject().put("remote", remoteCursor).put("offset", offset).toString()
            page.optString("nextCursor").isNotBlank() -> JSONObject().put("remote", page.getString("nextCursor")).toString()
            else -> ""
        }
        return JSONObject().put("ok", true).put("server", server.name).put("tools", tools).put("next_cursor", next)
    }

    suspend fun call(serverName: String, name: String, arguments: JSONObject): JSONObject {
        val server = servers().firstOrNull { it.name == serverName } ?: error("Unknown or disabled MCP server.")
        require(name.isNotBlank()) { "Select an MCP tool from discovery." }
        val result = operation(server, "tools/call", JSONObject().put("name", name).put("arguments", arguments))
        val encoded = result.toString()
        return JSONObject().put("ok", !result.optBoolean("isError")).apply {
            if (encoded.length <= 12_000) put("result", result)
            else {
                val parts = result.optJSONArray("content") ?: JSONArray()
                val excerpts = (0 until parts.length()).mapNotNull { parts.optJSONObject(it)?.optString("text") }
                put("truncated", true)
                put("text", excerpts.joinToString("\n").take(9000))
            }
        }
    }

    private suspend fun operation(server: McpServer, method: String, params: JSONObject): JSONObject {
        val session = session(server)
        val reply = try {
            send(server, method, params, session)
        } catch (expired: ExpiredSession) {
            sessions.remove(server, session)
            // A 404 invalidates the session before dispatching the requested operation.
            send(server, method, params, session(server))
        }
        return reply.message.getJSONObject("result")
    }

    private suspend fun session(server: McpServer): Session = locks.getOrPut(server) { Mutex() }.withLock {
        sessions[server]?.let { return@withLock it }
        val result = send(server, "initialize", JSONObject().put("protocolVersion", VERSION)
            .put("clientInfo", JSONObject().put("name", "TermuxFileManager").put("version", "2.1"))
            .put("capabilities", JSONObject()), null)
        val version = result.message.getJSONObject("result").getString("protocolVersion")
        require(version in setOf(VERSION, "2025-06-18", "2025-03-26")) { "Unsupported MCP protocol version $version" }
        val session = Session(version, result.sessionId)
        send(server, "notifications/initialized", JSONObject(), session, notification = true)
        sessions[server] = session
        session
    }

    private suspend fun send(
        server: McpServer, method: String, params: JSONObject, session: Session?, notification: Boolean = false
    ): Reply {
        val id = if (notification) null else ids.incrementAndGet()
        val body = JSONObject().put("jsonrpc", "2.0").put("method", method).put("params", params)
            .apply { if (id != null) put("id", id) }
        val key = AiSecureStore.getKey(context, credentialKey(server))
        val req = Request.Builder().url(server.url)
            .header("Accept", "application/json, text/event-stream")
            .apply {
                if (key.isNotBlank()) header("Authorization", "Bearer $key")
                if (session != null) {
                    header("MCP-Protocol-Version", session.version)
                    if (session.id.isNotBlank()) header("Mcp-Session-Id", session.id)
                }
            }
            .post(body.toString().toRequestBody("application/json".toMediaType())).build()
        return AgentHttp.client.newCall(req).read { response ->
            if (response.code == 404 && session?.id?.isNotBlank() == true) throw ExpiredSession()
            check(response.isSuccessful) { "MCP server ${server.name} returned HTTP ${response.code}." }
            val message = when {
                notification -> JSONObject()
                response.header("Content-Type").orEmpty().startsWith("text/event-stream", ignoreCase = true) -> readEvent(response, id!!)
                else -> JSONObject(response.readText())
            }
            if (id != null) {
                check(message.optLong("id", -1) == id) { "MCP response ID did not match the request." }
                message.optJSONObject("error")?.let { error(it.optString("message", "MCP request failed.").take(1000)) }
            }
            Reply(message, response.header("Mcp-Session-Id").orEmpty())
        }
    }

    private fun readEvent(response: Response, id: Long): JSONObject {
        val source = response.body?.source() ?: error("Empty MCP response.")
        val data = StringBuilder()
        while (!source.exhausted()) {
            val line = source.readUtf8LineStrict(1_000_000)
            if (line.isEmpty() && data.isNotEmpty()) {
                val message = JSONObject(data.toString())
                if (message.optLong("id", -1) == id && (message.has("result") || message.has("error"))) return message
                data.setLength(0)
            } else if (line.startsWith("data:")) {
                data.append(line.removePrefix("data:").removePrefix(" ")).append('\n')
                check(data.length <= 1_000_000) { "MCP event is too large." }
            }
        }
        error("MCP stream ended before returning a result.")
    }

    companion object {
        private const val VERSION = "2025-11-25"

        fun credentialKey(server: McpServer) = AgentHttp.credentialKey("agent_mcp_${server.name}", server.url)

        fun parseServers(raw: String): List<McpServer> {
            val entries = JSONArray(raw)
            val names = mutableSetOf<String>()
            return List(entries.length()) { index ->
                val item = entries.getJSONObject(index)
                val name = item.getString("name").trim()
                require(name.matches(Regex("[A-Za-z0-9_-]{1,64}")) && names.add(name)) {
                    "Each MCP server needs a unique name with letters, digits, hyphens or underscores."
                }
                McpServer(name, AgentHttp.endpoint(item.getString("url")))
            }
        }
    }
}
