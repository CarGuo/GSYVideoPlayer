# DLNA casting and return

[中文](CAST_TEST_PLAYBOOK.md) · [Project](../README.md) · [API and examples](GSYVIDEO_PLAYER_PROJECT_INFO_EN.md)

## Attach to the session

`gsyVideoPlayer-cast` installs as a `PlaybackController.Extension`. It requires API 26 and includes jUPnP discovery and control dependencies. Check the merged manifest, runtime permissions required on the target OS and whether the LAN permits device-to-device traffic and multicast.

```java
PlaybackController session = new PlaybackController.Builder(context, factory)
    .withAudioFocus()
    .addExtension(CastRoute.extension(context, JupnpDlnaProvider::new))
    .build();
CastRoute route = session.capability(CastRoute.class);
```

1. Select HTTP(S) media the receiver can access. Subscribe to devices and transport state with `route.addObserver` and call `route.discover()`.
2. On an explicit choice from the current list call `route.connect(device, title)`. Share only approved media addresses. `CastRoute.canShare(item)` rejects local paths, offline-only requests, URL user information and custom headers. Check URL query parameters for sensitive data yourself.
3. Use `play`, `pause` and `setVolume` for remote controls. Seek only when `route.state().seekable` is true. End discovery with `stopDiscovery()`.

```mermaid
sequenceDiagram
    participant P as Phone
    participant R as CastRoute
    participant T as Receiver
    P->>R: connect
    R->>T: connect
    T-->>R: onConnected
    R->>P: pause
    R->>T: setMediaItem
    T-->>R: onPositionChanged
    P->>R: disconnect
    R->>T: stop
    T-->>R: STOPPED
    R->>P: Restore position and intent
```

## Return to the phone

`disconnect()` requests a remote stop. After confirmation, only the original local selection can resume using the saved position and intent. A natural remote completion does not replay on the phone. A lost connection cannot prove remote silence. Retry stop or explicitly `detach()` and keep local playback paused.

Verify discovery, playback, pause, seek, volume, loss of connection and return on real receivers. A simulated receiver cannot establish compatibility with a particular TV.

## Timeouts and episode changes in 17

After 30 seconds of startup, the sender issues Stop. A timeout or failed command leaves the receiver state uncertain, so the phone stays paused. Once Stop is confirmed, a pending Play for the new episode can proceed without inheriting the old position. A request to end discovery during casting takes effect when the session finishes.
