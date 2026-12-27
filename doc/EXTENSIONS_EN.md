# Engines and extensions

[中文](EXTENSIONS.md) · [Project](../README.md) · [API and examples](GSYVIDEO_PLAYER_PROJECT_INFO_EN.md)

## Choose the extension boundary

| Goal | Contract | Requirement |
| --- | --- | --- |
| New backend | `PlaybackEngine.Factory` and `PlaybackEngine` | Independent instance per creation. Deliver callbacks on main and discard stale events after release |
| Prepare the next entry | `PreloadingEngine` or `FeedEngineFactory` | At most one candidate. Cancellation must leave current playback intact |
| Resolve a source | `PlaybackSourceResolver` or `Media3SourceInterceptor` | Use the appropriate engine contract. Release leases and avoid forwarding origin credentials to proxies or receivers |
| Optional service | `PlaybackController.Extension` and `capability` | Scope the service to one session and disable unavailable actions |
| Custom rendering | `VideoOutput` | Create an independent target and return a valid Surface. Notify destruction before releasing it |
| Timed content and interactions | `getOverlayContainer()` or Compose `overlay` | Follow media time and synchronize on pause or seek |

## Observe a single session

```java
PlaybackController.Extension analytics = session ->
    session.addObserver(state -> updateStatus(state.selection, state.firstFrameMs));
PlaybackController session = new PlaybackController.Builder(context, factory)
    .withAudioFocus()
    .addExtension(analytics)
    .build();
```

The example creates a subscription released with the controller. For a callable service register `controller.install(Service.class, service, cleanup)` and retrieve `controller.capability(Service.class)`. Duplicate registration of a type fails. Resolve current capabilities again when the engine or selection changes.

## Verify a new engine

Delay callbacks for two selections of the same URL. Verify that old results cannot affect the new selection. Test output reattachment, focus loss, canceled preparation, paused seeks, rejected rate changes, failed track selection, preparation timeout and close. If a second decoder is unavailable, surface the candidate failure independently through `preloadError`. Require real first-frame evidence.
