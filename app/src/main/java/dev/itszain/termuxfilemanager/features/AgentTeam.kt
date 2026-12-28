package dev.itszain.termuxfilemanager.features

import androidx.room.withTransaction
import dev.itszain.termuxfilemanager.AiSecureStore
import dev.itszain.termuxfilemanager.AppGraph
import dev.itszain.termuxfilemanager.data.ChatRecord
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withTimeoutOrNull
import org.json.JSONArray
import org.json.JSONObject
import java.util.UUID

data class AgentAssignment(val name: String, val task: String)
data class AgentSpawnResult(val workers: List<ChatRecord>, val guidance: List<String>)

data class AgentTeamLink(val leaderId: String, val assignment: String) {
    companion object {
        fun from(chat: ChatRecord): AgentTeamLink? {
            val data = runCatching { JSONObject(chat.legacy).optJSONObject("agent_team") }.getOrNull() ?: return null
            val leader = data.optString("leader")
            return leader.takeIf { it.isNotBlank() && it != chat.id }?.let { AgentTeamLink(it, data.optString("task")) }
        }
    }
}

class AgentTeam(private val graph: AppGraph, private val controller: AgentController) {
    private val spawnLock = Mutex()

    fun leaderFor(chat: ChatRecord, chats: List<ChatRecord>): String =
        AgentTeamLink.from(chat)?.leaderId?.takeIf { id -> chats.any { it.id == id } } ?: chat.id

    fun members(leader: String, chats: List<ChatRecord>) =
        chats.filter { it.id == leader || AgentTeamLink.from(it)?.leaderId == leader }

    suspend fun spawn(leaderId: String, assignments: List<AgentAssignment>): AgentSpawnResult = spawnLock.withLock {
        require(assignments.isNotEmpty() && assignments.all { it.task.isNotBlank() }) { "Give every teammate an assignment." }
        val chats = graph.dao.allChats()
        val leader = chats.firstOrNull { it.id == leaderId } ?: error("Team leader conversation is missing.")
        check(leaderFor(leader, chats) == leaderId) { "Ask the team leader to delegate new assignments." }
        check(leader.provider != "opencode") { "Choose an API provider for isolated workers" }
        val existing = members(leaderId, chats).filter { it.id != leaderId }
        val ceiling = AiSecureStore.settings(graph.context).getInt("agent_team_parallelism", 0)
        val alreadyRunning = existing.count { controller.isRunning(it.id) }
        require(ceiling <= 0 || alreadyRunning + assignments.size <= ceiling) {
            "The team has $alreadyRunning running teammates and its configured parallelism is $ceiling. Start fewer workers or raise Team parallelism in settings."
        }
        val active = existing.filter { controller.isRunning(it.id) }
        val activeTasks = active.map { AgentTeamLink.from(it)?.assignment.orEmpty() }
        val tasks = activeTasks + assignments.map { it.task }
        val vectors = graph.embeddings.vectors(tasks)
        val guidance = assignments.indices.mapNotNull { index ->
            val at = active.size + index
            val overlap = (0 until at).firstOrNull { previous ->
                tasks[previous].trim().equals(tasks[at].trim(), ignoreCase = true) ||
                    dev.itszain.termuxfilemanager.data.AgentEmbeddings.similarity(vectors[previous], vectors[at]) >= 0.92
            } ?: return@mapNotNull null
            val other = if (overlap < active.size) active[overlap].name else assignments[overlap - active.size].name
            "${assignments[index].name.ifBlank { "A new worker" }} may overlap with ${other.ifBlank { "another worker" }}. " +
                "Coordinate distinct responsibilities or ask for independent reviews explicitly."
        }
        val workers = assignments.mapIndexed { index, entry ->
            val name = entry.name.trim().ifBlank { "Agent ${existing.size + index + 1}" }
            ChatRecord(
                UUID.randomUUID().toString(), name, leader.provider, leader.sessionId, leader.autoExecute,
                JSONObject().put("agent_team", JSONObject().put("leader", leader.id).put("task", entry.task)).toString()
            )
        }
        graph.database.withTransaction { workers.forEach { graph.dao.saveChat(it) } }
        workers.zip(assignments).forEach { (worker, instruction) ->
            controller.start(worker.id, instruction.task, sender = leader.name)
        }
        AgentSpawnResult(workers, guidance)
    }

    suspend fun status(chat: ChatRecord, recipient: String = "", offset: Int = 0): JSONObject {
        val chats = graph.dao.allChats()
        val leader = leaderFor(chat, chats)
        val active = controller.active.value
        val approvals = controller.pending.value
        val candidates = members(leader, chats).filter { recipient.isBlank() || it.id == recipient || (recipient == "leader" && it.id == leader) }
        require(recipient.isBlank() || candidates.isNotEmpty()) { "Choose a teammate from team_status." }
        val page = candidates.drop(offset).take(10)
        val entries = page.map { member ->
            val link = AgentTeamLink.from(member)
            val latest = if (link == null) null else graph.dao.latestTeamReport(member.id)
            JSONObject().put("id", member.id).put("name", member.name)
                .put("role", if (member.id == leader) "leader" else "worker")
                .put("assignment", link?.assignment.orEmpty().take(if (recipient.isBlank()) 360 else 1800))
                .put("status", when {
                    member.id in approvals -> "awaiting_approval"
                    member.id in active || controller.isRunning(member.id) -> "working"
                    else -> latest?.role ?: "idle"
                })
                .put("report", latest?.text.orEmpty().take(if (recipient.isBlank()) 650 else 10_000))
        }
        return JSONObject().put("ok", true).put("leader", leader).put("members", JSONArray(entries))
            .put("total", candidates.size)
            .put("next_offset", if (offset + page.size < candidates.size) offset + page.size else JSONObject.NULL)
    }

    suspend fun stopWorkers(chat: ChatRecord, recipient: String): JSONObject {
        val chats = graph.dao.allChats()
        check(leaderFor(chat, chats) == chat.id) { "Only the team leader can stop teammates." }
        val targets = members(chat.id, chats).filter { it.id != chat.id && (recipient == "all" || recipient == it.id) }
        require(targets.isNotEmpty()) { "Choose a teammate from team_status or use all." }
        targets.forEach { controller.stop(it.id) }
        return JSONObject().put("ok", true).put("stopping", JSONArray(targets.map { it.id }))
    }

    suspend fun send(from: ChatRecord, recipient: String, text: String): JSONObject {
        require(text.isNotBlank()) { "A teammate message cannot be empty." }
        val chats = graph.dao.allChats()
        val leader = leaderFor(from, chats)
        val targets = members(leader, chats).filter { member ->
            member.id != from.id && (recipient == "all" || recipient == member.id || (recipient == "leader" && member.id == leader))
        }
        require(targets.isNotEmpty()) { "Choose a teammate from team_status." }
        targets.forEach { member -> controller.deliver(member.id, AgentNote(text, "${from.name} [${from.id}]")) }
        return JSONObject().put("ok", true).put("delivered", JSONArray(targets.map { it.id }))
    }

    suspend fun waitForWorkers(chat: ChatRecord): JSONObject {
        val chats = graph.dao.allChats()
        val leader = leaderFor(chat, chats)
        check(leader == chat.id) { "Only the leader can wait for the team. Send your results to the leader and finish your turn." }
        val workers = members(leader, chats).filter { it.id != leader && controller.isRunning(it.id) }.map { it.id }
        if (workers.isNotEmpty()) withTimeoutOrNull(15_000) {
            workers.forEach { controller.join(it) }
        }
        return status(chat)
    }

    suspend fun facts(chat: ChatRecord): String {
        val chats = graph.dao.allChats()
        val leader = leaderFor(chat, chats)
        if (leader == chat.id) {
            if (members(leader, chats).size == 1) return ""
            return "You are the team leader. Use team_status to collect reports and coordinate distinct assignments. " +
                "Workers have empty private /work folders. Send inputs via team_message or team_file, collect results via team_file, then integrate and test them yourself. Keep working on independent tasks while teammates run, and report the combined result to the user."
        }
        return "You are ${chat.name}, a worker. Leader chat ID: $leader. Your assignment: ${AgentTeamLink.from(chat)?.assignment}. " +
            "Your only filesystem is an initially empty private /work (use this instead of Termux paths). No shell. Ask for missing inputs. " +
            "Use team_status and team_message directly with peers to coordinate dependencies. Avoid acknowledgement loops. Report output paths to the leader. " +
            "Peers: " + members(leader, chats).asReversed().filter { it.id != chat.id && it.id != leader }.take(25).joinToString { "${it.name} [${it.id}]" }
    }
}
