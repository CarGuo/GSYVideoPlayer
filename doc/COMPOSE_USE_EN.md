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

## Filters and recomposition

Keep `GlVideoOutput` in `remember` and change `filter` in click handlers. Pass the instance as `videoOutput`. Custom outputs share `VideoSurface` with View while state and controls stay in Compose. Use `seekEnabled = false` during an ad break to prevent unrestricted scrubbing.

When replacing a controller, first save `requested`, mute and a restorable position. Avoid recreating a player or calling `setMediaItem` on each recomposition.

[Standard widget](WIDGET_EN.md) · [Short videos](SHORT_VIDEO_EN.md)

## Existing Compose screens

The original `rememberGSYPlayerController()` overload reads the shared player and cache configuration when you call `setUp`. Configure `PlayerFactory` and `CacheFactory` first. After preparation, `GSYVideoManager.instance().getPlayer()` refers to that session's driver. Use one shared playback owner at a time.

For independent players, pass a stable `factory` to `rememberGSYPlayerController(factory = factory)`. Read the current state through `controller.session`. Keep the same controller while moving an output to fullscreen. Call `release()` on its owner when playback ends.
