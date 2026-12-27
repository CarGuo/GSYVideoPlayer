package com.shuyu.gsyvideoplayer.compose.native_

import android.app.Activity
import android.content.Context
import android.content.ContextWrapper
import android.view.WindowManager
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.Composable
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import androidx.compose.ui.window.DialogWindowProvider
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.key
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.viewinterop.AndroidView
import androidx.lifecycle.Lifecycle
import com.shuyu.gsyvideoplayer.compose.common.LifecycleEffect
import com.shuyu.gsyvideoplayer.core.PlaybackEngine
import com.shuyu.gsyvideoplayer.GSYVideoManager

// 17.0.0. Only the original no-factory overload participates in the shared manager contract.
internal val configuredFactory = PlaybackEngine.Factory { context ->
    GSYVideoManager.instance().createPlaybackEngine(context)
}

/** Keep the original JVM entry point including the Compose default-argument mask. */
@Composable
fun rememberGSYPlayerController(
    url: String? = null,
    cacheWithPlay: Boolean = false,
    title: String = "",
    autoPlay: Boolean = false,
    autoPauseResume: Boolean = true,
): GSYPlayerController = rememberGSYPlayerController(
    url, cacheWithPlay, title, autoPlay, autoPauseResume, configuredFactory,
)

/** 17.0.0. Supply a stable factory to choose any engine without changing process defaults. */
@Composable
fun rememberGSYPlayerController(
    url: String? = null,
    cacheWithPlay: Boolean = false,
    title: String = "",
    autoPlay: Boolean = false,
    autoPauseResume: Boolean = true,
    factory: PlaybackEngine.Factory,
): GSYPlayerController {
    val context = LocalContext.current.applicationContext
    val controller = remember(context, factory) { GSYPlayerController(context, factory) }
    if (autoPauseResume) key(controller) {
        LifecycleEffect { event ->
            when (event) {
                Lifecycle.Event.ON_PAUSE -> controller.onHostPause()
                Lifecycle.Event.ON_RESUME -> controller.onHostResume()
                else -> Unit
            }
        }
    }
    DisposableEffect(controller) { onDispose { controller.dispose() } }
    LaunchedEffect(controller, url, cacheWithPlay, title, autoPlay) {
        if (url != null) controller.setUp(url, cacheWithPlay, title, autoPlay)
    }
    return controller
}

/** A recomposition can move the video output. Only the current host may disconnect it. */
@Composable
fun GSYPlayerSurface(controller: GSYPlayerController, modifier: Modifier = Modifier) {
    val context = LocalContext.current
    val activity = remember(context) {
        generateSequence<Context>(context) { (it as? ContextWrapper)?.baseContext }
            .filterIsInstance<Activity>().firstOrNull()
    }
    if (controller.isFullscreen && activity != null) {
        Dialog(
            onDismissRequest = { controller.exitFullscreen(activity) },
            properties = DialogProperties(usePlatformDefaultWidth = false, decorFitsSystemWindows = false),
        ) {
            val window = (LocalView.current.parent as? DialogWindowProvider)?.window
            DisposableEffect(controller, window) {
                val actionBar = activity.actionBar?.takeIf { controller.hideActionBar && it.isShowing }
                actionBar?.hide()
                if (controller.hideStatusBar) window?.addFlags(WindowManager.LayoutParams.FLAG_FULLSCREEN)
                onDispose { if (!activity.isDestroyed) actionBar?.show() }
            }
            Box(Modifier.fillMaxSize()) {
                VideoHost(controller, Modifier.matchParentSize())
                GSYDefaultControls(controller, Modifier.matchParentSize())
            }
        }
    } else VideoHost(controller, modifier)
}

@Composable
private fun VideoHost(controller: GSYPlayerController, modifier: Modifier) {
    key(controller) {
        AndroidView(
            modifier = modifier,
            factory = { context -> GSYComposeHostPlayer(context).also(controller::attachHost) },
            onRelease = { if (controller.host === it) controller.detachHost() },
        )
    }
}
