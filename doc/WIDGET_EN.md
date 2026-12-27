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

[Own a controller directly](DEPENDENCIES_EN.md) · [Effects and ads](EFFECTS_EN.md) · [Window handoff](WINDOWS_EN.md)
