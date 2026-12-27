# Standard widget and fullscreen

[中文](WIDGET.md) · [Project](../README.md) · [API and examples](GSYVIDEO_PLAYER_PROJECT_INFO_EN.md)

## Ready-made controls

`gsyVideoPlayer-java` provides `StandardGSYVideoPlayer` and `GSYVideoOptionBuilder`. The widget creates a `PlaybackController` with an instance-specific engine factory. This example also uses `gsyVideoPlayer-system`.

```java
StandardGSYVideoPlayer player = new StandardGSYVideoPlayer(this);
player.setEngineFactory(SystemPlaybackEngine::new);
setContentView(player);
new GSYVideoOptionBuilder()
    .setUrl(url)
    .setStartAfterPrepared(true)
    .setSeekOnStart(0L)
    .build(player);
player.startPlayLogic();
```

Add `player` to your Activity and supply a playable `url`. Observe the session through `getController()`. Bind an existing session with `setController(session)` and keep final cleanup with the external owner. Set the factory before starting playback because replacing a factory releases any existing player.

- Use the fullscreen button or `startWindowFullscreen(activity, true, true)` to move the session into a fullscreen widget.
- Handle Back with `backFromWindowFull()` and delegate to the screen if it returns `false`.
- Call `release()` when leaving. Save the position and user intent before a configuration change if playback should resume.
- For custom output use `setVideoOutput`. Attach comments and subtitles to the current `getPlayerView().getOverlayContainer()`. Bind a fresh overlay for a new window.

## Three ways to bind playback

| Entry point | Ownership | Leaving the screen |
| --- | --- | --- |
| Existing `setUp` and `startPlayLogic` | The shared manager controls the active player. Inline and fullscreen views may be separate instances | Release the player owned by this screen. Recycling another row should leave playback alone |
| `setEngineFactory(factory)` before `setUp` | The widget creates its own session while keeping its XML layout, gestures and control states | `release()` closes the owned session |
| `setController(session)` | The caller creates the session and supplies the media. The widget binds its output | Unbind with `setController(null)`. Only the owner calls `close()` |

`getPlayerView()` is available for independently bound sessions. The shared manager path may return `null`. Reading this property leaves playback unchanged. Choose who owns the media before setting a factory or handing over a controller.

### Gestures, fullscreen and custom layouts

The [standard widget demo](../app/src/main/java/com/example/gsyvideoplayer/session/WidgetActivity.kt) uses `setIsTouchWiget(true)` and `setIsTouchWigetFull(true)` for inline and fullscreen gestures. Drag horizontally to seek, or vertically to adjust brightness or volume depending on the touch region. Enable the screen lock with `setNeedLockFull(true)`. With the cellular prompt enabled, taps on Start or the cover check the network first. Make the playback decision explicitly before a programmatic `startPlayLogic()` call.

- An Activity can check `GSYVideoManager.isFullState(activity)` and call `GSYVideoManager.backFromWindowFull(activity)` from its Back handler. Keep the page open if it returns `true`.
- The independent session rebinds its controls when entering fullscreen. Existing subclasses can continue overriding hooks such as `changeUiToPlayingShow`. For custom buttons, follow [GSYSampleADVideoPlayer](../gsyVideoPlayer-java/src/main/java/com/shuyu/gsyvideoplayer/video/GSYSampleADVideoPlayer.java). Override `bindControlViews(View root)`, call the parent implementation and locate each control in the current `root`.
- [ListGSYVideoPlayer](../gsyVideoPlayer-java/src/main/java/com/shuyu/gsyvideoplayer/video/ListGSYVideoPlayer.java) advances with `playNext()`. An ad playlist can transition from pre-roll to content on completion. If overriding `onAutoCompletion()`, preserve the parent's playlist handling.

[Own a controller directly](DEPENDENCIES_EN.md) · [Effects and ads](EFFECTS_EN.md) · [Window handoff](WINDOWS_EN.md)
