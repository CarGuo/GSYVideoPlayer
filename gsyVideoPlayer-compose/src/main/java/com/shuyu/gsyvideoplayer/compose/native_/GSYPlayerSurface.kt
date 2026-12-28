package com.shuyu.gsyvideoplayer.compose.native_

import android.app.Activity
import android.content.pm.ActivityInfo
import android.content.pm.PackageManager
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.ui.Alignment
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.res.stringResource
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.FullscreenExit
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import com.shuyu.gsyvideoplayer.compose.R
import com.shuyu.gsyvideoplayer.utils.CommonUtil
import android.view.WindowManager
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.safeDrawingPadding
import androidx.compose.runtime.Composable
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import androidx.compose.ui.window.DialogWindowProvider
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.SideEffect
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
    val controller = remember(context, factory) {
        GSYPlayerController(context, factory).apply { followLifecycle(autoPauseResume) }
    }
    SideEffect { controller.followLifecycle(autoPauseResume) }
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
    GSYPlayerSurface(controller, modifier) {
        GSYDefaultControls(controller, Modifier.matchParentSize())
    }
}

/** Render custom controls inside the fullscreen window, above the same playback session. */
@Composable
fun GSYPlayerSurface(
    controller: GSYPlayerController,
    modifier: Modifier = Modifier,
    fullscreenControls: @Composable BoxScope.() -> Unit,
) {
    PlayerWindow(controller, modifier, modifier, fullscreenControls)
}

@Composable
internal fun PlayerWindow(
    controller: GSYPlayerController,
    modifier: Modifier,
    playerModifier: Modifier,
    fullscreenControls: @Composable BoxScope.() -> Unit,
) {
    val context = LocalContext.current
    val activity = remember(context) { CommonUtil.scanForActivity(context) }
    if (controller.isFullscreen && activity != null) {
        Dialog(
            onDismissRequest = { if (!controller.snapshot.value.isLocked) controller.exitFullscreen(activity) },
            properties = DialogProperties(usePlatformDefaultWidth = false, decorFitsSystemWindows = false),
        ) {
            val window = (LocalView.current.parent as? DialogWindowProvider)?.window
            val snapshot = controller.snapshot.value
            val portrait = snapshot.videoHeight > snapshot.videoWidth && snapshot.videoWidth > 0
            DisposableEffect(controller, activity, window, portrait) {
                val restore = enterPlayerWindow(activity, controller.hideActionBar, portrait)
                if (controller.hideStatusBar) window?.addFlags(WindowManager.LayoutParams.FLAG_FULLSCREEN)
                onDispose { restore() }
            }
            Box(Modifier.fillMaxSize().then(playerModifier.fullscreenGestures())) {
                VideoHost(controller, Modifier.matchParentSize())
                Box(Modifier.matchParentSize().safeDrawingPadding()) {
                    fullscreenControls()
                    IconButton(
                        onClick = { controller.exitFullscreen(activity) },
                        enabled = !snapshot.isLocked,
                        modifier = Modifier.align(Alignment.TopStart),
                    ) {
                        Icon(Icons.Filled.FullscreenExit,
                            stringResource(R.string.gsy_compose_exit_fullscreen), tint = Color.White)
                    }
                }
            }
        }
    } else VideoHost(controller, modifier)
}

// 17.0.0. Preserve an application's existing orientation and hidden action bar.
// The dialog has its own status bar, but orientation belongs to the activity.
internal fun enterPlayerWindow(activity: Activity, hideActionBar: Boolean, portrait: Boolean): () -> Unit {
    val compat = CommonUtil.getAppCompActivity(activity)
    val support = if (hideActionBar) compat?.supportActionBar?.takeIf { it.isShowing } else null
    val platform = if (hideActionBar && compat == null) activity.actionBar?.takeIf { it.isShowing } else null
    support?.hide()
    platform?.hide()
    val previous = activity.requestedOrientation
    val landscape = ActivityInfo.SCREEN_ORIENTATION_SENSOR_LANDSCAPE
    // 17.0.0. Forcing rotation without these manifest flags destroys the
    // remembered controller and its dialog. Fill that host in its current orientation.
    val rotate = !portrait && previous != landscape && !activity.isFinishing && !activity.isDestroyed &&
        activity.handlesRotation()
    if (rotate) activity.requestedOrientation = landscape
    return {
        if (!activity.isDestroyed) {
            if (rotate && activity.requestedOrientation == landscape) activity.requestedOrientation = previous
            support?.show()
            platform?.show()
        }
    }
}

@Suppress("DEPRECATION")
private fun Activity.handlesRotation(): Boolean = try {
    val declared = packageManager.getActivityInfo(componentName, 0).configChanges
    val required = ActivityInfo.CONFIG_ORIENTATION or ActivityInfo.CONFIG_SCREEN_SIZE
    (declared and required) == required
} catch (_: PackageManager.NameNotFoundException) {
    false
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
