package dev.itszain.termuxfilemanager.ui

import android.annotation.SuppressLint
import android.content.Intent
import android.net.Uri
import android.content.MutableContextWrapper
import android.graphics.Color
import android.os.Handler
import android.os.Looper
import android.util.Base64
import android.view.ViewGroup
import android.view.inputmethod.InputMethodManager
import android.webkit.*
import android.widget.FrameLayout
import androidx.compose.runtime.Composable
import androidx.compose.runtime.key
import androidx.compose.ui.Modifier
import androidx.compose.ui.viewinterop.AndroidView
import dev.itszain.termuxfilemanager.AppGraph
import dev.itszain.termuxfilemanager.data.RemoteTerminal
import kotlinx.coroutines.*
import org.json.JSONObject
import org.json.JSONTokener

private const val ORIGIN = "https://terminal.invalid/"
private val assets = setOf("index.html", "xterm.css", "xterm.js", "terminal.js")

/** Keep the emulator and PTY together across tab changes, without retaining an Activity. */
@SuppressLint("SetJavaScriptEnabled")
class SshConsole(graph: AppGraph, id: String) {
    private val app = graph.context.applicationContext
    private val wrapper = MutableContextWrapper(app)
    private val ready = CompletableDeferred<Unit>()
    @Volatile private var written: CompletableDeferred<Unit>? = null
    val terminal = RemoteTerminal(requireNotNull(graph.ssh), graph.scope, id, ::render)
    private val view = WebView(wrapper).apply {
        setBackgroundColor(Color.rgb(16, 18, 21))
        settings.apply {
            allowFileAccess = false
            allowContentAccess = false
            blockNetworkLoads = true
            javaScriptEnabled = true
        }
        webViewClient = object : WebViewClient() {
            override fun shouldOverrideUrlLoading(view: WebView, request: WebResourceRequest) = true
            @Deprecated("API 23")
            override fun shouldOverrideUrlLoading(view: WebView, url: String) = true
            override fun shouldInterceptRequest(view: WebView, request: WebResourceRequest): WebResourceResponse {
                val url = request.url.toString()
                val file = url.removePrefix(ORIGIN)
                if (!url.startsWith(ORIGIN) || file !in assets) return WebResourceResponse("text/plain", "UTF-8", null)
                val mime = when (file.substringAfterLast('.')) {
                    "js" -> "application/javascript"
                    "css" -> "text/css"
                    else -> "text/html"
                }
                return WebResourceResponse(mime, "UTF-8", app.assets.open("terminal/$file"))
            }
        }
        addJavascriptInterface(Bridge(), "Host")
        loadUrl(ORIGIN + "index.html")
    }

    private inner class Bridge {
        @JavascriptInterface fun openLink(url: String) {
            val uri = Uri.parse(url)
            if (uri.scheme !in setOf("http", "https") || uri.host.isNullOrBlank() || uri.userInfo != null) return
            Handler(Looper.getMainLooper()).post {
                try {
                    app.startActivity(Intent(Intent.ACTION_VIEW, uri).addCategory(Intent.CATEGORY_BROWSABLE)
                        .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
                } catch (_: android.content.ActivityNotFoundException) {
                    terminal.failure.value = "No browser available"
                }
            }
        }
        @JavascriptInterface fun input(text: String) = terminal.send(text)
        @JavascriptInterface fun binary(data: String) = terminal.send(Base64.decode(data, Base64.DEFAULT))
        @JavascriptInterface fun resize(cols: Int, rows: Int) = terminal.resize(cols, rows)
        @JavascriptInterface fun ready() { ready.complete(Unit) }
        @JavascriptInterface fun written() { written?.complete(Unit) }
    }

    // Await parsing before reading the next chunk. Large output cannot flood the WebView queue.
    private suspend fun render(bytes: ByteArray) {
        val data = Base64.encodeToString(bytes, Base64.NO_WRAP)
        val ack = CompletableDeferred<Unit>()
        written = ack
        withContext(Dispatchers.Main) { view.evaluateJavascript("render('$data')", null) }
        ack.await()
    }

    suspend fun start(directory: String, command: String? = null, keepShell: Boolean = true) {
        if (withTimeoutOrNull(15000) { ready.await() } == null) {
            terminal.failure.value = "Unable to load xterm.js. Update Android System WebView."
            return
        }
        terminal.start(directory, command, keepShell)
    }

    fun copyMode(enabled: Boolean) {
        view.evaluateJavascript(if (enabled) "showCopyMode()" else "hideCopyMode()", null)
    }

    fun keyboard() {
        view.requestFocus()
        view.evaluateJavascript("term.focus()") {
            app.getSystemService(InputMethodManager::class.java).showSoftInput(view, InputMethodManager.SHOW_IMPLICIT)
        }
    }

    fun keyPress(name: String) = view.evaluateJavascript("key(${JSONObject.quote(name)})", null)
    fun paste(text: String) = view.evaluateJavascript("term.paste(${JSONObject.quote(text)})", null)
    fun snapshot(consume: (String) -> Unit, copyPanel: Boolean = false) {
        val script = if (copyPanel) "document.getElementById('copy').textContent" else "visibleText()"
        view.evaluateJavascript(script) { data ->
            (JSONTokener(data).nextValue() as? String)?.takeIf(String::isNotBlank)?.let(consume)
        }
    }

    @Composable
    fun Display(modifier: Modifier) {
        key(this) {
            AndroidView(modifier = modifier, factory = { context ->
                wrapper.baseContext = context
                (view.parent as? ViewGroup)?.removeView(view)
                FrameLayout(context).apply { addView(view, -1, -1) }
            }, onRelease = { container ->
                if (view.parent === container) {
                    container.removeView(view)
                    wrapper.baseContext = app
                }
            })
        }
    }

    fun close() {
        terminal.close()
        Handler(Looper.getMainLooper()).post {
            (view.parent as? ViewGroup)?.removeView(view)
            view.destroy()
        }
    }
}
