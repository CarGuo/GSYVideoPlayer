# Events and errors

[中文](EVENTS.md) · [Project](../README.md) · [API and examples](GSYVIDEO_PLAYER_PROJECT_INFO_EN.md)

## Separate intent, readiness and visible output

| Field | Interpretation |
| --- | --- |
| `requested` | User intent survives a loss of focus or visibility |
| `active` | Playback is allowed. Check media time and actual output to confirm progress |
| `ready` / `audioReady` | Preparation and audio readiness. An audio-only item has no video frame |
| `firstFrameMs` | Milliseconds from selection to the first frame event. A negative value means no event yet |
| `selection` / `sessionId` | Identify the active selection and session. Check again in asynchronous callbacks |
| `buffering` / `seeking` | Temporary waits that must be distinguished from advancing media time |
| `error` / `preloadError` | Playback and candidate failures are independent. A failed candidate need not interrupt playback |
| `speedError` / `seekError` | Restore the relevant control when a command is rejected |

```java
PlaybackController.Subscription events = session.addObserver(state -> {
    seekBar.setEnabled(state.can(PlaybackController.Command.SEEK));
    pauseButton.setEnabled(state.can(PlaybackController.Command.PAUSE));
});
// On screen teardown
events.close();
```

`addObserver` immediately emits the current state. Multiple subscribers can coexist. Close subscriptions when their UI goes away. Poll `getCurrentPosition()` only while visible and playing. For diagnostics, sample phase and waiting time with `getPlaybackSnapshot()`. Keep URLs, headers and vendor messages out of logs.

Query `session.capability(PlaybackMetrics.class)` for optional buffer, transfer rate, pixel aspect ratio and local cache data. Handle a missing capability. A buffer value of `-1` means unknown and a speed of `0` means no recent measurement. `isCacheFile()` requires a confirmed local hit.

The standard widget feeds `setVideoAllCallBack`, `setGSYStateUiListener` and `setGSYVideoProgressListener` from the same session. Use session state for first-frame and timeout metrics.
