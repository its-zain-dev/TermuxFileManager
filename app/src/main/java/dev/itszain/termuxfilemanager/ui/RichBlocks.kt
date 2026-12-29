package dev.itszain.termuxfilemanager.ui

import android.annotation.SuppressLint
import android.graphics.*
import android.util.Base64
import android.webkit.*
import androidx.compose.foundation.*
import androidx.compose.foundation.layout.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.unit.dp
import androidx.compose.ui.viewinterop.AndroidView
import org.json.JSONObject
import ru.noties.jlatexmath.JLatexMathDrawable
import kotlin.math.abs

internal sealed interface RichBlock {
    data class Chart(val type: String, val labels: List<String>, val values: List<Float>, val x: List<Float>) : RichBlock
    data class Artifact(val type: String, val title: String, val items: List<String>) : RichBlock
    data class Diagram(val source: String) : RichBlock
    data class Math(val formula: String) : RichBlock

    companion object {
        fun parse(lang: String, data: String): RichBlock? = runCatching {
            require(data.length in 1..32768)
            when (lang) {
                "mermaid" -> {
                    require(data.trimStart().takeWhile { !it.isWhitespace() } in setOf("flowchart","graph","sequenceDiagram",
                        "architecture-beta","mindmap","stateDiagram","stateDiagram-v2","gantt","classDiagram","block-beta"))
                    require(data.length <= 12000 && data.lines().size <= 150 && data.none { it == '<' || it == '\u0000' })
                    require(!data.contains("%%{") && !data.contains("click ",true) && !data.contains("javascript:",true))
                    Diagram(data)
                }
                "latex","math" -> {
                    require(data.length <= 1500 && data.count { it=='{' } <= 100)
                    require(listOf("input","include","def","newcommand","renewcommand","href","url","loop","write","resizebox","rule","scalebox")
                        .none { data.contains("\\"+it,true) })
                    Math(data)
                }
                "chart","artifact" -> {
                    val obj = JSONObject(data)
                    val type = obj.getString("type")
                    fun strings(key: String): List<String> {
                        val array = obj.getJSONArray(key)
                        require(array.length() in 1..128)
                        return List(array.length()) { (array.get(it) as String).also { part -> require(part.length <= 300) } }
                    }
                    if (lang=="artifact") {
                        require(type in setOf("info","stats","tasks","tests","search","tree","files","diff"))
                        Artifact(type,obj.optString("title").take(100),strings("items"))
                    } else {
                        require(type in setOf("bar","line","area","pie","scatter","progress"))
                        val labels = strings("labels")
                        fun numbers(key: String): List<Float> {
                            val numbers = obj.getJSONArray(key)
                            require(numbers.length()==labels.size)
                            return List(numbers.length()) { (numbers.get(it) as Number).toFloat().also { v ->
                                require(v.isFinite() && abs(v) < 1e15f)
                            } }
                        }
                        val values = numbers("values")
                        if (type=="pie") require(values.all { it>=0 } && values.sum()>0)
                        if (type=="progress") require(values.all { it in 0f..100f })
                        Chart(type,labels,values,if (obj.has("x")) numbers("x") else labels.indices.map(Int::toFloat))
                    }
                }
                else -> null
            }
        }.getOrNull()
    }
}

@Composable
internal fun RichView(block: RichBlock) {
    val colors = MaterialTheme.colorScheme
    when (block) {
        is RichBlock.Chart -> Chart(block)
        is RichBlock.Artifact -> {
            Text(block.title,style=MaterialTheme.typography.titleMedium)
            if (block.type=="diff") TfmDiffView(block.items.joinToString("\n"))
            else for (line in block.items) {
                Row(Modifier.fillMaxWidth()) {
                    if (block.type=="tasks") {
                        var checked by remember(line) { mutableStateOf(line.startsWith("[x]")) }
                        Checkbox(checked, {checked=it})
                    }
                    Text(line.removePrefix("[x]").removePrefix("[ ]"), Modifier.padding(6.dp),
                        style=if (block.type=="stats") MaterialTheme.typography.titleLarge else MaterialTheme.typography.bodyMedium,
                        fontFamily=if (block.type=="tree") androidx.compose.ui.text.font.FontFamily.Monospace else null)
                }
            }
        }
        is RichBlock.Math -> {
            val drawable = remember(block,colors) { runCatching {
                JLatexMathDrawable.Builder(block.formula).textSize(44f).color(colors.onSurface.toArgb()).build()
            }.getOrNull() }
            if (drawable==null) Text(block.formula)
            else Row(Modifier.horizontalScroll(rememberScrollState())) {
                AndroidView(factory={android.widget.ImageView(it)},update={it.setImageDrawable(drawable)})
            }
        }
        is RichBlock.Diagram -> Diagram(block.source)
    }
}

@Composable
private fun Chart(chart: RichBlock.Chart) {
    val cs = MaterialTheme.colorScheme
    val palette = listOf(cs.primary,cs.secondary,LocalTfmColors.current.warning,cs.tertiary,LocalTfmColors.current.info)
    val values = chart.values
    if (chart.type != "progress") Canvas(Modifier.fillMaxWidth().height(190.dp).padding(8.dp)) {
        val low = minOf(0f,values.min())
        val high = maxOf(0f,values.max())
        val xMin = chart.x.min()
        val rangeX = (chart.x.max()-xMin).takeIf { it>0 } ?: 1f
        val rangeY = (high-low).takeIf { it>0 } ?: 1f
        val baseline = high/rangeY * size.height
        val step = size.width/values.size
        val points = values.mapIndexed { i,v ->
            val x = if (chart.type=="scatter") (chart.x[i]-xMin)/rangeX*size.width else (i+.5f)*step
            Offset(x,(high-v)/rangeY*size.height)
        }
        if (chart.type=="pie") {
            var start = -90f
            val d = size.minDimension
            values.forEachIndexed { i,v ->
                val angle = v/values.sum()*360
                drawArc(palette[i%palette.size],start,angle,true,Offset((size.width-d)/2,0f),Size(d,d))
                start+=angle
            }
            drawCircle(cs.surface,d*.26f)
        } else {
            drawLine(cs.outline,Offset(0f,baseline),Offset(size.width,baseline))
            if (chart.type=="area") drawPath(Path().apply {
                moveTo(points.first().x,baseline)
                points.forEach { lineTo(it.x,it.y) }
                lineTo(points.last().x,baseline)
                close()
            },cs.primary.copy(alpha=.18f))
            points.forEachIndexed { i,p ->
                if (chart.type=="bar") drawRect(cs.primary,Offset(p.x-step*.36f,minOf(p.y,baseline)),Size(step*.72f,abs(p.y-baseline)))
                else {
                    if (i>0 && chart.type!="scatter") drawLine(cs.primary,points[i-1],p,2.dp.toPx())
                    drawCircle(cs.primary,3.dp.toPx(),p)
                }
            }
        }
    }
    Column(Modifier.heightIn(max=180.dp).verticalScroll(rememberScrollState())) {
        chart.labels.forEachIndexed { i,label ->
            Row(Modifier.padding(vertical=4.dp)) {
                if (chart.type=="pie") Text("●  ", color=palette[i%palette.size])
                Text(label,Modifier.weight(1f))
                Text(values[i].toString() + if (chart.type=="progress") "%" else "")
            }
            if (chart.type=="progress") LinearProgressIndicator({values[i]/100},Modifier.fillMaxWidth())
        }
    }
}

/** Only the packaged renderer runs. Diagram bytes are data, with no network, navigation,
 * file access, JS bridge or user-configurable Mermaid directives. */
@SuppressLint("SetJavaScriptEnabled")
@Composable
private fun Diagram(source: String) {
    var preview by remember(source) { mutableStateOf<Bitmap?>(null) }
    var full by remember { mutableStateOf(false) }
    var failure by remember(source) { mutableStateOf("") }
    val dark = LocalTfmColors.current.isDark
    val bitmap = preview
    if (failure.isNotEmpty()) { Text(failure); CodeText(source,copy=true); return }
    if (bitmap != null) {
        Image(bitmap.asImageBitmap(),tr("Diagram","مخطط"),Modifier.fillMaxWidth().heightIn(max=340.dp).clickable { full=true })
        if (full) ImageViewer(bitmap,"Diagram",{full=false}) { failure=it }
        return
    }
    val invalid = tr("Diagram unavailable","تعذّر عرض المخطط")
    key(source,dark) {
        AndroidView(modifier=Modifier.fillMaxWidth().height(240.dp),factory = { context ->
            val payload = Base64.encodeToString(source.toByteArray(),Base64.NO_WRAP)
            val theme = if (dark) "dark" else "default"
            WebView(context).apply {
                settings.apply {
                    javaScriptEnabled=true
                    allowContentAccess=false
                    allowFileAccess=false
                    blockNetworkLoads=true
                    domStorageEnabled=false
                }
                webViewClient=object : WebViewClient() {
                    override fun shouldOverrideUrlLoading(view: WebView?, request: WebResourceRequest?) = true
                    override fun shouldInterceptRequest(view: WebView?, request: WebResourceRequest): WebResourceResponse {
                        val stream = if (request.url.toString()=="https://diagram.invalid/mermaid.js")
                            context.assets.open("diagram/mermaid.min.js") else "".byteInputStream()
                        return WebResourceResponse("application/javascript","UTF-8",stream)
                    }
                }
                webChromeClient=object : WebChromeClient() {
                    override fun onReceivedTitle(view: WebView, title: String?) {
                        if (title=="failed") failure=invalid
                        if (title=="ready") view.evaluateJavascript("document.querySelector('canvas').toDataURL().split(',')[1]") { raw ->
                            val bytes=runCatching { Base64.decode(raw.trim('"'),Base64.DEFAULT) }.getOrNull()
                            preview=bytes?.let { BitmapFactory.decodeByteArray(it,0,it.size) }
                            if (preview==null) failure=invalid
                        }
                    }
                }
                loadDataWithBaseURL("https://diagram.invalid/", """
                    <meta http-equiv="Content-Security-Policy" content="default-src 'none'; script-src 'self' 'nonce-local'; style-src 'unsafe-inline'; img-src data:">
                    <canvas></canvas><script src="/mermaid.js"></script><script nonce="local">
                    (async function(){
                        try {
                            mermaid.initialize({startOnLoad:false,securityLevel:'strict',theme:'$theme',
                                htmlLabels:false,flowchart:{htmlLabels:false},maxEdges:150,maxTextSize:12000});
                            const data=new TextDecoder().decode(Uint8Array.from(atob('$payload'), c=>c.charCodeAt(0)));
                            const {svg}=await mermaid.render('figure',data);
                            const img=new Image();
                            img.onload=()=>{
                                const canvas=document.querySelector('canvas');
                                const scale=1800/Math.max(1,img.width,img.height);
                                canvas.width=img.width*scale; canvas.height=img.height*scale;
                                canvas.getContext('2d').drawImage(img,0,0,canvas.width,canvas.height);
                                document.title='ready';
                            };
                            img.onerror=()=>document.title='failed';
                            img.src='data:image/svg+xml;charset=utf-8,'+encodeURIComponent(svg);
                        } catch(e){document.title='failed'}
                    })();
                    </script>
                """.trimIndent(),"text/html","UTF-8",null)
            }
        },onRelease={it.destroy()})
    }
}
