package com.shuyu.gsyvideoplayer.compose.wrapper

import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.ui.Modifier
import androidx.compose.ui.viewinterop.AndroidView
import com.shuyu.gsyvideoplayer.compose.common.PlayerLifecycleEffect
import com.shuyu.gsyvideoplayer.video.StandardGSYVideoPlayer

@Composable
fun GSYVideoPlayerView(
    modifier: Modifier = Modifier,
    setUp: (StandardGSYVideoPlayer) -> Unit,
    setUpKey: Any? = null,
    autoReleaseOnDispose: Boolean = true,
    autoPauseResume: Boolean = true,
    onPlayerCreated: (StandardGSYVideoPlayer) -> Unit = {},
) {
    val playerHolder = remember { arrayOfNulls<StandardGSYVideoPlayer>(1) }

    val currentSetUp by rememberUpdatedState(setUp)
    val currentOnPlayerCreated by rememberUpdatedState(onPlayerCreated)

    val lastAppliedKey = remember { arrayOfNulls<Any>(1) }

    AndroidView(
        modifier = modifier,
        factory = { ctx ->
            StandardGSYVideoPlayer(ctx).also { player ->
                playerHolder[0] = player
                currentSetUp(player)
                currentOnPlayerCreated(player)
                lastAppliedKey[0] = setUpKey
            }
        },
        update = { player ->

            if (setUpKey != null && lastAppliedKey[0] != setUpKey) {
                lastAppliedKey[0] = setUpKey
                currentSetUp(player)
            }
        }
    )

    if (autoPauseResume) {
        PlayerLifecycleEffect { playerHolder[0] }
    }
    val releaseOnDispose by rememberUpdatedState(autoReleaseOnDispose)
    DisposableEffect(Unit) {
        onDispose {
            if (releaseOnDispose) {
                playerHolder[0]?.let { root ->
                    root.release()
                }
                playerHolder[0] = null
            }
        }
    }
}
