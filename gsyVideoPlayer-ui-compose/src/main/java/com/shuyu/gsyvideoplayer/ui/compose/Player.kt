package com.shuyu.gsyvideoplayer.ui.compose

import android.text.format.DateUtils
import android.view.Surface
import android.view.View
import androidx.compose.ui.platform.LocalView
import androidx.compose.foundation.AndroidExternalSurface
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Slider
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.foundation.shape.CircleShape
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
    val state = remember(controller) { mutableStateOf(controller.stateOrReleased()) }
    DisposableEffect(controller) {
        val subscription = observePlayback(controller) { state.value = it }
        onDispose { subscription.close() }
    }
    return state
}

// 17.0.0. The owner can close a session between composition and applying effects.
// Release is a separate notification. Regular observers can still query a live engine.
internal fun observePlayback(
    controller: PlaybackController,
    update: (PlaybackController.State) -> Unit,
): PlaybackController.Subscription {
    val changes = if (controller.isReleased) null else controller.addObserver { update(it) }
    val closed = controller.onRelease { update(controller.stateOrReleased()) }
    return PlaybackController.Subscription {
        changes?.close()
        closed.close()
    }
}

// A ComposeView can host several independent players. Hold the flag until the
// last active output leaves and preserve any keep-awake request made by the app.
private class ScreenClaims(val previous: Boolean, var count: Int = 0)

internal fun keepAwake(view: View, controller: PlaybackController): PlaybackController.Subscription {
    val tag = R.id.gsy_compose_screen_claims
    val claims = view.getTag(tag) as? ScreenClaims
        ?: ScreenClaims(view.keepScreenOn).also { view.setTag(tag, it) }
    claims.count++
    view.keepScreenOn = true
    var held = true
    fun release() {
        if (!held) return
        held = false
        if (--claims.count == 0) {
            view.setTag(tag, null)
            view.keepScreenOn = claims.previous
        }
    }
    val closed = controller.onRelease { release() }
    return PlaybackController.Subscription { closed.close(); release() }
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
    autoPauseResume: Boolean = true,
    overlay: @Composable BoxScope.() -> Unit = {},
) {
    val state by rememberPlaybackState(controller)
    Box(modifier.background(Color.Black), contentAlignment = Alignment.Center) {
        RenderVideo(controller, state, Modifier.fillMaxSize(), videoOutput, autoPauseResume)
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
    autoPauseResume: Boolean = true,
) {
    val state by rememberPlaybackState(controller)
    RenderVideo(controller, state, modifier, videoOutput, autoPauseResume)
}

@Composable
private fun RenderVideo(
    controller: PlaybackController,
    state: PlaybackController.State,
    modifier: Modifier,
    videoOutput: VideoOutput?,
    autoPauseResume: Boolean,
) {
    if (controller.isReleased) return
    val view = LocalView.current
    if (state.active) DisposableEffect(controller, view) {
        val screen = keepAwake(view, controller)
        onDispose { screen.close() }
    }
    val owner = LocalLifecycleOwner.current
    val claim = remember(controller) { Any() }
    DisposableEffect(controller, owner, autoPauseResume) {
        val lifecycle = owner.lifecycle
        val activeState = if (autoPauseResume) Lifecycle.State.RESUMED else Lifecycle.State.STARTED
        fun sync() {
            if (!controller.isReleased) {
                controller.setForeground(claim, lifecycle.currentState.isAtLeast(activeState))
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
                    it.setController(controller.takeUnless { owner -> owner.isReleased })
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
                            // 17.0.0. Even a retired decoder can still own this
                            // platform surface until its output queue drains.
                            if (output.surface === surface) output.surface = null
                            controller.detachSurface(surface)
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
    var buffered by remember(controller, state.selection) { mutableFloatStateOf(0f) }
    var dragging by remember(controller, state.selection) { mutableStateOf<Float?>(null) }
    // 17.0.0. A synchronous rejection can publish only seekError while paused.
    LaunchedEffect(controller, state.selection, state.active, state.ready, state.seeking, state.seekError) {
        if (state.ready) do {
            if (controller.isReleased) return@LaunchedEffect
            val sample = controller.playbackSnapshot ?: return@LaunchedEffect
            duration = sample.durationMs.coerceAtLeast(0)
            position = sample.positionMs.coerceAtLeast(0)
            buffered = sample.bufferedPercent.coerceIn(0, 100) / 100f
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
        PlaybackSlider(
            buffered = buffered,
            dragging = dragging != null,
            modifier = Modifier.weight(1f).semantics { contentDescription = desc },
            value = dragging ?: (position.toFloat() / duration.coerceAtLeast(1)).coerceIn(0f, 1f),
            enabled = seekEnabled && duration > 0 && state.can(Command.SEEK),
            onValueChange = { dragging = it },
            onValueChangeFinished = {
                dragging?.let { fraction ->
                    if (seekEnabled && !controller.isReleased && controller.state().selection == state.selection &&
                        controller.state().can(Command.SEEK)) {
                        val target = (duration * fraction).toLong()
                        controller.seekTo(target)
                        if (!controller.isReleased && controller.state().selection == state.selection) {
                            position = if (controller.state().seeking) target else controller.currentPosition.coerceAtLeast(0)
                        }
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

/** 17.0.0. Keep a full touch target around a thin media timeline. Values are fractions. */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun PlaybackSlider(
    value: Float,
    onValueChange: (Float) -> Unit,
    onValueChangeFinished: () -> Unit,
    modifier: Modifier = Modifier,
    enabled: Boolean = true,
    dragging: Boolean = false,
    buffered: Float = 0f,
) {
    val foreground = Color.White.copy(alpha = if (enabled) 1f else .5f)
    Slider(
        value = value.coerceIn(0f, 1f),
        enabled = enabled,
        modifier = modifier,
        onValueChange = onValueChange,
        onValueChangeFinished = onValueChangeFinished,
        thumb = {
            Box(Modifier.size(if (dragging) 16.dp else 10.dp).background(foreground, CircleShape))
        },
        track = { slider ->
            Box(Modifier.fillMaxWidth().height(if (dragging) 5.dp else 3.dp)
                .background(Color.White.copy(alpha = .3f), CircleShape)) {
                Box(Modifier.fillMaxHeight().fillMaxWidth(buffered.coerceIn(0f, 1f))
                    .background(Color.White.copy(alpha = .45f), CircleShape))
                Box(Modifier.fillMaxHeight().fillMaxWidth(slider.value.coerceIn(0f, 1f))
                    .background(foreground, CircleShape))
            }
        },
    )
}
