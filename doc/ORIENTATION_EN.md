# Rotation and fullscreen lifecycle

[中文](ORIENTATION.md) · [Project](../README.md) · [API and examples](GSYVIDEO_PLAYER_PROJECT_INFO_EN.md)

The Activity or window host owns orientation. The player renders media and retains playback state. Keep the same session for layout changes. Before recreation, save the selected item, play intent, mute state and restorable VOD position.

Integrations using `OrientationUtils` with standard widgets supply an Activity and `GSYBaseVideoPlayer` to the constructor. For a plain `PlayerView` control layout in the host.

- `setEnable` controls orientation sensing. Disable it when the window is hidden or should ignore rotation.
- `resolveByClick()` handles an explicit orientation action. Avoid triggering a second fullscreen transition for the same tap.
- `setRotateWithSystem` controls whether to follow system rotation settings. Test orientation lock, split screen and large windows separately.
- Call `releaseListener()` when destroying the Activity. Dispose screen subscriptions at the same boundary.

[Window handoff code](WINDOWS_EN.md) · [Standard widget](WIDGET_EN.md)
