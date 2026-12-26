package com.shuyu.gsyvideoplayer.compose.native_

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Pause
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.filled.Replay
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.Slider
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
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.stateDescription
import com.shuyu.gsyvideoplayer.compose.R
import java.util.Locale

/**
 * 顶层封装：画面 + 默认控制条。
 *
 * 用户也可以拆开使用：
 *   Box {
 *      GSYPlayerSurface(controller, ...)
 *      MyCustomControls(controller, ...)
 *   }
 */
@Composable
fun GSYComposePlayer(
    controller: GSYPlayerController,
    modifier: Modifier = Modifier,
    showDefaultControls: Boolean = true,
) {
    Box(modifier) {
        GSYPlayerSurface(controller, Modifier.matchParentSize())
        if (showDefaultControls) {
            GSYDefaultControls(controller, Modifier.matchParentSize())
        }
    }
}

/**
 * 默认控制条：顶部空、中间播放按钮（暂停/缓冲）、底部进度 + 时长。
 * 完全 Compose 实现，可作为参考；用户可替换为自己的实现。
 */
@Composable
fun GSYDefaultControls(
    controller: GSYPlayerController,
    modifier: Modifier = Modifier,
) {
    val snap by controller.snapshot

    // 拖拽中本地预览：dragging != null 时 UI 跟随手指，但不真正 seek；
    // 抬手（onValueChangeFinished）才一次性提交 seekTo，避免每帧 seek 卡顿。
    var dragging by remember(controller, snap.duration) { mutableStateOf<Float?>(null) }
    val positionText = formatTime(displayPositionMs(snap.currentPosition, snap.duration, dragging))
    val durationText = formatTime(snap.duration)
    val seekLabel = stringResource(R.string.gsy_compose_seek)
    val seekStatus = stringResource(R.string.gsy_compose_position, positionText, durationText)

    Box(modifier) {
        // 中央按钮 / loading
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
                    // 播放中不显示中央按钮，留白即可
                }
            }
        }

        // 底部控制条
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
                    // 用 Double 计算，避免 Long 很大时 Float 精度丢失
                    (snap.currentPosition.toDouble() / durationMs.toDouble())
                        .toFloat()
                        .coerceIn(0f, 1f)
                } else 0f
                // 拖拽中以本地预览覆盖，松开后回到真实播放进度
                val progress: Float = dragging ?: livedProgress
                val bufferProgress: Float = (snap.bufferPercent / 100f).coerceIn(0f, 1f)

                // 缓冲进度条放在 Slider 之下作为背景，避免遮挡 Slider 的拖拽手势
                LinearProgressIndicator(
                    progress = { bufferProgress },
                    modifier = Modifier
                        .align(Alignment.BottomCenter)
                        .clearAndSetSemantics { }
                        .height(2.dp)
                        .fillMaxWidth(),
                    color = Color(0x66FFFFFF),
                    trackColor = Color.Transparent,
                )
                Slider(
                    modifier = Modifier.semantics {
                        contentDescription = seekLabel
                        stateDescription = seekStatus
                    },
                    enabled = durationMs > 0L && !snap.isLocked,
                    value = progress,
                    onValueChange = { v ->
                        // 拖拽期间：仅更新本地预览状态，不调用 seekTo
                        dragging = v.coerceIn(0f, 1f)
                    },
                    onValueChangeFinished = {
                        // 抬手：一次性提交 seek，并清除预览覆盖（让回写的真实进度接管）
                        val v = dragging
                        dragging = null
                        if (v != null && durationMs > 0L) {
                            val ratio = v.coerceIn(0f, 1f).toDouble()
                            val target = (ratio * durationMs).toLong().coerceIn(0L, durationMs)
                            controller.seekTo(target)
                        }
                    },
                    valueRange = 0f..1f,
                )
            }
            Text(durationText, color = Color.White)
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

/**
 * 拖拽中：以本地预览比例 dragging * duration 显示；非拖拽：使用真实 currentPosition。
 */
private fun displayPositionMs(currentPosition: Long, duration: Long, dragging: Float?): Long {
    if (dragging == null) return currentPosition
    val safeDuration = duration.coerceAtLeast(0L)
    if (safeDuration <= 0L) return 0L
    val ratio = dragging.coerceIn(0f, 1f).toDouble()
    return (ratio * safeDuration).toLong().coerceIn(0L, safeDuration)
}
