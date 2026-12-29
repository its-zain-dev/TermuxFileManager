package dev.itszain.termuxfilemanager

import android.content.Intent
import android.view.KeyEvent
import androidx.compose.foundation.shape.RoundedCornerShape
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import androidx.compose.foundation.verticalScroll
import androidx.compose.foundation.rememberScrollState
import androidx.activity.compose.BackHandler
import org.json.JSONObject
import android.content.res.Configuration
import android.net.Uri
import android.os.Bundle
import android.view.ContextThemeWrapper
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.foundation.layout.*
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.outlined.ArrowBack
import androidx.compose.material.icons.outlined.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.unit.Density
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import androidx.core.view.WindowCompat
import androidx.lifecycle.ViewModel
import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import androidx.navigation.NavType
import androidx.navigation.compose.*
import androidx.navigation.navArgument
import dev.itszain.termuxfilemanager.data.AppSettings
import dev.itszain.termuxfilemanager.features.*
import dev.itszain.termuxfilemanager.ui.*
import java.util.Locale

class MainActivity : ComponentActivity() {
    private var shortcut by mutableIntStateOf(0)
    override fun onKeyShortcut(keyCode: Int, event: KeyEvent): Boolean {
        if (event.isCtrlPressed && event.isShiftPressed && event.keyCode == KeyEvent.KEYCODE_P) {
            if (event.action == KeyEvent.ACTION_DOWN && event.repeatCount == 0) shortcut++
            return true
        }
        return super.onKeyShortcut(keyCode, event)
    }

    private var request by mutableStateOf<Intent?>(null)
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        request = if (savedInstanceState == null) intent else null
        setContent {
            val active by (applicationContext as TfmApplication).selected.collectAsStateWithLifecycle()
            key(active.instanceId) { TfmApp(active, request, shortcut) { request = null } }
        }
    }
    override fun onResume() {
        super.onResume()
        BackgroundWorkCoordinator.refresh(this)
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        setIntent(intent)
        request = intent
    }
}

private inline fun <reified T : ViewModel> factory(crossinline create: () -> T) = object : ViewModelProvider.Factory {
    @Suppress("UNCHECKED_CAST")
    override fun <V : ViewModel> create(modelClass: Class<V>): V = create() as V
}

@OptIn(ExperimentalMaterial3Api::class, ExperimentalLayoutApi::class)
@Composable
fun TfmApp(graph: AppGraph, request: Intent? = null, shortcut: Int = 0, consumed: () -> Unit = {}) {
    val appearance by graph.settings.appearance.collectAsStateWithLifecycle(AppSettings())
    val ready by graph.ready.collectAsStateWithLifecycle()
    val startupError by graph.startupError.collectAsStateWithLifecycle()
    val originalContext = LocalContext.current
    val originalConfiguration = LocalConfiguration.current

    val localized = remember(appearance.language, originalConfiguration) {
        val config = Configuration(originalConfiguration)
        if (appearance.language != "system") {
            val locale = Locale.forLanguageTag(appearance.language)
            config.setLocale(locale)
            config.setLayoutDirection(locale)
        }
        // Preserve the Activity in the context chain for result launchers and browser intents.
        ContextThemeWrapper(originalContext, R.style.AppTheme).apply { applyOverrideConfiguration(config) }
    }
    val rtl = localized.resources.configuration.layoutDirection == android.view.View.LAYOUT_DIRECTION_RTL

    CompositionLocalProvider(
        LocalDensity provides Density(LocalDensity.current.density * appearance.scale / 100f,LocalDensity.current.fontScale),
        LocalContext provides localized,
        LocalConfiguration provides localized.resources.configuration,
        LocalLayoutDirection provides if (rtl) LayoutDirection.Rtl else LayoutDirection.Ltr
    ) {
        TfmTheme(appearance.theme, appearance.dynamicColor,appearance.accent,appearance.interfaceFont) {
            val dark = MaterialTheme.colorScheme.background.luminance() < 0.5f
            SideEffect {
                (originalContext as? ComponentActivity)?.let {
                    WindowCompat.getInsetsController(it.window, it.window.decorView).apply {
                        isAppearanceLightStatusBars = !dark
                        isAppearanceLightNavigationBars = !dark
                    }
                }
            }
            Surface(Modifier.fillMaxSize()) {
                UpdateDialogHost(graph)
                if (!ready) {
                    Column(
                        Modifier.fillMaxSize().safeDrawingPadding().padding(24.dp),
                        verticalArrangement = Arrangement.Center,
                        horizontalAlignment = Alignment.CenterHorizontally
                    ) {
                        if (startupError != null) {
                            Text(stringResource(R.string.startup_error), style = MaterialTheme.typography.headlineSmall)
                            Text(stringResource(R.string.startup_error_body))
                            Spacer(Modifier.height(16.dp))
                            ErrorNotice(startupError!!) { graph.startupError.value = null; graph.initialize() }
                        } else {
                            CircularProgressIndicator()
                        }
                    }
                } else {
                    val files: FilesModel = viewModel(key = "files:"+graph.instanceId, factory = factory { FilesModel(graph) })
                    val workspace: WorkspaceModel = viewModel(key = "desk:"+graph.instanceId, factory = factory { WorkspaceModel(graph) })
                    val editor: EditorModel = viewModel(key = "editor:"+graph.instanceId, factory = factory { EditorModel(graph) })
                    val nav = rememberNavController()
                    val entry by nav.currentBackStackEntryAsState()
                    val route = entry?.destination?.route ?: "files"
                    var incomingPath by rememberSaveable { mutableStateOf("") }
                    var incomingCommand by rememberSaveable { mutableStateOf("") }
                    var editorExit by remember { mutableStateOf(false) }
                    val error by workspace.error.collectAsStateWithLifecycle()
                    val activeAgents by graph.agent.active.collectAsStateWithLifecycle()
                    val pendingApprovals by graph.agent.pending.collectAsStateWithLifecycle()
                    val openCodeStatus by graph.openCode.status.collectAsStateWithLifecycle()

                    val session by workspace.sessionId.collectAsStateWithLifecycle()
                    val directory by files.state.collectAsStateWithLifecycle()
                    val prefs = graph.prefs
                    var layout by remember(session) { mutableStateOf(DeskLayout.read(runCatching {
                        JSONObject(prefs.getString("desk_layouts", "{}").orEmpty()).optJSONObject(session)
                    }.getOrNull())) }
                    val current = entry?.arguments?.getString("path")?.takeIf { route.startsWith("editor") } ?: route
                    val root = route !in setOf("settings","setup")
                    var palette by remember { mutableStateOf(false) }
                    var seenShortcut by remember { mutableIntStateOf(shortcut) }
                    LaunchedEffect(shortcut) { if (shortcut != seenShortcut) { palette = true; seenShortcut = shortcut } }
                    LaunchedEffect(current, session) { if (root) layout = layout.open(current) }
                    LaunchedEffect(layout, session) {
                        delay(300)
                        val all = runCatching { JSONObject(prefs.getString("desk_layouts", "{}").orEmpty()) }.getOrDefault(JSONObject())
                        prefs.edit().putString("desk_layouts", all.put(session, layout.json()).toString()).apply()
                    }
                    fun go(destination: String) {
                        nav.navigate(destination) {
                            popUpTo("files") { saveState = true }
                            launchSingleTop = true
                            restoreState = destination != "files"
                        }
                    }
                    var focus by rememberSaveable { mutableStateOf(false) }
                    val focused = focus && route=="assistant"
                    val fullscreen = route == "opencode" || focused
                    BackHandler(focused) { focus=false }
                    val dirty by remember(graph) { graph.dao.draftPaths() }.collectAsStateWithLifecycle(emptyList())
                    val editorState by editor.state.collectAsStateWithLifecycle()
                    val unsaved = if (editorState.dirty) dirty.toSet()+editorState.path else dirty.toSet()
                    val drawer = rememberDrawerState(DrawerValue.Closed)
                    val scope = rememberCoroutineScope()
                    var showServers by remember { mutableStateOf(false) }
                    if (showServers) ModalBottomSheet(onDismissRequest={showServers=false}) {
                        Column(Modifier.verticalScroll(rememberScrollState()).padding(16.dp)) { ServerSettings(graph) }
                    }
                    fun openTerminal(path: String, command: String) {
                        incomingPath = path
                        incomingCommand = command
                        go("terminal")
                    }
                    fun openEditor(path: String, line: Int = 1) {
                        nav.navigate("editor?path=${Uri.encode(path)}&line=$line") {
                            popUpTo("files")
                        }
                    }
                    fun askAi(prompt: String) {
                        workspace.suggestedPrompt.value = prompt
                        go("assistant")
                    }

                    fun selectTab(key: String) {
                        if (key == current) return
                        if (key in setOf("setup","opencode") && graph.remote) { showServers=true; return }
                        if (key in destinationsMap) go(key) else openEditor(key)
                    }
                    var restored by rememberSaveable { mutableStateOf(false) }
                    LaunchedEffect(entry != null) {
                        if (entry == null) return@LaunchedEffect
                        if (!restored && request == null && current == "files") {
                            prefs.getString("active_tab",null)?.takeIf { it in layout.tabs }?.let(::selectTab)
                        }
                        restored=true
                    }
                    LaunchedEffect(current, restored, entry != null) {
                        if (entry != null && root && restored) prefs.edit().putString("active_tab",current).apply()
                    }
                    if (palette) CommandPalette(layout, directory.entries, { layout = it }, ::selectTab) { palette = false }

                    @Composable
                    fun panel(key: String) {
                        when (key) {
                            "files" -> FilesScreen(files, ::openEditor, ::openTerminal, ::askAi) { nav.navigate("setup") }
                            "terminal" -> TerminalScreen(workspace, incomingPath, incomingCommand, ::askAi) { incomingPath = ""; incomingCommand = "" }
                            "assistant" -> AssistantScreen(workspace, { nav.navigate("settings") }, { nav.navigate("setup") }, ::openTerminal, { go("opencode") }, files, focused) { openEditor(it) }
                            "preview" -> ArtifactPanel(editor, workspace, files, ::openEditor)
                            "mission" -> if (graph.remote) RemoteAssistant(graph,{showServers=true},{openEditor(it)}) else MissionPanel(workspace) { go("assistant") }
                            "project" -> ProjectPanel(workspace, directory.path, ::openEditor, ::openTerminal, ::askAi)
                        }
                    }
                    LaunchedEffect(request, entry != null) {
                        if (entry == null) return@LaunchedEffect
                        request?.let {
                            val targetId = it.getStringExtra("workspace")?.takeIf { _ -> TaskNotifications.trusted(graph.context,it) }
                            if (targetId != null && graph.workspaceId != targetId) {
                                val app = graph.context.applicationContext as TfmApplication
                                if (!graph.agent.hasRuns() && (targetId.isEmpty() || dev.itszain.termuxfilemanager.data.ServerStore(graph.context).all().any { p -> p.id == targetId })) {
                                    app.switch(targetId)
                                } else consumed()
                                return@LaunchedEffect
                            }
                            val shared = it.getStringExtra("shared_command").orEmpty()
                            val targetRoute = it.getStringExtra("route").orEmpty()
                            if (targetRoute == "assistant") {
                                it.getStringExtra("assistant_chat")?.takeIf(String::isNotBlank)?.let { chat ->
                                    if (graph.remote && targetId != null) {
                                        graph.selectedRemote.value = chat
                                        graph.requestedTask.value = it.getStringExtra("task").orEmpty()
                                    } else if (!graph.remote) workspace.selectChat(chat)
                                }
                            }
                            if (shared.isNotBlank()) openTerminal("~/", shared)
                            else if (targetRoute in setOf("files", "terminal", "assistant", "opencode", "tools")) go(targetRoute)
                            consumed()
                        }
                    }

                    @Composable
                    fun NavBadgeIcon(destination: String, icon: androidx.compose.ui.graphics.vector.ImageVector) {
                        val showBadge = (destination == "assistant" && (activeAgents.isNotEmpty() || pendingApprovals.isNotEmpty())) ||
                            (destination == "opencode" && openCodeStatus.running)
                        BadgedBox(badge = {
                            if (showBadge) {
                                Badge(
                                    containerColor = if (destination == "assistant" && pendingApprovals.isNotEmpty())
                                        LocalTfmColors.current.warning else MaterialTheme.colorScheme.primary
                                )
                            }
                        }) { Icon(icon, null) }
                    }

                    Box(Modifier.fillMaxSize()) {
                        val connection = graph.ssh?.state?.collectAsStateWithLifecycle()?.value
                        val environment = graph.ssh?.profile?.let { (if (connection?.online==true) "● " else "○ ") + it.host }
                            ?: tr("● Local · Termux","● محلي · Termux")
                        ModalNavigationDrawer(drawerState=drawer, gesturesEnabled=root && !fullscreen,
                            drawerContent={
                                ModalDrawerSheet(Modifier.widthIn(max=340.dp)) {
                                    Column(Modifier.verticalScroll(rememberScrollState()).padding(12.dp)) {
                                        Text("CodeSkiff",Modifier.padding(16.dp),style=MaterialTheme.typography.headlineSmall)
                                        NavigationDrawerItem(label={ Text(environment) },selected=false,
                                            icon={ Icon(Icons.Outlined.Dns,null) },onClick={
                                                scope.launch { drawer.close() }
                                                showServers=true
                                            })
                                        for (key in layout.dock + (destinationsMap.keys - layout.dock.toSet())) {
                                            val label = destinationsMap.getValue(key)
                                            if (graph.remote && key in setOf("opencode","setup","mission")) continue
                                            NavigationDrawerItem(label={ Text(stringResource(label)) },selected=key==current,
                                                icon={ NavBadgeIcon(key,if (key=="settings") Icons.Outlined.Settings else tabIcon(key)) },
                                                onClick={scope.launch {drawer.close()};selectTab(key)})
                                        }
                                    }
                                }
                            }) {
                        Scaffold(
                            modifier = Modifier.fillMaxSize(),
                            contentWindowInsets = if (route=="opencode") WindowInsets(0, 0, 0, 0) else ScaffoldDefaults.contentWindowInsets,
                            topBar = {
                                if (!fullscreen) Surface(Modifier.statusBarsPadding()) {
                                    if (root) Column {
                                        DeskStrip(appearance.glass,layout,current,{ layout=it },::selectTab,{ tab ->
                                            if (tab==current && route.startsWith("editor")) editorExit=true
                                            else {
                                                layout=layout.close(tab)
                                                if (current==tab) go("files")
                                            }
                                        }, {scope.launch { drawer.open() }}, {focus=true}, unsaved,
                                            activeAgents.isNotEmpty()) { palette=true }
                                        if (graph.remote) TextButton({showServers=true},Modifier.height(32.dp),
                                            contentPadding=PaddingValues(horizontal=12.dp)) {
                                            Text(environment,style=MaterialTheme.typography.labelMedium)
                                        }
                                    }
                                    else Row(verticalAlignment = Alignment.CenterVertically) {
                                        IconButton({ nav.popBackStack() }) { Icon(Icons.AutoMirrored.Outlined.ArrowBack, stringResource(R.string.close)) }
                                        Text(stringResource(destinationsMap.getValue(route)), style = MaterialTheme.typography.titleMedium)
                                    }
                                }
                            }
                        ) { padding ->
                            Row(Modifier.fillMaxSize().padding(padding).consumeWindowInsets(padding).imePadding()) {
                                val panes = if (fullscreen || !root || route == layout.split) layout.copy(split = "") else layout
                                Box(Modifier.weight(1f).fillMaxHeight()) {
                                DeskPanes(panes, { layout = it }, primary = {
                                CompositionLocalProvider(LocalCodeEditor provides { path -> openEditor(path) }) {
                                NavHost(navController = nav, startDestination = "files", modifier = Modifier.fillMaxSize()) {
                                    listOf("files","terminal","assistant","project","preview","mission").forEach { key ->
                                        composable(key) { panel(key) }
                                    }
                                    composable("opencode") {
                                        if (graph.remote) LaunchedEffect(Unit) { go("files") }
                                        else OpenCodeScreen(graph) { go("files") }
                                    }
                                    composable("tools") {
                                        ToolsScreen(workspace, ::askAi)
                                    }
                                    composable("settings") {
                                        SettingsScreen(graph, { nav.navigate("setup") }) { go("opencode") }
                                    }
                                    composable("setup") {
                                        if (graph.remote) Column(Modifier.verticalScroll(rememberScrollState()).padding(16.dp)) { ServerSettings(graph) }
                                        else SetupScreen(graph) { files.refresh() }
                                    }
                                    composable(
                                        route = "editor?path={path}&line={line}",
                                        arguments = listOf(
                                            navArgument("path") { type = NavType.StringType; defaultValue = "" },
                                            navArgument("line") { type = NavType.IntType; defaultValue = 1 }
                                        )
                                    ) { back ->
                                        EditorScreen(
                                            model = editor,
                                            path = back.arguments?.getString("path").orEmpty(),
                                            initialLine = back.arguments?.getInt("line") ?: 1,
                                            requestExit = editorExit,
                                            resetExit = { editorExit = false },
                                            openTerminal = ::openTerminal
                                        ) {
                                            layout = layout.close(back.arguments?.getString("path").orEmpty())
                                            nav.popBackStack()
                                            files.refresh()
                                        }
                                    }
                                }
                                }
                                }, secondary = { panel(panes.split) })
                                if (focused) FilledTonalIconButton({focus=false},Modifier.align(Alignment.TopEnd).padding(4.dp)) {
                                    Icon(Icons.Outlined.FullscreenExit,tr("Exit focus","الخروج من التركيز"))
                                }
                                }
                                }
                            }
                        }
                    }

                    error?.let {
                        AlertDialog(
                            onDismissRequest = { workspace.error.value = null },
                            title = { Text(stringResource(R.string.error_title)) },
                            text = { Text(errorText(it)) },
                            confirmButton = { TextButton(onClick = { workspace.error.value = null }) { Text(stringResource(R.string.close)) } }
                        )
                    }
                }
            }
        }
    }
}
