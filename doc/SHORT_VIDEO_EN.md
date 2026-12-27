# Vertical feeds and preloading

[中文](SHORT_VIDEO.md) · [Project](../README.md) · [API and examples](GSYVIDEO_PLAYER_PROJECT_INFO_EN.md)

## Select after the page settles

Rows are recyclable. The feed host owns the playback decision. Give each entry a distinct `PlaybackItem`. Predict a neighbor during movement, then call `select` once the page settles to avoid repeatedly retiring decoders on rapid direction changes.

```mermaid
flowchart TD
    A["Current first frame"] --> B{"Preload allowed"}
    B -->|No| C["Cancel candidate"]
    B -->|Yes| D["Prepare one candidate"]
    D --> E{"Settled page matches"}
    E -->|Yes| F["Promote candidate"]
    E -->|No| G["Cancel and open target"]
    F --> H["Check frame and texture"]
    G --> H
```

```java
PlaybackEngine.Factory backend = SystemPlaybackEngine::new;
PlaybackController feed = new PlaybackController.Builder(context, new FeedEngineFactory(backend))
    .withAudioFocus().build();
feed.setPreloadDurationMs(1_500L);
view.setController(feed);
feed.setItems(clips, 0);
feed.play();
// Predict on drag and select after settling
feed.anticipate(targetIndex);
feed.select(settledIndex);
```

## Preparing the next item

| Engine | Preparation | Trade-off |
| --- | --- | --- |
| Media3 | `Media3Engine.forFeed` owns source and buffer preloading | Duration is a target. Actual buffering depends on the network and media source |
| System, IJK, Ali | `FeedEngineFactory` prepares one independent, muted and paused candidate without a foreground target | One extra instance at most. Decoder capacity, input format and Ali licensing can constrain preparation |

`preloaded` marks candidate readiness. `warmSelection` identifies selection of an already prepared candidate. Check the first frame and texture delivery separately. Native preparation gives no fixed guarantee about seconds of buffered media.

## When to disable preloading

- Set `live(true)` for live sources. Use `setPreloadDurationMs(0)` for one-item queues, memory pressure or disallowed networks.
- Relinquish foreground ownership in the background. Restore the same page and pause intent on return.
- The Demo settings switch among four engines, accept multiple HTTP(S) URLs, choose looping or automatic advance, and control preload and disk cache separately. Verify network VOD and live streams independently.

[Cache policy](CACHE_EN.md) · [Device tests](DEVELOPMENT_EN.md)
