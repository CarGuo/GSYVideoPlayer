package com.shuyu.gsyvideoplayer.compose.common

import androidx.compose.runtime.Composable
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

// 17.0.0. Only the inline owner follows a window clone. Other players in the
// same activity must not pause the shared manager's current listener.
internal fun GSYBaseVideoPlayer.activeLifecyclePlayer(): GSYBaseVideoPlayer {
    if (controller != null) return this
    val manager = gsyVideoManager
    val current = manager.listener()
    return if (current is GSYBaseVideoPlayer && manager.lastListener() === this) current else this
}

@Composable
internal fun PlayerLifecycleEffect(host: () -> GSYBaseVideoPlayer?) {
    LifecycleEffect { event ->
        val player = host()?.activeLifecyclePlayer() ?: return@LifecycleEffect
        when (event) {
            Lifecycle.Event.ON_PAUSE -> player.onHostPause()
            Lifecycle.Event.ON_RESUME -> player.onHostResume()
            else -> Unit
        }
    }
}
