package com.shuyu.gsyvideoplayer.compose.native_

import android.app.Activity
import android.content.Context
import android.media.AudioManager
import android.view.WindowManager
import androidx.compose.foundation.gestures.detectHorizontalDragGestures
import androidx.compose.foundation.gestures.detectVerticalDragGestures
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.composed
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.window.DialogWindowProvider

enum class GSYGestureType { Volume, Brightness, Progress, None }

data class GSYGestureUpdate(
    val type: GSYGestureType,
    val progress: Float,
    val seekTimeMs: Long = 0L,
    val durationMs: Long = 0L,
)

// 17.0.0. Materialize the gesture handlers in each window's own composition.
// Inline sizing, padding and parent data must stay out of the fullscreen dialog.
private class PlayerGestures(val handlers: Modifier) : Modifier.Element

internal fun Modifier.fullscreenGestures(): Modifier = foldIn<Modifier>(Modifier) { chain, element ->
    if (element is PlayerGestures) chain.then(element.handlers) else chain
}

fun Modifier.gsyGestureControl(
    controller: GSYPlayerController,
    enableSeek: Boolean = true,
    enableVolume: Boolean = true,
    enableBrightness: Boolean = true,
    onGestureUpdate: (GSYGestureUpdate) -> Unit = {},
    onGestureCommit: (GSYGestureUpdate) -> Unit = {},
): Modifier {
    val gestures = Modifier.gestureHandlers(controller, enableSeek, enableVolume, enableBrightness,
        onGestureUpdate, onGestureCommit)
    return then(PlayerGestures(gestures)).then(gestures)
}

private fun Modifier.gestureHandlers(
    controller: GSYPlayerController,
    enableSeek: Boolean,
    enableVolume: Boolean,
    enableBrightness: Boolean,
    onGestureUpdate: (GSYGestureUpdate) -> Unit,
    onGestureCommit: (GSYGestureUpdate) -> Unit,
): Modifier = composed {
    val context = LocalContext.current
    val activity = remember(context) { context.findActivityOrNull() }
    val window = (LocalView.current.parent as? DialogWindowProvider)?.window ?: activity?.window
    val audioManager = remember(context) {
        context.applicationContext.getSystemService(Context.AUDIO_SERVICE) as? AudioManager
    }

    var size by remember { mutableStateOf(IntSize.Zero) }

    var sessionType by remember { mutableStateOf(GSYGestureType.None) }
    val onUpdate by rememberUpdatedState(onGestureUpdate)
    val onCommit by rememberUpdatedState(onGestureCommit)
    var volumeDelta by remember { mutableFloatStateOf(0f) }
    var maxVolume by remember { mutableIntStateOf(0) }
    var minVolume by remember { mutableIntStateOf(0) }
    var appliedVolume by remember { mutableIntStateOf(0) }
    var startVolume by remember { mutableIntStateOf(0) }
    var startPosition by remember { mutableLongStateOf(0L) }
    var lastSeekTarget by remember { mutableLongStateOf(0L) }
    var lastUpdate by remember { mutableStateOf(GSYGestureUpdate(GSYGestureType.None, 0f)) }

    fun isLocked(): Boolean = controller.snapshot.value.isLocked

    fun horizontalEnabled(): Boolean = enableSeek &&
        !isLocked() &&
        controller.snapshot.value.duration > 0L

    fun verticalEnabled(startXLocal: Float): Boolean {
        if (isLocked()) return false
        if (size.width <= 0) return false
        val isLeftHalf = startXLocal < size.width / 2f
        return if (isLeftHalf) enableBrightness else enableVolume && audioManager?.isVolumeFixed == false
    }

    this
        .onSizeChanged { size = it }
        .pointerInput(controller, enableSeek) {

            detectHorizontalDragGestures(
                onDragStart = { offset ->
                    if (!horizontalEnabled()) {
                        sessionType = GSYGestureType.None
                        return@detectHorizontalDragGestures
                    }
                    sessionType = GSYGestureType.Progress
                    startPosition = controller.snapshot.value.currentPosition
                    lastSeekTarget = startPosition
                },
                onDragEnd = {
                    if (!isLocked() && sessionType == GSYGestureType.Progress) {
                        controller.seekTo(lastSeekTarget)
                        controller.gestureCommitted(GSYGestureType.Progress)
                        onCommit(lastUpdate.copy(type = GSYGestureType.Progress))
                    }
                    sessionType = GSYGestureType.None
                },
                onDragCancel = { sessionType = GSYGestureType.None },
                onHorizontalDrag = { change, dragAmount ->
                    if (isLocked() || sessionType != GSYGestureType.Progress) return@detectHorizontalDragGestures
                    change.consume()
                    val duration = controller.snapshot.value.duration.coerceAtLeast(0L)
                    if (duration <= 0L || size.width <= 0) return@detectHorizontalDragGestures

                    val deltaMs = (dragAmount / size.width.toFloat() * duration).toLong()
                    lastSeekTarget = (lastSeekTarget + deltaMs).coerceIn(0L, duration)
                    val progress = lastSeekTarget.toFloat() / duration.toFloat()
                    val update = GSYGestureUpdate(
                        type = GSYGestureType.Progress,
                        progress = progress,
                        seekTimeMs = lastSeekTarget,
                        durationMs = duration,
                    )
                    lastUpdate = update
                    onUpdate(update)
                },
            )
        }
        .pointerInput(controller, enableVolume, enableBrightness) {
            detectVerticalDragGestures(
                onDragStart = { offset ->
                    lastUpdate = GSYGestureUpdate(GSYGestureType.None, 0f)
                    val startX = offset.x
                    if (!verticalEnabled(startX)) {
                        sessionType = GSYGestureType.None
                        return@detectVerticalDragGestures
                    }
                    val isLeftHalf = startX < size.width / 2f
                    if (isLeftHalf) {

                        sessionType = GSYGestureType.Brightness
                    } else {

                        sessionType = GSYGestureType.Volume
                        startVolume = audioManager?.getStreamVolume(AudioManager.STREAM_MUSIC) ?: 0
                        appliedVolume = startVolume
                        maxVolume = audioManager?.getStreamMaxVolume(AudioManager.STREAM_MUSIC) ?: 0
                        minVolume = if (android.os.Build.VERSION.SDK_INT >= 28) {
                            audioManager?.getStreamMinVolume(AudioManager.STREAM_MUSIC) ?: 0
                        } else 0
                        volumeDelta = 0f
                    }
                },
                onDragEnd = {
                    if (!isLocked() && sessionType != GSYGestureType.None && sessionType == lastUpdate.type) {
                        controller.gestureCommitted(sessionType)
                        onCommit(lastUpdate)
                    }
                    sessionType = GSYGestureType.None
                },
                onDragCancel = { sessionType = GSYGestureType.None },
                onVerticalDrag = { change, dragAmount ->
                    if (isLocked() || sessionType == GSYGestureType.None) return@detectVerticalDragGestures
                    change.consume()
                    val height = size.height.coerceAtLeast(1)
                    when (sessionType) {
                        GSYGestureType.Volume -> {
                            val am = audioManager ?: return@detectVerticalDragGestures
                            if (maxVolume <= 0) return@detectVerticalDragGestures
                            volumeDelta += dragAmount
                            val newVol = volumeAfterDrag(startVolume, maxVolume, volumeDelta, height)
                                .coerceAtLeast(minVolume)
                            if (newVol == appliedVolume) return@detectVerticalDragGestures
                            try {
                                am.setStreamVolume(AudioManager.STREAM_MUSIC, newVol, 0)
                            } catch (_: SecurityException) {

                                sessionType = GSYGestureType.None
                                return@detectVerticalDragGestures
                            }
                            appliedVolume = newVol
                            val progress = newVol.toFloat() / maxVolume
                            val update = GSYGestureUpdate(
                                type = GSYGestureType.Volume,
                                progress = progress,
                            )
                            lastUpdate = update
                            onUpdate(update)
                        }
                        GSYGestureType.Brightness -> {
                            val targetWindow = window ?: return@detectVerticalDragGestures

                            val percent = -dragAmount / height.toFloat()
                            val cur = targetWindow.attributes.screenBrightness
                                .takeIf { it >= 0f } ?: 0.5f
                            val target = (cur + percent).coerceIn(0.01f, 1f)
                            val lp: WindowManager.LayoutParams = targetWindow.attributes
                            lp.screenBrightness = target
                            targetWindow.attributes = lp
                            val update = GSYGestureUpdate(
                                type = GSYGestureType.Brightness,
                                progress = target,
                            )
                            lastUpdate = update
                            onUpdate(update)
                        }
                        else -> Unit
                    }
                },
            )
        }
}

private fun Context.findActivityOrNull(): Activity? {
    var ctx: Context? = this
    while (ctx is android.content.ContextWrapper) {
        if (ctx is Activity) return ctx
        ctx = ctx.baseContext
    }
    return null
}

internal fun volumeAfterDrag(start: Int, maximum: Int, deltaY: Float, height: Int): Int {
    val steps = (-deltaY * 3f * maximum / height.coerceAtLeast(1)).toInt()
    return (start + steps).coerceIn(0, maximum)
}
