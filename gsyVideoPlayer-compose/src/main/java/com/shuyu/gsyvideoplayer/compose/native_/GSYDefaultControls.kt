package com.shuyu.gsyvideoplayer.compose.native_

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.padding
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Pause
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.filled.Replay
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material.icons.filled.Fullscreen
import androidx.compose.ui.platform.LocalContext
import com.shuyu.gsyvideoplayer.ui.compose.PlaybackSlider
import com.shuyu.gsyvideoplayer.utils.CommonUtil
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.unit.dp
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.stateDescription
import com.shuyu.gsyvideoplayer.compose.R
import java.util.Locale

@Composable
fun GSYComposePlayer(
    controller: GSYPlayerController,
    modifier: Modifier = Modifier,
    showDefaultControls: Boolean = true,
) {
    GSYComposePlayer(controller, modifier) {
        if (showDefaultControls) GSYDefaultControls(controller, Modifier.matchParentSize())
    }
}

/** The controls slot follows the active output through inline and fullscreen transitions. */
@Composable
fun GSYComposePlayer(
    controller: GSYPlayerController,
    modifier: Modifier = Modifier,
    controls: @Composable BoxScope.() -> Unit,
) {
    Box(modifier) {
        PlayerWindow(controller, Modifier.matchParentSize(), modifier, controls)
        if (!controller.isFullscreen) controls()
    }
}

@Composable
fun GSYDefaultControls(
    controller: GSYPlayerController,
    modifier: Modifier = Modifier,
) {
    val snap by controller.snapshot

    var dragging by remember(controller, snap.duration) { mutableStateOf<Float?>(null) }
    val positionText = formatTime(displayPositionMs(snap.currentPosition, snap.duration, dragging))
    val durationText = formatTime(snap.duration)
    val seekLabel = stringResource(R.string.gsy_compose_seek)
    val seekStatus = stringResource(R.string.gsy_compose_position, positionText, durationText)

    Box(modifier) {

        Box(Modifier.matchParentSize(), contentAlignment = Alignment.Center) {
            when (snap.state) {
                GSYPlayState.Preparing, GSYPlayState.Buffering -> {
                    val label = stringResource(R.string.gsy_compose_loading)
                    CircularProgressIndicator(
                        modifier = Modifier.semantics { contentDescription = label },
                        color = Color.White,
                    )
                }
                GSYPlayState.Idle, GSYPlayState.Paused, GSYPlayState.Error -> {
                    IconButton(onClick = { controller.togglePlayPause() }, enabled = !snap.isLocked) {
                        Icon(
                            imageVector = Icons.Filled.PlayArrow,
                            contentDescription = stringResource(R.string.gsy_compose_play),
                            tint = Color.White,
                        )
                    }
                }
                GSYPlayState.Completed -> {
                    IconButton(onClick = { controller.togglePlayPause() }, enabled = !snap.isLocked) {
                        Icon(
                            imageVector = Icons.Filled.Replay,
                            contentDescription = stringResource(R.string.gsy_compose_replay),
                            tint = Color.White,
                        )
                    }
                }
                GSYPlayState.Playing -> {

                }
            }
        }

        Row(
            modifier = Modifier
                .align(Alignment.BottomCenter)
                .fillMaxWidth()
                .background(Color(0x99000000))
                .padding(horizontal = 12.dp, vertical = 6.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            IconButton(
                onClick = { controller.togglePlayPause() },
                enabled = !snap.isLocked && snap.state != GSYPlayState.Preparing,
            ) {
                Icon(
                    imageVector = if (snap.isPlaying) Icons.Filled.Pause else Icons.Filled.PlayArrow,
                    contentDescription = stringResource(
                        if (snap.isPlaying) R.string.gsy_compose_pause else R.string.gsy_compose_play,
                    ),
                    tint = Color.White,
                )
            }
            Text(positionText, color = Color.White)
            Box(modifier = Modifier.weight(1f).padding(horizontal = 8.dp)) {
                val durationMs: Long = snap.duration.coerceAtLeast(0L)
                val livedProgress: Float = if (durationMs > 0L) {

                    (snap.currentPosition.toDouble() / durationMs.toDouble())
                        .toFloat()
                        .coerceIn(0f, 1f)
                } else 0f

                val progress: Float = dragging ?: livedProgress
                val bufferProgress: Float = (snap.bufferPercent / 100f).coerceIn(0f, 1f)

                PlaybackSlider(
                    buffered = bufferProgress,
                    dragging = dragging != null,
                    modifier = Modifier.semantics {
                        contentDescription = seekLabel
                        stateDescription = seekStatus
                    },
                    enabled = durationMs > 0L && !snap.isLocked,
                    value = progress,
                    onValueChange = { v ->

                        dragging = v.coerceIn(0f, 1f)
                    },
                    onValueChangeFinished = {

                        val v = dragging
                        dragging = null
                        if (v != null && durationMs > 0L) {
                            val ratio = v.coerceIn(0f, 1f).toDouble()
                            val target = (ratio * durationMs).toLong().coerceIn(0L, durationMs)
                            controller.seekFromControls(target)
                        }
                    },
                )
            }
            Text(durationText, color = Color.White)
            val activity = CommonUtil.scanForActivity(LocalContext.current)
            if (!controller.isFullscreen && activity != null) {
                IconButton(
                    onClick = { controller.enterFullscreen(activity) },
                    enabled = !snap.isLocked,
                ) {
                    Icon(Icons.Filled.Fullscreen, stringResource(R.string.gsy_compose_fullscreen),
                        tint = Color.White)
                }
            }
        }
    }
}

private fun formatTime(ms: Long): String {
    if (ms < 0) return "00:00"
    val totalSec = ms / 1000
    val h = totalSec / 3600
    val m = (totalSec % 3600) / 60
    val s = totalSec % 60
    return if (h > 0) String.format(Locale.US, "%d:%02d:%02d", h, m, s)
    else String.format(Locale.US, "%02d:%02d", m, s)
}

private fun displayPositionMs(currentPosition: Long, duration: Long, dragging: Float?): Long {
    if (dragging == null) return currentPosition
    val safeDuration = duration.coerceAtLeast(0L)
    if (safeDuration <= 0L) return 0L
    val ratio = dragging.coerceIn(0f, 1f).toDouble()
    return (ratio * safeDuration).toLong().coerceIn(0L, safeDuration)
}
