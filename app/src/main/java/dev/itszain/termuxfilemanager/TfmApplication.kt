package dev.itszain.termuxfilemanager

import android.app.Application
import android.content.Context
import dev.itszain.termuxfilemanager.data.*
import dev.itszain.termuxfilemanager.features.AgentController
import kotlinx.coroutines.*
import kotlinx.coroutines.flow.MutableStateFlow
import org.json.JSONObject

class TfmApplication : Application() {
    val graph by lazy { AppGraph(this) }
    override fun onCreate() { super.onCreate(); graph.initialize() }
}
class AppGraph(val context: Context) {
    val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    val database = AppDatabase.create(context)
    val dao = database.dao()
    val settings = SettingsRepository(context)
    val termux = TermuxGateway(context, dao)
    val builtin = BuiltinShellGateway(context, dao, scope)
    val commands = TerminalRoutingGateway(termux, builtin) {
        TerminalChoice.normalizePrimary(AiSecureStore.settings(context).getString(TerminalChoice.KEY_PRIMARY, TerminalChoice.BUILTIN))
    }
    val files = TermuxFileRepository(context, termux)
    val chatGpt = ChatGptAuth(context, scope) { agent.stopAll() }
    val openCode = OpenCodeManager(context, termux)
    val openCodeAuth = OpenCodeConsoleAuth(context, scope)
    val ai = ProviderGateway(
        context,
        openCode = OpenCodeGateway(context, openCode),
        openCodeAuth = openCodeAuth
    )
    val updates = UpdateManager(context)
    val embeddings = AgentEmbeddings(context)
    val mcp = AgentMcp(context)
    val configMirror by lazy { AgentConfigMirror(this) }
    val queue = dev.itszain.termuxfilemanager.features.TaskQueue(this)
    val agent by lazy { AgentController(this) }
    val ready = MutableStateFlow(false)
    val startupError = MutableStateFlow<String?>(null)
    fun initialize() {
        scope.launch {
            try {
                settings.initialize()
                AgentWorkspace.initializeLocal(context)
                chatGpt.load()
                openCodeAuth.load()
                LegacyMigration(context, database).run()
                dao.interruptStreams()
                dao.pruneFileResults()
                if (dao.allSessions().isEmpty()) dao.saveSession(SessionRecord("default", "Termux", "~/"))
                agent.restoreInterruptedRuns()
                queue.start()
                ready.value = true
                BackgroundWorkCoordinator.refresh(context)
                updates.autoCheck()
            } catch (error: Exception) {
                startupError.value = error.message ?: "migration_failed"
                BackgroundWorkCoordinator.refresh(context)
            }
        }
    }
    suspend fun applyWorkspace(output: String) {
        AgentWorkspace.applyRead(context, output)
        settings.refreshWorkspace()
        val config = runCatching { JSONObject(AiSecureStore.settings(context).getString("agent_workspace_config", "{}").orEmpty()) }.getOrNull() ?: return
        val overrides = config.optJSONObject("sessions") ?: return
        for (chat in dao.allChats()) {
            val entry = overrides.optJSONObject(chat.id) ?: continue
            val provider = entry.optString("provider", chat.provider).takeIf { name -> AiProvider.all().any { it.id == name } } ?: chat.provider
            dao.saveChat(chat.copy(provider = provider, sessionId = entry.optString("terminalSessionId", chat.sessionId),
                autoExecute = if (entry.has("autoExecute")) entry.opt("autoExecute") as? Boolean else chat.autoExecute))
        }
    }
}
fun Context.graph(): AppGraph = (applicationContext as TfmApplication).graph
