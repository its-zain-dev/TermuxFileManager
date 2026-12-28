package dev.itszain.termuxfilemanager.ui

import android.annotation.SuppressLint
import android.webkit.WebResourceRequest
import android.webkit.WebView
import android.webkit.WebViewClient
import androidx.compose.foundation.layout.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.viewinterop.AndroidView
import dev.itszain.termuxfilemanager.AiProvider
import dev.itszain.termuxfilemanager.R

@SuppressLint("SetJavaScriptEnabled")
@Composable
internal fun LiveSite() {
    var input by remember { mutableStateOf("http://127.0.0.1:8080") }
    var address by remember { mutableStateOf("") }
    var refresh by remember { mutableIntStateOf(0) }
    Row {
        OutlinedTextField(input,{input=it},Modifier.weight(1f),singleLine=true,label={Text("URL")})
        TextButton({ address=input.trim(); refresh++ },enabled=AiProvider.isAllowedEndpoint(input.trim())) {
            Text(stringResource(R.string.open))
        }
    }
    if (address.isNotEmpty()) key(refresh) {
        AndroidView(factory={ctx ->
            WebView(ctx).apply {
                settings.allowFileAccess=false
                settings.allowContentAccess=false
                settings.javaScriptEnabled=true
                settings.domStorageEnabled=true
                webViewClient=object : WebViewClient() {
                    @Deprecated("Legacy Android")
                    override fun shouldOverrideUrlLoading(view: WebView?,url:String?)=url==null || !AiProvider.isAllowedEndpoint(url)
                    override fun shouldOverrideUrlLoading(view:WebView,request:WebResourceRequest)=!AiProvider.isAllowedEndpoint(request.url.toString())
                }
                loadUrl(address)
            }
        },modifier=Modifier.fillMaxSize(),onRelease={it.destroy()})
    }
}
