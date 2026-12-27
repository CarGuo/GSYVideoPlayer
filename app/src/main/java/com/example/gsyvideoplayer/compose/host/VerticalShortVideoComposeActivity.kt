package com.example.gsyvideoplayer.compose.host

import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.SystemBarStyle
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.pager.VerticalPager
import androidx.compose.foundation.pager.rememberPagerState
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.automirrored.filled.VolumeOff
import androidx.compose.material.icons.automirrored.filled.VolumeUp
import androidx.compose.material.icons.filled.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.testTagsAsResourceId
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.gsyvideoplayer.R
import com.shuyu.gsyvideoplayer.ali.AliPlaybackException
import com.shuyu.gsyvideoplayer.core.PlaybackController
import com.shuyu.gsyvideoplayer.core.PlaybackController.Command
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.first
import java.io.FileDescriptor
import java.io.PrintWriter
import java.util.Locale

class VerticalShortVideoComposeActivity : ComponentActivity() {
    // 17.0.0. Read a single live snapshot for adb tests. Logcat can drop consecutive
    // frames on some phones. Never include media addresses, headers or exception text.
    internal var currentFeed: ShortFeedPlayback? = null

    override fun dump(prefix: String, fd: FileDescriptor?, writer: PrintWriter, args: Array<out String>?) {
        if (args?.contains("--gsy-feed") == true) {
            currentFeed?.debugSnapshot()?.let(writer::println)
        } else {
            super.dump(prefix, fd, writer, args)
        }
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge(statusBarStyle = SystemBarStyle.dark(android.graphics.Color.TRANSPARENT))
        val initial = FeedEngine.entries.firstOrNull { it.name == intent.getStringExtra("engine") }
            ?: FeedEngine.MEDIA3
        setContent {
            MaterialTheme(colorScheme = darkColorScheme()) {
                var options by remember { mutableStateOf(FeedOptions(engine = initial)) }
                key(options.urls) {
                    FeedScreen(this, options) { options = it }
                }
            }
        }
    }
}

@Composable
@OptIn(ExperimentalFoundationApi::class, androidx.compose.ui.ExperimentalComposeUiApi::class)
private fun FeedScreen(host: VerticalShortVideoComposeActivity, options: FeedOptions, apply: (FeedOptions) -> Unit) {
    var snapshot by remember { mutableStateOf<FeedResume?>(null) }
    val playback = remember(options.engine, options.cache, options.autoAdvance, options.liveQueue) {
        ShortFeedPlayback(host, options, snapshot)
    }
    val controller = playback.controller
    DisposableEffect(playback) {
        host.currentFeed = playback
        host.lifecycle.addObserver(playback)
        onDispose {
            if (host.currentFeed === playback) host.currentFeed = null
            host.lifecycle.removeObserver(playback)
            playback.close()
        }
    }
    val pager = rememberPagerState(pageCount = { playback.count })
    val state = playback.state
    var settings by remember { mutableStateOf(false) }
    var details by remember { mutableStateOf(false) }
    var fit by remember { mutableStateOf(false) }
    val canChangeSpeed = state.can(Command.CHANGE_SPEED)
    val fast = state.active && canChangeSpeed && state.speed == 2f
    val likes = remember { mutableStateMapOf<Int, Boolean>() }

    LaunchedEffect(pager, playback) {
        snapshotFlow { pager.settledPage }.collect { playback.select(it) }
    }
    LaunchedEffect(pager, playback) {
        snapshotFlow { pager.targetPage }.collect { controller.anticipate(it) }
    }
    LaunchedEffect(playback, state.ended, state.selection, playback.foreground) {
        if (state.ended && !options.liveQueue && options.autoAdvance && playback.foreground && state.requested) {
            snapshotFlow { pager.isScrollInProgress }.first { !it }
            if (pager.settledPage != state.index || playback.state.selection != state.selection) return@LaunchedEffect
            val next = (state.index + 1) % playback.count
            if (next == 0) {
                pager.scrollToPage(0)
                if (playback.count == 1) playback.select(0)
            } else pager.animateScrollToPage(next)
        }
    }

    Box(Modifier.fillMaxSize().background(Color.Black).semantics { testTagsAsResourceId = true }) {
        VerticalPager(state = pager, modifier = Modifier.fillMaxSize(),
            beyondViewportPageCount = 1) { page ->
            key(playback) {
                Box(Modifier.fillMaxSize().pointerInput(page) {
                    var pressedSelection = -1L
                    detectTapGestures(
                        onTap = { if (page == playback.state.index) playback.togglePlay() },
                        onDoubleTap = { likes[page] = true },
                        onLongPress = {
                            if (page == playback.state.index && playback.startFastPlayback()) {
                                pressedSelection = playback.state.selection
                            }
                        },
                        onPress = {
                            try { tryAwaitRelease() } finally {
                                if (pressedSelection >= 0L) {
                                    if (playback.state.selection == pressedSelection) {
                                        playback.resetSpeed()
                                    }
                                    pressedSelection = -1L
                                }
                            }
                        }
                    )
                }) { FeedOutput(playback, page, fit) }
            }
        }

        Box(Modifier.fillMaxWidth().height(144.dp).background(
            Brush.verticalGradient(listOf(Color.Black.copy(.64f), Color.Transparent))))
        Box(Modifier.fillMaxWidth().height(210.dp).align(Alignment.BottomCenter).background(
            Brush.verticalGradient(listOf(Color.Transparent, Color.Black.copy(.80f)))))

        Row(Modifier.fillMaxWidth().statusBarsPadding().padding(horizontal = 6.dp, vertical = 6.dp),
            verticalAlignment = Alignment.CenterVertically) {
            IconButton(onClick = host::finish) {
                Icon(Icons.AutoMirrored.Filled.ArrowBack, stringResource(R.string.feed_back), tint = Color.White)
            }
            Text(stringResource(if (options.urls.isEmpty()) R.string.feed_local else R.string.feed_remote),
                color = Color.White, fontWeight = FontWeight.Bold, fontSize = 18.sp)
            Spacer(Modifier.weight(1f))
            IconButton(onClick = { details = !details }) {
                Icon(Icons.Default.Speed, stringResource(R.string.feed_diagnostics),
                    tint = if (details) Color(0xFFFFCE75) else Color.White)
            }
            IconButton(modifier = Modifier.testTag("feed_settings"),
                onClick = { settings = true; playback.interrupt(true) }) {
                Icon(Icons.Default.Tune, stringResource(R.string.feed_settings), tint = Color.White)
            }
        }
        if (details && !fast) {
            Column(Modifier.statusBarsPadding().padding(start = 20.dp, top = 70.dp)
                .background(Color.Black.copy(.64f)).padding(horizontal = 12.dp, vertical = 8.dp)) {
                Metrics(state, options.engine, playback.preloadPolicy)
            }
        }
        if (fast) {
            Text(stringResource(R.string.feed_speed), Modifier.align(Alignment.TopCenter)
                .statusBarsPadding().padding(top = 72.dp)
                .background(Color.Black.copy(.64f), CircleShape).padding(horizontal = 16.dp, vertical = 6.dp),
                color = Color.White, fontWeight = FontWeight.Bold)
        }
        if (state.error != null) {
            val explanation = when {
                (state.error as? AliPlaybackException)?.isLicenseError == true -> R.string.demo_ali_rejected
                state.error is java.util.concurrent.TimeoutException -> R.string.demo_session_timed_out
                else -> null
            }
            Column(Modifier.align(Alignment.Center).padding(horizontal = 32.dp),
                horizontalAlignment = Alignment.CenterHorizontally) {
                if (explanation != null) Text(stringResource(explanation),
                    Modifier.background(Color.Black.copy(.75f)).padding(12.dp), color = Color.White)
                Button(onClick = { playback.select(state.index) }) { Text(stringResource(R.string.feed_retry)) }
            }
        } else if (!state.requested || state.ended) {
            IconButton(onClick = playback::togglePlay, modifier = Modifier.align(Alignment.Center).size(92.dp)) {
                Icon(Icons.Default.PlayArrow, stringResource(R.string.feed_play),
                    Modifier.size(82.dp), tint = Color.White.copy(.9f))
            }
        } else if (state.buffering || !state.ready) {
            DelayedSpinner(Modifier.align(Alignment.Center))
        }

        Column(Modifier.align(Alignment.BottomEnd).navigationBarsPadding().padding(end = 8.dp, bottom = 110.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp)) {
            val liked = likes[state.index] == true
            IconButton(onClick = { likes[state.index] = !liked }) {
                Icon(if (liked) Icons.Filled.Favorite else Icons.Filled.FavoriteBorder,
                    stringResource(if (liked) R.string.feed_unlike else R.string.feed_like),
                    Modifier.size(33.dp), tint = if (liked) Color(0xFFFF355B) else Color.White)
            }
            IconButton(onClick = playback::toggleAudio, enabled = state.can(Command.MUTE)) {
                Icon(if (state.muted) Icons.AutoMirrored.Filled.VolumeOff else Icons.AutoMirrored.Filled.VolumeUp,
                    stringResource(if (state.muted) R.string.feed_unmute else R.string.feed_mute),
                    Modifier.size(30.dp), tint = Color.White)
            }
            IconButton(onClick = { fit = !fit }) {
                Icon(if (fit) Icons.Default.Fullscreen else Icons.Default.FullscreenExit,
                    stringResource(if (fit) R.string.feed_fill else R.string.feed_fit),
                    Modifier.size(34.dp), tint = Color.White)
            }
        }
        if (state.index >= 0) {
            Column(Modifier.align(Alignment.BottomStart).fillMaxWidth().navigationBarsPadding()
                .padding(horizontal = 20.dp)) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text(stringResource(R.string.feed_source_no, state.index + 1, playback.count),
                        color = Color.White, fontSize = 19.sp, fontWeight = FontWeight.Bold)
                    Text("  ·  " + engineLabel(options.engine), color = Color.White.copy(.82f), fontSize = 14.sp)
                }
                Text(stringResource(if (canChangeSpeed) R.string.feed_gestures else R.string.feed_gestures_basic), color = Color.White.copy(.90f),
                    fontSize = 13.sp, modifier = Modifier.padding(top = 6.dp))
                key(playback) { PlaybackBar(playback, state) }
            }
        }
        if (settings) {
            FeedSettings(options, dismiss = { settings = false; playback.interrupt(false) },
                apply = {
                    settings = false
                    val sameList = options.urls == it.urls
                    if (sameList && it.engine == options.engine && it.cache == options.cache &&
                        it.autoAdvance == options.autoAdvance && it.liveQueue == options.liveQueue) {
                        playback.setPreloading(it.preload, it.unmetered)
                        playback.interrupt(false)
                    } else if (sameList) {
                        val resume = playback.snapshot()
                        snapshot = if (options.liveQueue == it.liveQueue) resume else resume.copy(position = 0)
                    }
                    apply(it)
                })
        }
    }
}

@Composable
private fun Metrics(s: PlaybackController.State, type: FeedEngine, policy: FeedPreload) {
    val timing = when {
        s.error != null -> stringResource(R.string.feed_error)
        s.firstFrameMs < 0 -> stringResource(R.string.feed_preparing)
        else -> stringResource(R.string.feed_ttff, s.firstFrameMs)
    }
    val source = stringResource(if (s.warmSelection) R.string.feed_warm else R.string.feed_cold)
    Text(engineLabel(type) + "  ·  " + timing + "  ·  " + source, fontSize = 13.sp, color = Color.White)
    val pending = when {
        policy.reason != null -> stringResource(policy.reason)
        s.preloadError != null -> stringResource(R.string.feed_failed)
        s.preloaded -> stringResource(R.string.feed_loaded, s.preloadIndex + 1)
        s.preloadIndex >= 0 -> stringResource(R.string.feed_loading, s.preloadIndex + 1)
        else -> stringResource(R.string.feed_idle)
    }
    Text(pending, fontSize = 13.sp, color = Color.White)
}

@Composable
private fun DelayedSpinner(modifier: Modifier) {
    var visible by remember { mutableStateOf(false) }
    LaunchedEffect(Unit) { delay(350); visible = true }
    if (visible) CircularProgressIndicator(modifier.size(32.dp), color = Color.White, strokeWidth = 2.dp)
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun PlaybackBar(playback: ShortFeedPlayback, s: PlaybackController.State) {
    var position by remember(s.selection) { mutableLongStateOf(0) }
    var duration by remember(s.selection) { mutableLongStateOf(0) }
    var drag by remember(s.selection) { mutableStateOf<Float?>(null) }
    LaunchedEffect(s.selection, s.active, s.ready, s.seeking) {
        if (s.ready) do {
            duration = playback.controller.duration.coerceAtLeast(0)
            position = playback.controller.currentPosition.coerceAtLeast(0)
            delay(250)
        } while (s.active)
    }
    val shown = drag?.let { (duration * it).toLong() } ?: position
    val desc = stringResource(if (s.can(Command.PAUSE)) R.string.feed_pause else R.string.feed_play)
    Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.fillMaxWidth()) {
        IconButton(onClick = playback::togglePlay,
            modifier = Modifier.size(42.dp).semantics { contentDescription = desc }) {
            Icon(if (s.can(Command.PAUSE)) Icons.Default.Pause else Icons.Default.PlayArrow, null, tint = Color.White)
        }
        Slider(value = drag ?: (position.toFloat() / duration.coerceAtLeast(1L)).coerceIn(0f, 1f),
            onValueChange = { drag = it },
            onValueChangeFinished = {
                if (playback.state.selection == s.selection && playback.state.can(Command.SEEK)) {
                    drag?.let { position = (it * duration).toLong(); playback.controller.seekTo(position) }
                }
                drag = null
            }, enabled = duration > 0 && s.can(Command.SEEK), modifier = Modifier.weight(1f),
            thumb = {
                Box(Modifier.size(if (drag == null) 9.dp else 16.dp).background(Color.White, CircleShape))
            },
            track = { slider ->
                Box(Modifier.fillMaxWidth().height(if (drag == null) 3.dp else 5.dp)
                    .background(Color.White.copy(.35f), CircleShape)) {
                    Box(Modifier.fillMaxHeight().fillMaxWidth(slider.value.coerceIn(0f, 1f))
                        .background(Color.White, CircleShape))
                }
            })
        fun time(ms: Long) = String.format(Locale.ROOT, "%d:%02d", ms / 60000, (ms / 1000) % 60)
        Text(time(shown) + " / " + time(duration), color = Color.White,
            fontSize = 12.sp, modifier = Modifier.padding(start = 8.dp))
    }
}
