package dev.itszain.termuxfilemanager.features

import android.annotation.SuppressLint
import android.content.Context
import android.webkit.*
import dev.itszain.termuxfilemanager.AiSecureStore
import kotlinx.coroutines.*
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import org.json.JSONObject
import org.json.JSONTokener

internal class AgentBrowser {
    private val lock = Mutex()
    @Volatile private var owner = ""
    private var page: WebView? = null

    suspend fun close(chat: String) {
        if (owner != chat) return
        withContext(Dispatchers.Main) {
            lock.withLock {
                if (owner == chat) {
                    page?.destroy()
                    page = null
                    owner = ""
                }
            }
        }
    }

    @SuppressLint("SetJavaScriptEnabled")
    suspend fun execute(context: Context, chat: String, action: AgentAction): String = withContext(Dispatchers.Main) {
        lock.withLock {
            check(AiSecureStore.settings(context).getString("agent_browser", "off") == "device")
            check(owner.isEmpty() || owner == chat) { "Browser in use by another conversation" }
            val view = page ?: WebView(context.applicationContext).apply {
                settings.allowFileAccess = false
                settings.allowContentAccess = false
                settings.javaScriptEnabled = true
                settings.mixedContentMode = WebSettings.MIXED_CONTENT_NEVER_ALLOW
                settings.cacheMode = WebSettings.LOAD_NO_CACHE
                layout(0, 0, 1080, 1600)
                owner = chat
                page = this
            }
            val op = action.value("operation")
            val url = action.value("url")
            if (op == "open") {
                require(android.net.Uri.parse(url).let { it.scheme == "https" && it.host != null && it.userInfo == null })
                val ready = CompletableDeferred<Unit>()
                view.webViewClient = object : WebViewClient() {
                    override fun shouldOverrideUrlLoading(view: WebView, request: WebResourceRequest) =
                        request.url.scheme != "https"
                    override fun onPageFinished(view: WebView, url: String) { ready.complete(Unit) }
                    override fun onReceivedError(view: WebView, request: WebResourceRequest, error: WebResourceError) {
                        if (request.isForMainFrame) ready.completeExceptionally(IllegalStateException(error.description.toString()))
                    }
                }
                view.loadUrl(url)
                withTimeout(25000) { ready.await() }
            }
            check(view.url?.startsWith("https://") == true) { "Open an HTTPS page first" }
            val controls = "Array.from(document.querySelectorAll('a,button,input,textarea,select,[role=button]')).slice(0,100)"
            suspend fun js(script: String): String {
                val result = CompletableDeferred<String>()
                view.evaluateJavascript(script) { result.complete(it ?: "null") }
                return withTimeout(8000) { result.await() }
            }
            when (op) {
                "open", "inspect" -> Unit
                "scroll" -> js("window.scrollBy(0,window.innerHeight*0.8)")
                "click", "fill" -> {
                    val index = action.value("selector").toInt()
                    val value = JSONObject.quote(action.value("text"))
                    val command = if (op == "click") "e.click()" else """
                        if (!['INPUT','TEXTAREA'].includes(e.tagName) || ['password','file'].includes(e.type)) return false;
                        e.value=$value; e.dispatchEvent(new Event('input',{bubbles:true})); e.dispatchEvent(new Event('change',{bubbles:true}))
                    """
                    check(js("(()=>{const e=$controls[$index]; if(!e)return false; $command; return true})()") == "true")
                    delay(800)
                }
                else -> error("Unknown browser operation")
            }
            val snapshot = js("""JSON.stringify({url:location.href, title:document.title,
                text:document.body.innerText.slice(0,9000),
                controls:$controls.map((e,i)=>[i,e.tagName,(e.innerText||e.placeholder||e.getAttribute('aria-label')||'').slice(0,80)])})""")
            JSONTokener(snapshot).nextValue().toString()
        }
    }
}
