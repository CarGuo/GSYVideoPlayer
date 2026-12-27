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
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.testTagsAsResourceId
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import com.example.gsyvideoplayer.R
import com.shuyu.gsyvideoplayer.core.PlaybackItem
import com.shuyu.gsyvideoplayer.proxy.ProxyPlaybackSourceResolver

@OptIn(androidx.compose.ui.ExperimentalComposeUiApi::class)
@Composable
internal fun FeedSettings(options: FeedOptions, dismiss: () -> Unit, apply: (FeedOptions) -> Unit) {
    var draft by remember { mutableStateOf(options) }
    var input by remember { mutableStateOf(options.urls.joinToString("\n")) }
    var invalid by remember { mutableStateOf(false) }
    val sources = remember(input) { parseFeedUrls(input) }
    val cacheScope = remember(draft.engine, sources) { sources?.let { feedCacheScope(draft.engine, it) } }
    AlertDialog(
        modifier = Modifier.semantics { testTagsAsResourceId = true },
        onDismissRequest = dismiss,
        title = { Text(stringResource(R.string.feed_settings)) },
        text = {
            Column(Modifier.verticalScroll(rememberScrollState())) {
                Text(stringResource(R.string.feed_engine), style = MaterialTheme.typography.labelLarge)
                FeedEngine.entries.chunked(2).forEach { engines ->
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        engines.forEach { type ->
                            FilterChip(
                                modifier = Modifier.weight(1f).testTag("feed_engine_${type.name}"),
                                selected = draft.engine == type,
                                onClick = { draft = draft.copy(engine = type) },
                                label = { Text(engineLabel(type)) }
                            )
                        }
                    }
                }
                if (draft.engine == FeedEngine.ALI) Hint(R.string.demo_ali_notice)
                val online = !sources.isNullOrEmpty()
                val live = online && draft.live
                if (online) Setting(R.string.feed_live, draft.live) { draft = draft.copy(live = it) }
                when {
                    live -> Hint(R.string.feed_live_policy)
                    sources == null -> Unit
                    sources.size == 1 -> Hint(R.string.feed_single)
                    else -> {
                        Setting(R.string.feed_preload, draft.preload, Modifier.testTag("feed_preload_toggle")) { draft = draft.copy(preload = it) }
                        if (draft.preload && sources.isNotEmpty()) {
                            Setting(R.string.feed_data, draft.unmetered) { draft = draft.copy(unmetered = it) }
                        }
                    }
                }
                if (!live) when (cacheScope) {
                    null -> Unit
                    FeedCache.LOCAL -> Hint(R.string.feed_cache_local)
                    FeedCache.NONE -> Hint(R.string.feed_cache_unsupported)
                    else -> {
                        Setting(R.string.feed_disk, draft.cache) { draft = draft.copy(cache = it) }
                        if (cacheScope == FeedCache.PARTIAL) Hint(R.string.feed_cache_partial)
                    }
                }
                if (!live) Setting(R.string.feed_auto, draft.autoAdvance) { draft = draft.copy(autoAdvance = it) }
                OutlinedTextField(input, { input = it; invalid = false },
                    modifier = Modifier.fillMaxWidth().padding(top = 8.dp),
                    label = { Text(stringResource(R.string.feed_source)) },
                    minLines = 2, maxLines = 4, isError = invalid,
                    supportingText = { Text(stringResource(if (invalid) R.string.feed_invalid else R.string.feed_source_help)) })
            }
        },
        confirmButton = {
            TextButton(modifier = Modifier.testTag("feed_apply"), onClick = {
                invalid = sources == null
                if (sources != null) apply(draft.copy(urls = sources, live = draft.live && sources.isNotEmpty()))
            }) { Text(stringResource(R.string.feed_apply)) }
        },
        dismissButton = { TextButton(onClick = dismiss) { Text(stringResource(R.string.feed_cancel)) } }
    )
}

@Composable
internal fun engineLabel(type: FeedEngine) = stringResource(type.title)

@Composable
private fun Hint(label: Int) {
    Text(stringResource(label), Modifier.padding(vertical = 8.dp), style = MaterialTheme.typography.bodySmall)
}

@Composable
private fun Setting(label: Int, value: Boolean, modifier: Modifier = Modifier, update: (Boolean) -> Unit) {
    Row(modifier.fillMaxWidth().clickable { update(!value) }.heightIn(min = 48.dp),
        verticalAlignment = Alignment.CenterVertically) {
        Text(stringResource(label), Modifier.weight(1f))
        Switch(checked = value, onCheckedChange = update)
    }
}


// Preserve case-sensitive paths, percent escapes and signed query parameters.
internal fun parseFeedUrls(input: String): List<String>? =
    input.trim().split(Regex("\\s+")).filter(String::isNotBlank).map { value ->
        val uri = Uri.parse(value).normalizeScheme()
        if ((uri.scheme != "http" && uri.scheme != "https") || uri.host.isNullOrBlank()) return null
        uri.toString()
    }

internal enum class FeedCache { LOCAL, NONE, PARTIAL, ALL }

// 17.0.0: classify the draft, not the previously applied queue. The proxy owns its format rules.
internal fun feedCacheScope(engine: FeedEngine, urls: List<String>): FeedCache {
    if (urls.isEmpty()) return FeedCache.LOCAL
    if (engine == FeedEngine.MEDIA3) return FeedCache.ALL
    val eligible = urls.count { ProxyPlaybackSourceResolver.supportsCaching(PlaybackItem("preview", it)) }
    return when (eligible) {
        0 -> FeedCache.NONE
        urls.size -> FeedCache.ALL
        else -> FeedCache.PARTIAL
    }
}
