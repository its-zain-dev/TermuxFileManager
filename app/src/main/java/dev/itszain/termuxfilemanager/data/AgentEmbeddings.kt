package dev.itszain.termuxfilemanager.data

import android.content.Context
import dev.itszain.termuxfilemanager.AiSecureStore
import dev.itszain.termuxfilemanager.data.AgentHttp.read
import dev.itszain.termuxfilemanager.data.AgentHttp.readText
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.withTimeoutOrNull
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody
import org.json.JSONArray
import org.json.JSONObject
import kotlin.math.sqrt

class AgentEmbeddings(private val context: Context) {
    private val cache = object : LinkedHashMap<String, DoubleArray>(256, 0.75f, true) {
        override fun removeEldestEntry(eldest: MutableMap.MutableEntry<String, DoubleArray>) = size > 256
    }

    fun enabled(): Boolean {
        val prefs = AiSecureStore.settings(context)
        return !prefs.getString("agent_embedding_endpoint", "").isNullOrBlank() &&
            !prefs.getString("agent_embedding_model", "").isNullOrBlank()
    }

    suspend fun vectors(text: List<String>): List<DoubleArray?> {
        val prefs = AiSecureStore.settings(context)
        val endpoint = prefs.getString("agent_embedding_endpoint", "").orEmpty()
        val model = prefs.getString("agent_embedding_model", "").orEmpty()
        if (endpoint.isBlank() || model.isBlank() || text.isEmpty()) return text.map { null }
        val snippets = text.map { it.take(1600) }
        fun cacheKey(value: String) = "$endpoint\n$model\n$value"
        val missing = synchronized(cache) { snippets.distinct().filter { cacheKey(it) !in cache } }
        if (missing.isNotEmpty()) {
            val loaded = withTimeoutOrNull(10_000) {
                try {
                    fetch(endpoint, model, missing)
                } catch (cancelled: CancellationException) {
                    throw cancelled
                } catch (_: Exception) {
                    null
                }
            }
            if (loaded != null) synchronized(cache) {
                missing.zip(loaded).forEach { (snippet, vector) -> cache[cacheKey(snippet)] = vector }
            }
        }
        return synchronized(cache) { snippets.map { cache[cacheKey(it)] } }
    }

    private suspend fun fetch(endpoint: String, model: String, text: List<String>): List<DoubleArray> {
        val url = AgentHttp.endpoint(endpoint)
        val key = AiSecureStore.getKey(context, AgentHttp.credentialKey("agent_embeddings", url))
        val payload = JSONObject().put("model", model).put("input", JSONArray(text)).toString()
        val request = Request.Builder().url(url)
            .post(payload.toRequestBody("application/json".toMediaType()))
            .apply { if (key.isNotBlank()) header("Authorization", "Bearer $key") }.build()
        return AgentHttp.client.newCall(request).read { reply ->
            check(reply.isSuccessful) { "Embedding endpoint returned HTTP ${reply.code}" }
            val data = JSONObject(reply.readText(12_000_000)).getJSONArray("data")
            val vectors = List(data.length()) { data.getJSONObject(it) }
                .associate { it.getInt("index") to it.getJSONArray("embedding") }
            text.indices.map { index ->
                val vector = vectors.getValue(index)
                val values = DoubleArray(vector.length()) { vector.getDouble(it) }
                val norm = sqrt(values.sumOf { it * it })
                require(norm > 0 && norm.isFinite()) { "Invalid embedding vector." }
                DoubleArray(values.size) { values[it] / norm }
            }
        }
    }

    companion object {
        fun credentialKey(endpoint: String) = AgentHttp.credentialKey("agent_embeddings", AgentHttp.endpoint(endpoint))

        fun similarity(first: DoubleArray?, second: DoubleArray?): Double {
            if (first == null || second == null || first.size != second.size) return 0.0
            return first.indices.sumOf { first[it] * second[it] }
        }
    }
}
