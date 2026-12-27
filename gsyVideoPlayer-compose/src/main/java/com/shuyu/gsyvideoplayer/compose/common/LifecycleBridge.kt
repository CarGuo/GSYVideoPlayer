package com.shuyu.gsyvideoplayer.compose.common

import androidx.compose.runtime.*
import com.shuyu.gsyvideoplayer.core.PlaybackController
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.rememberUpdatedState
import com.shuyu.gsyvideoplayer.video.base.GSYBaseVideoPlayer
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver

@Composable
fun LifecycleEffect(onEvent: (Lifecycle.Event) -> Unit) {
    val owner = LocalLifecycleOwner.current
    val latest by rememberUpdatedState(onEvent)
    DisposableEffect(owner) {
        val observer = LifecycleEventObserver { _, event -> latest(event) }
        owner.lifecycle.addObserver(observer)
        onDispose { owner.lifecycle.removeObserver(observer) }
    }
}

/** 17.0.0. A window handoff does not change the controller owner. */
internal fun GSYBaseVideoPlayer.activeLifecyclePlayer(): GSYBaseVideoPlayer = this

@Composable
internal fun PlayerLifecycleEffect(host: () -> GSYBaseVideoPlayer?) {
    val paused = remember { arrayOfNulls<PlaybackController>(1) }
    LifecycleEffect { event ->
        val current = host()?.activeLifecyclePlayer()?.controller
        when (event) {
            Lifecycle.Event.ON_PAUSE -> {
                paused[0] = current?.takeIf { !it.isReleased && it.state().requested && !it.state().ended }
                paused[0]?.pause()
            }
            Lifecycle.Event.ON_RESUME -> {
                val previous = paused[0]
                paused[0] = null
                if (previous != null && previous === current && !previous.isReleased) previous.play()
            }
            else -> Unit
        }
    }
}
