package dev.itszain.termuxfilemanager.features

import dev.itszain.termuxfilemanager.AppGraph
import dev.itszain.termuxfilemanager.data.AgentEmbeddings
import org.json.JSONArray
import org.json.JSONObject

class ConversationSearch(private val graph: AppGraph) {
    suspend fun search(query: String, chatId: String? = null): JSONObject {
        val term = query.trim()
        require(term.isNotEmpty()) { "Enter something to search for." }
        val terms = term.split(Regex("\\s+")).filter { it.length >= 2 }.distinct().take(6)
        val literal = graph.dao.searchMessages(chatId, term, 40)
        val keywords = if (terms.size <= 1) emptyList() else terms.flatMap { graph.dao.searchMessages(chatId, it, 10) }
        val recent = if (graph.embeddings.enabled()) graph.dao.searchMessages(chatId, "", 35) else emptyList()
        val rows = (literal + keywords + recent).distinctBy { it.messageId }.take(60)
        val vectors = graph.embeddings.vectors(listOf(term) + rows.map { it.text })
        val literalIds = literal.map { it.messageId }.toSet()
        val matches = rows.mapIndexed { index, row ->
            val semantic = AgentEmbeddings.similarity(vectors.firstOrNull(), vectors.getOrNull(index + 1))
            val keywordsFound = terms.count { row.text.contains(it, ignoreCase = true) }
            row to when {
                row.messageId in literalIds -> 2.0 + semantic
                semantic >= 0.48 -> 1.0 + semantic
                keywordsFound > 0 -> keywordsFound.toDouble() / terms.size
                else -> 0.0
            }
        }.filter { it.second > 0 }.sortedByDescending { it.second }.take(12)
        return JSONObject().put("ok", true).put("semantic", vectors.firstOrNull() != null)
            .put("results", JSONArray(matches.map { (row, _) ->
                val at = row.text.indexOf(term, ignoreCase = true).coerceAtLeast(0)
                JSONObject().put("chat_id", row.chatId).put("chat", row.chatName).put("message_id", row.messageId)
                    .put("role", row.role).put("time", row.time).put("excerpt", row.text.drop((at - 180).coerceAtLeast(0)).take(900))
            }))
    }
}
