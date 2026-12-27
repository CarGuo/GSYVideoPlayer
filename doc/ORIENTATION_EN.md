# Rotation and fullscreen lifecycle

[中文](ORIENTATION.md) · [Project](../README.md) · [API and examples](GSYVIDEO_PLAYER_PROJECT_INFO_EN.md)

The Activity or window host owns orientation. The player renders media and retains playback state. Keep the same session for layout changes. Before recreation, save the selected item, play intent, mute state and restorable VOD position.

Integrations using `OrientationUtils` with standard widgets supply an Activity and `GSYBaseVideoPlayer` to the constructor. For a plain `PlayerView` control layout in the host.

- `setEnable` controls orientation sensing. Disable it when the window is hidden or should ignore rotation.
- `resolveByClick()` handles an explicit orientation action. Avoid triggering a second fullscreen transition for the same tap.
- `setRotateWithSystem` controls whether to follow system rotation settings. Test orientation lock, split screen and large windows separately.
- Call `releaseListener()` when destroying the Activity. Dispose screen subscriptions at the same boundary.

## Standard controls and Compose

- Use `setLockLand(true)` for landscape content in the [standard widget](WIDGET_EN.md). For a mixed catalog, `setAutoFullWithSize(true)` uses dimensions and rotation metadata. Set `setNeedOrientationUtils(false)` when the application owns orientation.
- [OrientationOption](../gsyVideoPlayer-java/src/main/java/com/shuyu/gsyvideoplayer/utils/OrientationOption.java) defines angle ranges for landscape, reverse landscape and portrait. Check actual sensor readings before customizing them. `setOnlyRotateLand(true)` restricts automatic rotation.
- The fullscreen window in [GSYPlayerSurface](../gsyVideoPlayer-compose/src/main/java/com/shuyu/gsyvideoplayer/compose/native_/GSYPlayerSurface.kt) includes an exit button. It requests sensor landscape for wide videos and retains the page orientation for known portrait videos. Leaving restores the original orientation and any previously visible action bar. Put custom controls in its fullscreen slot.
- With classic controls in `GSYVideoPlayerView`, forward host pauses to the active fullscreen or small-window instance belonging to that player. Test a manual pause, backgrounding, screen lock and return. A manual pause should survive these transitions.

[Window handoff code](WINDOWS_EN.md) · [Standard widget](WIDGET_EN.md)
