package dev.itszain.termuxfilemanager.ui

import androidx.compose.foundation.*
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.text.input.VisualTransformation
import androidx.compose.ui.unit.*
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import dev.itszain.termuxfilemanager.*
import dev.itszain.termuxfilemanager.data.*
import dev.itszain.termuxfilemanager.features.*
import kotlinx.coroutines.*
import org.json.JSONObject

@Composable
internal fun tr(en: String, ar: String) = if (LocalLayoutDirection.current == LayoutDirection.Rtl) ar else en

@Composable
private fun Field(label: String, value: String, secret: Boolean = false, lines: Int = 1, enabled: Boolean = true, set: (String) -> Unit) {
    OutlinedTextField(value, set, Modifier.fillMaxWidth(), label = { Text(label) },
        singleLine = lines == 1, maxLines = lines, enabled = enabled,
        visualTransformation = if (secret) PasswordVisualTransformation() else VisualTransformation.None,
        keyboardOptions = KeyboardOptions(keyboardType = if (secret) KeyboardType.Password else KeyboardType.Text),
        textStyle = MaterialTheme.typography.bodyMedium.copy(textDirection = androidx.compose.ui.text.style.TextDirection.Ltr))
}

@Composable
internal fun ApprovalEditor(graph: AppGraph, project: String) {
    var open by remember { mutableStateOf(false) }
    val pref = graph.prefs
    var rule by remember(project) { mutableStateOf(if (graph.remote)
        ApprovalPolicy.parse(pref.getString("approval:$project", null) ?: pref.getString("approval:*", null)
            ?: ApprovalPolicy().json().toString()) else ApprovalPolicy.load(graph.context, project)) }
    val labels = mapOf("ask" to tr("Ask every time","اسأل كل مرة"), "smart" to tr("Smart approval","موافقة ذكية"),
        "auto" to tr("Auto approval","موافقة تلقائية"))
    TextButton({ open = true }) {
        Icon(Icons.Outlined.VerifiedUser, null)
        Text("  " + tr("Permissions","الأذونات") + " · " + labels[rule.mode])
    }
    if (!open) return
    var mode by remember { mutableStateOf(rule.mode) }
    var tools by remember { mutableStateOf(rule.tools.joinToString("\n")) }
    var paths by remember { mutableStateOf(rule.roots.joinToString("\n")) }
    var commands by remember { mutableStateOf(rule.commands.joinToString("\n")) }
    var review by remember { mutableStateOf(rule.review.joinToString("\n")) }
    var workers by remember { mutableStateOf(rule.workers) }
    var minutes by remember { mutableStateOf(((rule.expires - System.currentTimeMillis()).coerceAtLeast(0) / 60000).toString()) }
    var steps by remember { mutableStateOf(pref.getInt("steps", 120).toString()) }
    var tokens by remember { mutableStateOf(pref.getInt("tokens", 500000).toString()) }
    var cost by remember { mutableStateOf(pref.getString("cost","0").orEmpty()) }
    var timeout by remember { mutableStateOf(pref.getInt("timeout", 300).toString()) }
    AlertDialog(onDismissRequest = { open = false }, title = { Text(tr("Tool permissions","صلاحيات الأدوات")) },
        text = {
            Column(Modifier.verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Text(if (project == "*") tr("Workspace defaults","إعدادات مساحة العمل") else project)
                labels.forEach { (key, label) ->
                    Row(Modifier.fillMaxWidth().clickable { mode = key }, verticalAlignment = Alignment.CenterVertically) {
                        RadioButton(mode == key, { mode = key })
                        Text(label)
                    }
                }
                Text(tr("Reads inside the project are allowed. List one item per line. Sensitive operations require review.",
                    "تُسمح القراءة داخل المشروع. اكتب كل عنصر في سطر. العمليات الحساسة تتطلب المراجعة."))
                Field(tr("Always review","مراجعة دائمة"), review, lines = 4) { review = it }
                if (mode != "ask") {
                    Field(tr("Allowed tools","الأدوات المسموحة"), tools, lines = 5) { tools = it }
                    Field(tr("Absolute folders · default project","مجلدات مطلقة · الافتراضي هو المشروع"), paths, lines = 4) { paths = it }
                    Text(tr("Builds and tests run project code with your account privileges.",
                        "تشغّل الاختبارات والبناء كود المشروع بصلاحيات حسابك.") + "\n" + ApprovalPolicy.checks.joinToString(" · "),
                        style = MaterialTheme.typography.bodySmall)
                    if (mode == "auto") Field(tr("Additional exact commands","أوامر إضافية مطابقة حرفياً"), commands, lines = 5) { commands = it }
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Checkbox(workers, { workers = it })
                        Text(tr("Include isolated workers","يشمل العمال المعزولين"))
                    }
                    Field(tr("Grant minutes · 0 indefinite","مدة التفويض بالدقائق · 0 دائم"), minutes) { minutes = it }
                }
                if (graph.remote) {
                    Field(tr("Maximum steps","الحد الأقصى للخطوات"), steps) { steps = it }
                    Field(tr("Token budget","ميزانية الرموز"), tokens) { tokens = it }
                    Field(tr("Cost cap · 0 off","سقف التكلفة · 0 معطّل"), cost) { cost = it }
                    Field(tr("Command timeout (seconds)","مهلة الأمر بالثواني"), timeout) { timeout = it }
                }
            }
        },
        confirmButton = {
            TextButton({
                fun lines(s: String) = s.lines().map { it.trim() }.filter { it.isNotEmpty() }.toSet()
                val until = minutes.toLong()
                rule = ApprovalPolicy(mode, lines(tools), lines(paths), lines(review), lines(commands),
                    workers, if (until == 0L) 0 else System.currentTimeMillis() + until * 60000)
                pref.edit().putString("approval:$project", rule.json().toString())
                    .putInt("steps", steps.toInt()).putInt("tokens", tokens.toInt()).putString("cost",cost)
                    .putInt("timeout",timeout.toInt()).apply()
                open = false
            }, enabled = minutes.toLongOrNull() in 0L..525600L && steps.toIntOrNull() in 1..1000 &&
                tokens.toIntOrNull() in 1000..10000000 && timeout.toIntOrNull() in 1..7200 &&
                cost.toDoubleOrNull()?.let { it.isFinite() && it >= 0 } == true) { Text(tr("Save","حفظ")) }
        }, dismissButton = { TextButton({ open = false }) { Text(tr("Cancel","إلغاء")) } })
}

@Composable
internal fun ServerSettings(graph: AppGraph) {
    val store = remember { ServerStore(graph.context) }
    val app = graph.context.applicationContext as? TfmApplication ?: return
    var servers by remember { mutableStateOf(store.all()) }
    var edit by remember { mutableStateOf<ServerProfile?>(null) }
    var remove by remember { mutableStateOf<ServerProfile?>(null) }
    var notice by remember { mutableStateOf("") }
    val scope = rememberCoroutineScope()
    var busy by remember { mutableStateOf(false) }
    fun run(block: suspend () -> String) {
        if (busy) return
        busy = true
        scope.launch {
            try { notice = block() }
            catch (e: CancellationException) { throw e }
            catch (e: Exception) { notice = Secrets.mask(e.message.orEmpty()) }
            finally { busy = false }
        }
    }
    Column(Modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(8.dp)) {
        Text(tr("Workspaces", "مساحات العمل"), style = MaterialTheme.typography.titleLarge)
        TextButton({ run { app.switch(""); "" } }, enabled = graph.remote) {
            Icon(Icons.Outlined.PhoneAndroid, null)
            Text("  " + tr("Local · Termux","محلي · Termux"))
        }
        servers.forEach { profile ->
            val current = graph.workspaceId == profile.id
            Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                Icon(if (current) Icons.Outlined.CheckCircle else Icons.Outlined.Dns, null,
                    tint = if (current) MaterialTheme.colorScheme.primary else LocalContentColor.current)
                Column(Modifier.weight(1f).clickable { run {
                    if (current) {
                        graph.ssh?.close()
                        graph.ssh?.probe().orEmpty()
                    } else { app.switch(profile.id); app.graph.ssh?.probe().orEmpty() }
                } }.padding(8.dp)) {
                    Text(profile.name.ifBlank { profile.host })
                    Text(profile.address, style = MaterialTheme.typography.bodySmall)
                }
                IconButton({ edit = profile }) { Icon(Icons.Outlined.Edit, tr("Edit","تعديل")) }
                if (!current) IconButton({ remove = profile }) { Icon(Icons.Outlined.Delete, tr("Delete","حذف")) }
            }
        }
        OutlinedButton({ edit = ServerProfile() }) { Text(tr("Add SSH server","إضافة سيرفر SSH")) }
        graph.ssh?.let { ssh ->
            val state by ssh.state.collectAsStateWithLifecycle()
            Text(if (state.online) tr("Connected","متصل") + " · ${state.latency} ms" else state.error.ifBlank { tr("Disconnected","غير متصل") })
            AgentSetup(graph)
        }
        if (busy) LinearProgressIndicator(Modifier.fillMaxWidth())
        if (notice.isNotBlank()) Text(notice, style = MaterialTheme.typography.bodySmall)
    }
    remove?.let { server ->
        AlertDialog(onDismissRequest = { remove = null }, title = { Text(tr("Remove connection?","حذف الاتصال؟")) },
            text = { Text(server.address) }, confirmButton = { TextButton({
                run { store.delete(server.id); servers = store.all(); remove = null; "" }
            }) { Text(tr("Remove","حذف")) } })
    }
    edit?.let { server ->
        ServerForm(server, store, { edit = null }) {
            servers = store.all()
            edit = null
            if (server.id == graph.workspaceId) run { app.switch(server.id); "" }
        }
    }
}

@Composable
internal fun AgentSetup(graph: AppGraph, completed: (() -> Unit)? = null) {
    val ssh = graph.ssh ?: return
    val client = remember(graph) { RemoteAgent(graph, ssh.profile.address) }
    var advanced by remember { mutableStateOf(false) }
    var confirm by remember { mutableStateOf("") }
    var root by remember { mutableStateOf("") }
    var model by remember { mutableStateOf("") }
    var endpoint by remember { mutableStateOf("") }
    var key by remember { mutableStateOf("") }
    var folder by remember { mutableStateOf(ssh.profile.directory) }
    var shell by remember { mutableStateOf<Boolean?>(null) }
    var choices by remember { mutableStateOf(emptyList<String>()) }
    var busy by remember { mutableStateOf(false) }
    var notice by remember { mutableStateOf("") }
    var edited by remember { mutableStateOf(false) }
    val scope = rememberCoroutineScope()
    val ready = tr("Agent ready", "الوكيل جاهز")
    val choose = tr("Choose a model, then continue.", "اختر نموذجًا ثم تابع.")
    val online by ssh.state.collectAsStateWithLifecycle()
    LaunchedEffect(client, online.online) {
        if (!online.online || edited || busy) return@LaunchedEffect
        val health = try { client.request(JSONObject().put("op", "health")) }
            catch (e: CancellationException) { throw e }
            catch (_: Exception) { return@LaunchedEffect }
        if (!edited && !busy && health.has("workspace")) {
            root = health.getString("workspace")
            folder = root
            endpoint = health.optString("endpoint")
            model = health.optString("model")
            shell = health.optBoolean("shell")
            if (health.optBoolean("ready")) notice = "$ready · $model"
        }
    }
    suspend fun execute(op: String): String {
        if (op == "setup") ssh.paused = false
        if (op == "stats") {
            val stats = ssh.exec(SERVER_STATS).output
            val count = runCatching {
                val jobs=client.request(JSONObject().put("op","tasks")).getJSONArray("tasks")
                (0 until jobs.length()).count { jobs.getJSONObject(it).optString("status") in setOf("running","waiting") }
            }.getOrNull()
            return if (count==null) stats else stats+"\nTasks · "+count
        }
        if (op == "reconnect") { ssh.close(); return ssh.probe() }
        val request = JSONObject().put("op", op)
        if (op == "setup") {
            request.put("endpoint", endpoint.trim()).put("model", model.trim()).put("workspace", folder.trim())
            if (key.isNotBlank()) request.put("api_key", key.trim())
            shell?.let { request.put("shell", it) }
        }
        val result = client.request(request)
        result.optJSONArray("models")?.let { models ->
            choices = List(models.length()) { models.getString(it) }
            return choose
        }
        if (result.has("workspace")) {
            root = result.getString("workspace")
            folder = root
            model = result.optString("model")
            shell = result.optBoolean("shell")
            graph.prefs.edit().putString("project_root", root).apply()
        }
        if (op == "setup" && result.optBoolean("ready")) {
            key = ""
            choices = emptyList()
            completed?.invoke()
        }
        return result.optString("log", result.optString("reason",
            if (result.optBoolean("ready")) "$ready · $model · $root" else "○ $model $root"))
    }
    fun manage(op: String) {
        if (busy) return
        edited = true
        busy = true
        notice = ""
        scope.launch {
            try { notice = execute(op) }
            catch (e: CancellationException) { throw e }
            catch (e: Exception) { notice = Secrets.mask(e.message.orEmpty()) }
            finally { busy = false }
        }
    }
    Column(Modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(8.dp)) {
        Text(tr("Background agent", "وكيل الخلفية") + " · " + ssh.profile.host,
            style = MaterialTheme.typography.titleMedium)
        Field(tr("Provider URL", "رابط المزوّد"), endpoint, enabled = !busy) {
            edited = true
            endpoint = it
            choices = emptyList()
            notice = ""
        }
        Field(tr("API key (optional)", "مفتاح API (اختياري)"), key, secret = true, enabled = !busy) {
            edited = true
            key = it
            choices = emptyList()
        }
        Text(tr("Stored on the server. Leave blank to keep its current key.",
            "يُحفظ المفتاح على السيرفر. اتركه فارغًا للاحتفاظ بالمفتاح الحالي."), style = MaterialTheme.typography.bodySmall)
        Field(tr("Model (blank for auto-detect)", "النموذج (فارغ للكشف التلقائي)"), model, enabled = !busy) {
            edited = true
            model = it
        }
        if (choices.isNotEmpty()) ChoiceMenu(model.ifBlank { choose }, choices, { it }, { model = it }, Modifier.fillMaxWidth())
        val project = folder.trim().takeUnless { it.isNullOrBlank() || it == "~" || it == "~/" } ?: "~/project"
        Text(tr("Project", "المشروع") + " · " + project, style = MaterialTheme.typography.bodySmall)
        Button({ manage("setup") }, Modifier.fillMaxWidth(), enabled = !busy && endpoint.isNotBlank()) {
            Text(tr("Install and start", "تثبيت وتشغيل"))
        }
        if (busy) LinearProgressIndicator(Modifier.fillMaxWidth())
        if (notice.isNotBlank()) Text(notice, style = MaterialTheme.typography.bodySmall)
        TextButton({ advanced = !advanced }) {
            Text(tr("Advanced", "إعدادات متقدمة"))
            Icon(if (advanced) Icons.Outlined.ExpandLess else Icons.Outlined.ExpandMore, null)
        }
        if (advanced) {
            Field(tr("Project folder", "مجلد المشروع"), folder, enabled = !busy) { edited = true; folder = it }
            Row(verticalAlignment = Alignment.CenterVertically) {
                Checkbox(shell == true, { edited = true; shell = it }, enabled = !busy)
                Text(tr("Allow shell with the selected approval policy", "إتاحة الطرفية وفق سياسة الموافقة المحددة"))
            }
            val ops = mapOf("reconnect" to tr("Reconnect","إعادة الاتصال"),"stats" to tr("Resources","الموارد"),
                "install" to tr("Install / update","تثبيت أو تحديث"),"health" to tr("Health","فحص"),
                "enable" to tr("Start","تشغيل"),"disable" to tr("Stop","إيقاف"),"restart" to tr("Restart","إعادة التشغيل"),
                "logs" to tr("Logs","السجل"),"uninstall" to tr("Uninstall","إزالة الخدمة"))
            ops.entries.chunked(2).forEach { pair ->
                Row(Modifier.fillMaxWidth()) {
                    for ((op, label) in pair) TextButton({
                        if (op in setOf("install","uninstall","disable","restart")) confirm = op else manage(op)
                    }, Modifier.weight(1f), enabled = !busy) { Text(label) }
                }
            }
            if (confirm.isNotEmpty()) AlertDialog(onDismissRequest = { confirm="" },
                title = { Text(ops.getValue(confirm)) },
                text = { Text(if (confirm=="install") "~/.tfm-agent/remote_agent.py · SQLite · SSH"
                    else tr("Running jobs will stop. History and configuration are retained.","ستتوقف المهام الجارية مع الاحتفاظ بالسجل والإعدادات.")) },
                confirmButton = { TextButton({ manage(confirm); confirm = "" }) { Text(tr("Confirm","تأكيد")) } },
                dismissButton = { TextButton({ confirm = "" }) { Text(tr("Cancel","إلغاء")) } })
            if (root.isNotBlank()) ApprovalEditor(graph, root)
            ApprovalEditor(graph, "*")
        }
    }
}

@Composable
private fun ServerForm(initial: ServerProfile, store: ServerStore, close: () -> Unit, saved: () -> Unit) {
    val scope = rememberCoroutineScope()
    var server by remember { mutableStateOf(initial) }
    var command by remember { mutableStateOf("") }
    var port by remember { mutableStateOf(initial.port.toString()) }
    var password by remember { mutableStateOf("") }
    var key by remember { mutableStateOf("") }
    var pass by remember { mutableStateOf("") }
    var fingerprint by remember { mutableStateOf("") }
    var notice by remember { mutableStateOf("") }
    var busy by remember { mutableStateOf(false) }
    var saveAfterTrust by remember { mutableStateOf(false) }
    fun test(save: Boolean) {
        if (busy) return
        val profile = server.copy(port = port.toIntOrNull() ?: 0)
        val auth = JSONObject().put("key",key).put("password",password).put("passphrase",pass)
        busy = true
        scope.launch {
            try {
                profile.validate()
                val same = initial.address == profile.address
                val pinned = profile.copy(fingerprint = if (same && initial.fingerprint.isNotEmpty()) initial.fingerprint else profile.fingerprint)
                val credentials = if (same && initial.fingerprint.isNotEmpty() && password.isEmpty() && key.isBlank())
                    withContext(Dispatchers.IO) { store.credentials(initial.id) } else auth
                require(credentials.optString("password").isNotEmpty() || credentials.optString("key").isNotBlank()) { "Password / SSH key" }
                val ssh = SshConnection(pinned) { credentials }
                try {
                    notice = ssh.probe() + " · ${ssh.state.value.latency} ms"
                    if (save) {
                        withContext(Dispatchers.IO) { store.save(pinned, credentials) }
                        saved()
                    }
                } finally { withContext(NonCancellable) { ssh.close() } }
            } catch (e: VerifyHost) { fingerprint = e.fingerprint; saveAfterTrust = save }
            catch (e: Exception) { notice = Secrets.mask(e.message.orEmpty()) }
            finally { busy = false }
        }
    }
    AlertDialog(onDismissRequest = close, title = { Text("SSH") }, text = {
        Column(Modifier.verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Field("ssh user@host -p 22", command) {
                command = it
                runCatching { ServerProfile.parse(it) }.onSuccess { parsed ->
                    server = server.copy(host=parsed.host, user=parsed.user, fingerprint="")
                    port = parsed.port.toString()
                }
            }
            Field(tr("Server name","اسم السيرفر"), server.name) { server = server.copy(name=it) }
            Field("Host / IP", server.host) { server = server.copy(host=it.trim(),fingerprint="") }
            Field(tr("Port","المنفذ"), port) { port=it; server = server.copy(fingerprint="") }
            Field(tr("User","المستخدم"), server.user) { server = server.copy(user=it.trim(),fingerprint="") }
            Field(tr("Password","كلمة المرور"),password,true) { password=it }
            Field(tr("SSH private key","مفتاح SSH الخاص"),key,true,3) { key=it }
            Field(tr("Key passphrase","عبارة مرور المفتاح"),pass,true) { pass=it }
            Field(tr("Working directory","مجلد العمل"),server.directory) { server=server.copy(directory=it) }
            Row(verticalAlignment = Alignment.CenterVertically) {
                Checkbox(server.autoConnect, { server=server.copy(autoConnect=it) })
                Text(tr("Auto connect", "اتصال تلقائي"))
            }
            if (notice.isNotBlank()) Text(notice)
            if (busy) LinearProgressIndicator()
            TextButton({ test(false) }, enabled=!busy) { Text(tr("Test connection","اختبار الاتصال")) }
        }
    }, confirmButton = { TextButton({ test(true) }, enabled=!busy) { Text(tr("Save","حفظ")) } },
        dismissButton = { TextButton(close) { Text(tr("Cancel","إلغاء")) } })
    if (fingerprint.isNotEmpty()) AlertDialog(onDismissRequest = { fingerprint="" },
        title = { Text(tr("Verify host key before signing in","تحقق من بصمة السيرفر قبل تسجيل الدخول")) },
        text = { Text(server.host + "\n" + fingerprint) },
        confirmButton = { TextButton({ server=server.copy(fingerprint=fingerprint); fingerprint=""; test(saveAfterTrust) }) {
            Text(tr("Trust verified key","أثق بالبصمة بعد التحقق"))
        } }, dismissButton = { TextButton({ fingerprint="" }) { Text(tr("Cancel","إلغاء")) } })
}

private val SERVER_STATS = """
    uname -sr
    cat /etc/os-release | head -2
    uptime
    free -h
    df -h /
    cat /proc/net/dev
    ps -eo pid,pcpu,pmem,comm --sort=-pcpu | head -12
    top -bn2 -d0.3 | grep -i 'cpu(s)' | tail -1
""".trimIndent()
