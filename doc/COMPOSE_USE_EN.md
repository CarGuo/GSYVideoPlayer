# Native Compose

[中文](COMPOSE_USE.md) · [Project](../README.md) · [API and examples](GSYVIDEO_PLAYER_PROJECT_INFO_EN.md)

## Ownership

`gsyVideoPlayer-ui-compose` provides `Player`, `PlayerSurface` and `rememberPlaybackState`. This example takes a controller owned by a parent. Leaving composition releases the output and foreground claim. Only the owner calls `close()` when the session ends.

```kotlin
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import com.shuyu.gsyvideoplayer.core.PlaybackController
import com.shuyu.gsyvideoplayer.ui.compose.Player
import com.shuyu.gsyvideoplayer.ui.compose.rememberPlaybackState

@Composable
fun DetailVideo(session: PlaybackController) {
    val state = rememberPlaybackState(session).value
    Player(
        controller = session,
        modifier = Modifier.fillMaxWidth().aspectRatio(16f / 9f),
        seekEnabled = state.can(PlaybackController.Command.SEEK)
    )
}
```

`Player` uses `AndroidExternalSurface` by default. Use `showControls = false` for custom controls or `PlayerSurface(session, modifier)` for output alone. The `overlay` slot draws between video and controls.

Both outputs in [Player.kt](../gsyVideoPlayer-ui-compose/src/main/java/com/shuyu/gsyvideoplayer/ui/compose/Player.kt) keep the screen awake while playback is active. Pausing or removing an output releases its claim. If a parent closes the controller first, the state observer returns an inactive snapshot with no commands. Check `isReleased` before sending commands from asynchronous callbacks.

## Filters and recomposition

Keep `GlVideoOutput` in `remember` and change `filter` in click handlers. Pass the instance as `videoOutput`. Custom outputs share `VideoSurface` with View while state and controls stay in Compose. Use `seekEnabled = false` during an ad break to prevent unrestricted scrubbing.

When replacing a controller, first save `requested`, mute and a restorable position. Avoid recreating a player or calling `setMediaItem` on each recomposition.

[Standard widget](WIDGET_EN.md) · [Short videos](SHORT_VIDEO_EN.md)

## Existing Compose screens

The original `rememberGSYPlayerController()` overload reads the shared player and cache configuration when you call `setUp`. Configure `PlayerFactory` and `CacheFactory` first. After preparation, `GSYVideoManager.instance().getPlayer()` refers to that session's driver. Use one shared playback owner at a time.

For independent players, pass a stable `factory` to `rememberGSYPlayerController(factory = factory)`. Read the current state through `controller.session`. Keep the same controller while moving an output to fullscreen. Call `release()` on its owner when playback ends.

## Choose the Compose entry point

| Screen | Module and API |
| --- | --- |
| New UI | `gsyVideoPlayer-ui-compose` provides `Player` for an externally owned session. See [StandardComposeActivity](../app/src/main/java/com/example/gsyvideoplayer/session/StandardComposeActivity.kt) |
| Existing standard or custom Android View | Use [GSYVideoPlayerView](../gsyVideoPlayer-compose/src/main/java/com/shuyu/gsyvideoplayer/compose/wrapper/GSYVideoPlayerView.kt) or [GSYAnyVideoPlayerView](../gsyVideoPlayer-compose/src/main/java/com/shuyu/gsyvideoplayer/compose/wrapper/GSYAnyVideoPlayerView.kt) from `gsyVideoPlayer-compose` with your existing builder and callbacks |
| Existing native controller with custom controls | [GSYPlayerController](../gsyVideoPlayer-compose/src/main/java/com/shuyu/gsyvideoplayer/compose/native_/GSYPlayerController.kt) in `gsyVideoPlayer-compose` exposes state, events and fullscreen actions |

Include your engine when [selecting dependencies](DEPENDENCIES_EN.md). Both examples below use `gsyVideoPlayer-system`.

## AndroidView wrappers and setUpKey

Call `com.shuyu.gsyvideoplayer.compose.wrapper.GSYVideoPlayerView` inside a composable with `url` and `title` supplied by your screen.

```kotlin
GSYVideoPlayerView(
    modifier = Modifier.fillMaxWidth().aspectRatio(16f / 9f),
    setUpKey = url to title,
    setUp = { player ->
        player.setEngineFactory { SystemPlaybackEngine(it) }
        if (player.setUp(url, false, title)) player.startPlayLogic()
    }
)
```

The wrapper runs `setUp` on creation and again only when a non-null `setUpKey` changes. Include a revision in the key if authorization or quality changes. `onPlayerCreated` runs on View creation only. The host takes over each lifecycle action if you disable `autoPauseResume` or `autoReleaseOnDispose`. Both default to true.

## Controller state, events and fullscreen

```kotlin
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import com.shuyu.gsyvideoplayer.compose.native_.GSYDefaultControls
import com.shuyu.gsyvideoplayer.compose.native_.GSYComposePlayer
import com.shuyu.gsyvideoplayer.compose.native_.rememberGSYPlayerController
import com.shuyu.gsyvideoplayer.core.PlaybackEngine
import com.shuyu.gsyvideoplayer.system.SystemPlaybackEngine

@Composable
fun ExistingVideo(url: String) {
    val factory = remember { PlaybackEngine.Factory { SystemPlaybackEngine(it) } }
    val controller = rememberGSYPlayerController(url = url, autoPlay = true, factory = factory)
    GSYComposePlayer(controller, Modifier.fillMaxWidth().aspectRatio(16f / 9f)) {
        GSYDefaultControls(controller, Modifier.fillMaxSize())
    }
}
```

Place custom controls in the trailing slot of `GSYComposePlayer` to render them in both windows. If calling `GSYPlayerSurface` directly, supply `fullscreenControls` for the dialog. The built-in exit button and system Back return to the inline output. Compare both integrations in [ComposeWidgetsActivity](../app/src/main/java/com/example/gsyvideoplayer/session/ComposeWidgetsActivity.kt).

- [rememberGSYPlayerController](../gsyVideoPlayer-compose/src/main/java/com/shuyu/gsyvideoplayer/compose/native_/GSYPlayerSurface.kt) updates media when URL, cache mode, title or autoplay changes and disposes the controller on removal. For a custom builder, omit `url` and call `controller.setUp(builder, autoPlay = true)` in `LaunchedEffect(controller, mediaId)`.
- Read `controller.snapshot.value` for current state or observe `stateFlow`. Collect one-time prepared, seek, error and fullscreen notifications from `events` in `LaunchedEffect(controller)` to avoid duplicate collectors.
- Call `controller.enterFullscreen(activity)` and `controller.exitFullscreen(activity)` in button callbacks. `GSYPlayerSurface` owns the fullscreen window and keeps the session on return. With the new `Player`, have the host change layout around the same session.
- In a [vertical feed](SHORT_VIDEO_EN.md), keep the controller at list level. Select only settled pages and detach each recycled row's own output. Two simultaneous streams need separate sessions.
