package dev.itszain.termuxfilemanager

import android.app.Application
import android.content.Context
import dev.itszain.termuxfilemanager.data.*
import dev.itszain.termuxfilemanager.features.AgentController
import kotlinx.coroutines.*
import kotlinx.coroutines.flow.MutableStateFlow
import org.json.JSONObject

class TfmApplication : Application(), coil.ImageLoaderFactory {
    override fun newImageLoader() = coil.ImageLoader.Builder(this).components {
        add(coil.decode.SvgDecoder.Factory())
        if (android.os.Build.VERSION.SDK_INT >= 28) add(coil.decode.ImageDecoderDecoder.Factory())
        else add(coil.decode.GifDecoder.Factory())
    }.build()
    private val servers by lazy { ServerStore(this) }
    val local by lazy { AppGraph(this) }
    private fun create(id: String): AppGraph {
        if (id.isEmpty()) return local
        val server = servers.all().first { it.id == id }
        return AppGraph(this, SshConnection(server) { servers.credentials(id) })
    }
    val selected by lazy { MutableStateFlow(create(servers.activeId).also { graph ->
        graph.ssh?.let { it.paused = !it.profile.autoConnect }
    }) }
    val graph get() = selected.value
    @Synchronized fun switch(id: String) {
        val old = graph
        check(!old.agent.hasRuns()) { getString(R.string.remote_busy) }
        val next = create(id)
        if (next === old) return
        servers.select(id)
        if (id.isEmpty()) local.prefs.edit().putBoolean("agent_remote",false).apply()
        selected.value = next
        if (!next.ready.value) next.initialize() else next.queue.wake()
        old.ssh?.let { transport ->
            local.scope.launch {
                old.terminals.values.forEach { it.close() }
                transport.close()
                old.scope.coroutineContext.job.cancelAndJoin()
                old.database.close()
            }
        }
    }
    override fun onCreate() { super.onCreate(); graph.initialize() }
}
class AppGraph(val context: Context, val ssh: SshConnection? = null) {
    val instanceId = java.util.UUID.randomUUID().toString()
    val terminals: java.util.concurrent.ConcurrentMap<String, dev.itszain.termuxfilemanager.ui.SshConsole> =
        java.util.concurrent.ConcurrentHashMap()
    val workspaceId = ssh?.profile?.id.orEmpty()
    val prefs = if (ssh == null) AiSecureStore.settings(context) else context.getSharedPreferences("desk_$workspaceId", 0)
    val requestedTask = MutableStateFlow("")
    val selectedRemote = MutableStateFlow(prefs.getString("remote_chat", "").orEmpty())
    val remote get() = ssh != null
    fun isCurrent() = (context.applicationContext as? TfmApplication)?.let {
        it.graph.workspaceId == workspaceId
    } ?: true
    val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    val database = AppDatabase.create(context, workspaceId)
    val dao = database.dao()
    val settings = SettingsRepository(context)
    val termux = TermuxGateway(context, dao) { !remote && isCurrent() }
    val builtin = BuiltinShellGateway(context, dao, scope)
    private val routing = TerminalRoutingGateway(termux, builtin) {
        TerminalChoice.normalizePrimary(AiSecureStore.settings(context).getString(TerminalChoice.KEY_PRIMARY, TerminalChoice.BUILTIN))
    }
    val workspace: WorkspaceProvider = if (ssh == null) LocalWorkspaceProvider(context, termux, routing)
        else RemoteWorkspaceProvider(context, ssh, dao, scope)
    val commands: WorkspaceProvider get() = workspace
    val files get() = workspace.files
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
                if (!remote) AgentWorkspace.initializeLocal(context)
                chatGpt.load()
                openCodeAuth.load()
                if (!remote) LegacyMigration(context, database).run()
                dao.interruptStreams()
                dao.pruneFileResults()
                if (dao.allSessions().isEmpty()) dao.saveSession(SessionRecord("default", ssh?.profile?.host ?: "Termux", workspace.directory))
                if (!remote) {
                    agent.restoreInterruptedRuns()
                    queue.start()
                } else if (ssh?.profile?.autoConnect == true) launch { runCatching { ssh.probe() } }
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
