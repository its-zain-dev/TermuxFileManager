package dev.itszain.termuxfilemanager.ui

import androidx.compose.foundation.layout.*
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.unit.dp
import dev.itszain.termuxfilemanager.*
import dev.itszain.termuxfilemanager.R
import kotlinx.coroutines.launch

/** Settings for image generation and conversation compaction. */
@Composable
fun AiExtrasCard(graph: AppGraph) {
    val context = LocalContext.current
    val preferences = AiSecureStore.settings(context)
    val scope = rememberCoroutineScope()
    var images by remember { mutableStateOf(preferences.getBoolean("image_gen_enabled", false)) }
    var endpoint by remember { mutableStateOf(preferences.getString("image_endpoint", "").orEmpty()) }
    var model by remember { mutableStateOf(preferences.getString("image_model", "").orEmpty()) }
    var key by remember { mutableStateOf("") }
    var auto by remember { mutableStateOf(preferences.getBoolean("auto_compact_enabled", true)) }
    var window by remember { mutableStateOf(preferences.getInt("context_window_tokens", 32000).toString()) }
    var status by remember { mutableStateOf("") }

    Card(Modifier.fillMaxWidth()) {
        Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text(stringResource(R.string.at_image), Modifier.weight(1f))
                Switch(images, { images = it })
            }
            if (images) {
                OutlinedTextField(endpoint, { endpoint = it }, label = { Text(stringResource(R.string.image_endpoint)) }, singleLine = true, modifier = Modifier.fillMaxWidth())
                OutlinedTextField(model, { model = it }, label = { Text(stringResource(R.string.image_model)) }, singleLine = true, modifier = Modifier.fillMaxWidth())
                OutlinedTextField(key, { key = it }, label = { Text(stringResource(R.string.image_key)) }, singleLine = true,
                    visualTransformation = PasswordVisualTransformation(), modifier = Modifier.fillMaxWidth())
            }
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text(stringResource(R.string.auto_compact), Modifier.weight(1f))
                Switch(auto, { auto = it })
            }
            OutlinedTextField(window, { window = it }, label = { Text(stringResource(R.string.context_window)) }, singleLine = true,
                keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number), modifier = Modifier.fillMaxWidth())
            Button(onClick = {
                scope.launch {
                    status = runCatching {
                        val size = window.toIntOrNull()
                        require(size != null && size in 4000..2_000_000) { "4000–2000000" }
                        if (key.isNotBlank()) AiSecureStore.saveKey(context, "image", key)
                        graph.settings.set("image_gen_enabled", images)
                        graph.settings.set("image_endpoint", endpoint.trim())
                        graph.settings.set("image_model", model.trim())
                        graph.settings.set("auto_compact_enabled", auto)
                        graph.settings.set("context_window_tokens", size)
                        key = ""
                        "✓"
                    }.getOrElse { it.message.orEmpty() }
                }
            }) { Text(stringResource(R.string.save)) }
            if (status.isNotBlank()) Text(status)
        }
    }
}
