package com.shuyu.gsyvideoplayer.ui.compose

import android.text.format.DateUtils
import android.view.Surface
import androidx.compose.foundation.AndroidExternalSurface
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Slider
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import com.shuyu.gsyvideoplayer.core.PlaybackController
import com.shuyu.gsyvideoplayer.core.PlaybackController.Command
import com.shuyu.gsyvideoplayer.ui.VideoOutput
import com.shuyu.gsyvideoplayer.ui.VideoSurface
import kotlinx.coroutines.delay

/** 17.0.0. Observes a caller-owned session. Other UI and application observers stay subscribed. */
@Composable
fun rememberPlaybackState(controller: PlaybackController): State<PlaybackController.State> {
    val state = remember(controller) { mutableStateOf(controller.state()) }
    DisposableEffect(controller) {
        val subscription = controller.addObserver { state.value = it }
        onDispose { subscription.close() }
    }
    return state
}

/**
 * Video with optional Compose controls. The caller owns and closes [controller].
 * When [videoOutput] is null the host uses a native Compose external surface.
 * Supply a remembered VideoOutput to customize GPU rendering. [overlay] draws between
 * video and controls. Disable [seekEnabled] for ads or noninteractive timelines.
 * Removing a player releases its output and foreground claim, never the session.
 */
@Composable
fun Player(
    controller: PlaybackController,
    modifier: Modifier = Modifier,
    showControls: Boolean = true,
    videoOutput: VideoOutput? = null,
    seekEnabled: Boolean = true,
    overlay: @Composable BoxScope.() -> Unit = {},
) {
    val state by rememberPlaybackState(controller)
    Box(modifier.background(Color.Black), contentAlignment = Alignment.Center) {
        RenderVideo(controller, state, Modifier.fillMaxSize(), videoOutput)
        overlay()
        if (state.error != null) {
            Text(stringResource(R.string.gsy_compose_error), color = Color.White)
        } else if (state.index >= 0 && state.requested && !state.ended && (!state.ready || state.buffering)) {
            val description = stringResource(R.string.gsy_compose_loading)
            CircularProgressIndicator(
                modifier = Modifier.size(34.dp).semantics { contentDescription = description },
                color = Color.White, strokeWidth = 2.dp,
            )
        }
        if (showControls) {
            Controls(controller, state, Modifier.align(Alignment.BottomCenter), seekEnabled)
        }
    }
}

/** The same video surface as [Player], for layouts with their own controls. */
@Composable
fun PlayerSurface(
    controller: PlaybackController,
    modifier: Modifier = Modifier,
    videoOutput: VideoOutput? = null,
) {
    val state by rememberPlaybackState(controller)
    RenderVideo(controller, state, modifier, videoOutput)
}

@Composable
private fun RenderVideo(
    controller: PlaybackController,
    state: PlaybackController.State,
    modifier: Modifier,
    videoOutput: VideoOutput?,
) {
    val owner = LocalLifecycleOwner.current
    val claim = remember(controller) { Any() }
    DisposableEffect(controller, owner) {
        val lifecycle = owner.lifecycle
        fun sync() {
            if (!controller.isReleased) {
                controller.setForeground(claim, lifecycle.currentState.isAtLeast(Lifecycle.State.RESUMED))
            }
        }
        val observer = LifecycleEventObserver { _, _ -> sync() }
        lifecycle.addObserver(observer)
        sync()
        onDispose {
            lifecycle.removeObserver(observer)
            if (!controller.isReleased) controller.setForeground(claim, false)
        }
    }
    Box(modifier.background(Color.Black), contentAlignment = Alignment.Center) {
        val bounds = if (state.width > 0 && state.height > 0) {
            Modifier.aspectRatio(state.width.toFloat() / state.height)
        } else Modifier.fillMaxSize()
        // 17.0.0: a change of engine must create a fresh surface callback scope. The old
        // surface can be destroyed after a new window has already taken the session.
        if (videoOutput != null) {
            AndroidView(
                factory = { VideoSurface(it, videoOutput) },
                modifier = bounds,
                onReset = null,
                onRelease = { it.setController(null) },
                update = {
                    it.setVideoOutput(videoOutput)
                    it.setController(controller)
                },
            )
        } else key(controller) {
            val output = remember { Output() }
            DisposableEffect(controller) {
                onDispose {
                    output.disposed = true
                    output.surface?.let(controller::detachSurface)
                    output.surface = null
                }
            }
            AndroidExternalSurface(modifier = bounds) {
                onSurface { surface, _, _ ->
                    if (!output.disposed && !controller.isReleased && surface.isValid) {
                        output.surface = surface
                        surface.onDestroyed {
                            if (output.surface === surface) {
                                output.surface = null
                                controller.detachSurface(surface)
                            }
                        }
                        controller.setSurface(surface)
                    }
                }
            }
        }
    }
}

private class Output {
    var disposed = false
    var surface: Surface? = null
}

@Composable
private fun Controls(
    controller: PlaybackController,
    state: PlaybackController.State,
    modifier: Modifier,
    seekEnabled: Boolean,
) {
    var duration by remember(controller, state.selection) { mutableLongStateOf(0) }
    var position by remember(controller, state.selection) { mutableLongStateOf(0) }
    var dragging by remember(controller, state.selection) { mutableStateOf<Float?>(null) }
    LaunchedEffect(controller, state.selection, state.active, state.ready, state.seeking) {
        if (state.ready) do {
            if (controller.isReleased) return@LaunchedEffect
            duration = controller.duration.coerceAtLeast(0)
            position = controller.currentPosition.coerceAtLeast(0)
            delay(500)
        } while (state.active)
    }

    Row(
        modifier = modifier.fillMaxWidth().background(Color.Black.copy(alpha = .66f)),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        val action = when {
            state.error != null -> R.string.gsy_compose_retry
            state.ended -> R.string.gsy_compose_replay
            state.can(Command.PAUSE) -> R.string.gsy_compose_pause
            else -> R.string.gsy_compose_play
        }
        TextButton(enabled = state.can(Command.PAUSE) || state.can(Command.PLAY), onClick = {
            if (!controller.isReleased) {
                if (action == R.string.gsy_compose_pause) controller.pause() else controller.play()
            }
        }) { Text(stringResource(action), color = Color.White) }
        val desc = stringResource(R.string.gsy_compose_seek)
        Slider(
            modifier = Modifier.weight(1f).semantics { contentDescription = desc },
            value = dragging ?: (position.toFloat() / duration.coerceAtLeast(1)).coerceIn(0f, 1f),
            enabled = seekEnabled && duration > 0 && state.can(Command.SEEK),
            onValueChange = { dragging = it },
            onValueChangeFinished = {
                dragging?.let { fraction ->
                    if (seekEnabled && !controller.isReleased && controller.state().selection == state.selection &&
                        controller.state().can(Command.SEEK)) {
                        position = (duration * fraction).toLong()
                        controller.seekTo(position)
                    }
                }
                dragging = null
            },
        )
        if (duration > 0) {
            val ms = dragging?.let { (it * duration).toLong() } ?: position
            Text(
                stringResource(R.string.gsy_compose_progress,
                    DateUtils.formatElapsedTime(ms / 1000), DateUtils.formatElapsedTime(duration / 1000)),
                color = Color.White, fontSize = 12.sp, maxLines = 1,
            )
        }
        TextButton(enabled = state.can(Command.MUTE), onClick = {
            if (!controller.isReleased) controller.setMuted(!controller.state().muted)
        }) {
            Text(stringResource(if (state.muted) R.string.gsy_compose_unmute else R.string.gsy_compose_mute),
                color = Color.White)
        }
    }
}
