package com.example.gsyvideoplayer.compose.host

import android.net.Uri
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import com.example.gsyvideoplayer.R

@Composable
internal fun FeedSettings(options: FeedOptions, dismiss: () -> Unit, apply: (FeedOptions) -> Unit) {
    var draft by remember { mutableStateOf(options) }
    var input by remember { mutableStateOf(options.urls.joinToString("\n")) }
    var invalid by remember { mutableStateOf(false) }
    AlertDialog(
        onDismissRequest = dismiss,
        title = { Text(stringResource(R.string.feed_settings)) },
        text = {
            Column(Modifier.verticalScroll(rememberScrollState())) {
                Text(stringResource(R.string.feed_engine), style = MaterialTheme.typography.labelLarge)
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    FeedEngine.entries.forEach { type ->
                        FilterChip(
                            selected = draft.engine == type,
                            onClick = { draft = draft.copy(engine = type) },
                            label = { Text(engineLabel(type)) }
                        )
                    }
                }
                if (draft.engine == FeedEngine.MEDIA3) {
                    Setting(R.string.feed_preload, draft.preload) { draft = draft.copy(preload = it) }
                    if (draft.preload) Setting(R.string.feed_data, draft.unmetered) { draft = draft.copy(unmetered = it) }
                }
                Setting(R.string.feed_disk, draft.cache) { draft = draft.copy(cache = it) }
                Setting(R.string.feed_auto, draft.autoAdvance) { draft = draft.copy(autoAdvance = it) }
                OutlinedTextField(input, { input = it; invalid = false },
                    modifier = Modifier.fillMaxWidth().padding(top = 8.dp),
                    label = { Text(stringResource(R.string.feed_source)) },
                    minLines = 2, maxLines = 4, isError = invalid,
                    supportingText = { Text(stringResource(if (invalid) R.string.feed_invalid else R.string.feed_source_help)) })
            }
        },
        confirmButton = {
            TextButton(onClick = {
                val urls = input.trim().split(Regex("\\s+")).filter(String::isNotBlank)
                invalid = urls.any {
                    val uri = Uri.parse(it)
                    uri.scheme?.lowercase(java.util.Locale.ROOT) !in listOf("http", "https") || uri.host.isNullOrBlank()
                }
                if (!invalid) apply(draft.copy(urls = urls))
            }) { Text(stringResource(R.string.feed_apply)) }
        },
        dismissButton = { TextButton(onClick = dismiss) { Text(stringResource(R.string.feed_cancel)) } }
    )
}

@Composable
internal fun engineLabel(type: FeedEngine) = when (type) {
    FeedEngine.MEDIA3 -> "Media3"
    FeedEngine.IJK -> "IJK"
    FeedEngine.SYSTEM -> stringResource(R.string.feed_system)
}

@Composable
private fun Setting(label: Int, value: Boolean, update: (Boolean) -> Unit) {
    Row(Modifier.fillMaxWidth().clickable { update(!value) }.heightIn(min = 48.dp),
        verticalAlignment = Alignment.CenterVertically) {
        Text(stringResource(label), Modifier.weight(1f))
        Switch(checked = value, onCheckedChange = update)
    }
}
