package dev.itszain.termuxfilemanager.ui

import android.content.Intent
import android.graphics.Bitmap
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.*
import androidx.compose.foundation.gestures.detectTransformGestures
import androidx.compose.foundation.layout.*
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import androidx.core.content.FileProvider
import androidx.core.graphics.drawable.toBitmap
import coil.compose.SubcomposeAsyncImage
import coil.request.ImageRequest
import dev.itszain.termuxfilemanager.graph
import kotlinx.coroutines.*
import okhttp3.HttpUrl.Companion.toHttpUrlOrNull
import okhttp3.OkHttpClient
import okhttp3.Request
import java.io.File
import java.net.InetAddress

private val pictures = OkHttpClient.Builder().followRedirects(false).dns(object : okhttp3.Dns {
    override fun lookup(hostname: String) = InetAddress.getAllByName(hostname).filter {
        !it.isAnyLocalAddress && !it.isLoopbackAddress && !it.isLinkLocalAddress && !it.isSiteLocalAddress &&
            !it.isMulticastAddress && (it.address.size != 16 || it.address[0].toInt() and 254 != 252)
    }.also { require(it.isNotEmpty()) }
}).build()

@Composable
internal fun ChatImage(source: String, label: String, trusted: Boolean = false) {
    val context = LocalContext.current
    val url = source.toHttpUrlOrNull()
    val scope = rememberCoroutineScope()
    var allow by remember(source, trusted) { mutableStateOf(trusted) }
    var preview by remember(source) { mutableStateOf<Bitmap?>(null) }
    var full by remember { mutableStateOf(false) }
    var error by remember(source, trusted) { mutableStateOf(false) }
    if (!allow) {
        if (url == null && !source.startsWith('/') && !source.startsWith("~/")) return
        OutlinedButton({ allow = true }) {
            Icon(Icons.Outlined.Image, null)
            Text(tr("Load image","تحميل الصورة") + " · " + (url?.host ?: source))
        }
        return
    }
    var data by remember(source, trusted) { mutableStateOf<Any?>(null) }
    LaunchedEffect(source, trusted) {
        data = withContext(Dispatchers.IO) {
            try {
                when {
                    trusted -> File(source).canonicalFile.also {
                        require(it.path.startsWith(context.filesDir.canonicalPath + "/") || it.path.startsWith(context.cacheDir.canonicalPath + "/"))
                    }
                    url != null -> {
                        require(url.isHttps && url.username.isEmpty() && url.password.isEmpty())
                        pictures.newCall(Request.Builder().url(url).build()).execute().use {
                            require(it.isSuccessful)
                            val stream = requireNotNull(it.body).source()
                            require(!stream.request(8L * 1024 * 1024 + 1))
                            stream.readByteArray()
                        }
                    }
                    else -> android.util.Base64.decode(context.graph().files.readBase64(source).base64,android.util.Base64.DEFAULT)
                }
            } catch (e: CancellationException) { throw e }
            catch (_: Exception) { null }
        }
        error = data == null
    }
    if (error) Text(tr("Image unavailable","تعذّر تحميل الصورة"),color=MaterialTheme.colorScheme.error)
    else if (data == null) CircularProgressIndicator(Modifier.size(24.dp))
    else SubcomposeAsyncImage(
        model = remember(data) { ImageRequest.Builder(context).data(data).allowHardware(false).size(1600,1600).build() },
        contentDescription = label, modifier = Modifier.fillMaxWidth().heightIn(min=64.dp,max=280.dp).clickable { full = true },
        loading = { CircularProgressIndicator(Modifier.size(24.dp)) },
        onSuccess = { preview = it.result.drawable.toBitmap() },
        onError = { error = true }
    )
    if (full) preview?.let { bitmap ->
        ImageViewer(bitmap,label, { full=false }) { message ->
            scope.launch { android.widget.Toast.makeText(context,message,android.widget.Toast.LENGTH_SHORT).show() }
        }
    }
}

@Composable
internal fun ImageViewer(bitmap: Bitmap, label: String, close: () -> Unit, failure: (String) -> Unit) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    var zoom by remember { mutableFloatStateOf(1f) }
    var offset by remember { mutableStateOf(Offset.Zero) }
    val save = rememberLauncherForActivityResult(ActivityResultContracts.CreateDocument("image/png")) { uri ->
        if (uri != null) scope.launch {
            try {
                withContext(Dispatchers.IO) {
                    context.contentResolver.openOutputStream(uri)!!.use { check(bitmap.compress(Bitmap.CompressFormat.PNG,100,it)) }
                }
            } catch (e: Exception) { failure(e.message.orEmpty()) }
        }
    }
    Dialog(close, properties=DialogProperties(usePlatformDefaultWidth=false)) {
        Surface(Modifier.fillMaxSize()) {
            Box(Modifier.fillMaxSize(),contentAlignment=Alignment.Center) {
                Image(bitmap.asImageBitmap(),label,Modifier.fillMaxSize().pointerInput(bitmap) {
                    detectTransformGestures { _, pan, change, _ ->
                        zoom = (zoom * change).coerceIn(1f,8f)
                        offset = if (zoom == 1f) Offset.Zero else offset + pan
                    }
                }.graphicsLayer { scaleX=zoom; scaleY=zoom; translationX=offset.x; translationY=offset.y })
                Row(Modifier.align(Alignment.TopEnd).background(MaterialTheme.colorScheme.surface)) {
                    IconButton({ save.launch("CodeSkiff.png") }) { Icon(Icons.Outlined.Save,tr("Save PNG","حفظ PNG")) }
                    IconButton({
                        scope.launch {
                            try {
                                val file = withContext(Dispatchers.IO) {
                                    val dir = File(context.cacheDir,"shared-chat").apply { mkdirs() }
                                    File.createTempFile("image-",".png",dir).also { f ->
                                        f.outputStream().use { check(bitmap.compress(Bitmap.CompressFormat.PNG,100,it)) }
                                    }
                                }
                                val uri = FileProvider.getUriForFile(context,context.packageName+".chatfiles",file)
                                context.startActivity(Intent.createChooser(Intent(Intent.ACTION_SEND).setType("image/png")
                                    .putExtra(Intent.EXTRA_STREAM,uri).addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION),label))
                            } catch (e: Exception) { failure(e.message.orEmpty()) }
                        }
                    }) { Icon(Icons.Outlined.Share,tr("Share","مشاركة")) }
                    IconButton(close) { Icon(Icons.Outlined.Close,tr("Close","إغلاق")) }
                }
            }
        }
    }
}
