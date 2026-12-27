# Vertical feeds and preloading

[中文](SHORT_VIDEO.md) · [Project](../README.md) · [API and examples](GSYVIDEO_PLAYER_PROJECT_INFO_EN.md)

## Run the short video Demo

Connect a phone running Android 8.0 or later and run `./gradlew -Pandroid.builder.sdkDownload=false :app:installDebug`. Open **GSYVideoPlayer 17 → Short videos · Preload**. The feed starts muted with Media3 and cycles through four bundled clips across 20 pages. Use **Playback engine** on the home screen to choose the engine for the next screen you open.

[<img src="../img/readme/v17-feed.webp" width="240" alt="Screenshot of the version 17 vertical feed on a phone">](../img/readme/v17-feed.webp)

- **Swipe up or down** to change videos. Tap to pause or resume. Double-tapping marks the current page as liked locally. When supported, hold for 2× playback and release to return to normal speed, or drag the bottom slider to seek.
- **Side buttons** control likes, sound and how the picture fits. Tap the gauge at the top right to see the current engine, first-frame time and candidate status.
- **Playback settings** lets you switch engines within the same playlist. Swipe up twice in Media3, pause the third video, choose IJK and tap **Apply**. Check the page, mute setting, paused state and position. Resume and swipe up again. Each clip loops by default. With **Advance after playback** enabled, the last item advances to the first.
- **Video URLs** accepts one HTTP(S) address per line. Leave the field empty for bundled clips. Put live streams in a separate list and enable **Live streams** to disable preloading, disk caching and automatic advance.

[Screen and gestures](../app/src/main/java/com/example/gsyvideoplayer/compose/host/VerticalShortVideoComposeActivity.kt) · [Feed playback and lifecycle](../app/src/main/java/com/example/gsyvideoplayer/compose/host/ShortFeedPlayback.kt) · [Textures and covers](../app/src/main/java/com/example/gsyvideoplayer/compose/host/FeedOutput.kt)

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

Create one [PlaybackController](../gsyVideoPlayer-core/src/main/java/com/shuyu/gsyvideoplayer/core/PlaybackController.java) on the main thread. This example uses the system engine, an attached [PlayerView](../gsyVideoPlayer-ui/src/main/java/com/shuyu/gsyvideoplayer/ui/PlayerView.java) and a nonempty VOD list named `clips`. For Media3, use `Media3Engine::forFeed` as the factory.

```java
PlaybackEngine.Factory backend = SystemPlaybackEngine::new;
PlaybackController feed = new PlaybackController.Builder(context, new FeedEngineFactory(backend))
    .withAudioFocus().build();
feed.setMuted(true);
feed.setPreloadDurationMs(1_500L);
view.setController(feed);
feed.setItems(clips, 0);
feed.play();
```

`PlayerView` manages foreground ownership and video output. If your feed manages its own textures like the Demo, handle ownership and output explicitly.

| Host event | Action |
| --- | --- |
| First display or return to foreground | For custom output, call `setForeground(owner, true)` and attach a valid output with `setSurface(surface)`. Preserve a user pause on return |
| Drag and settle | Predict direction with `anticipate(targetIndex)`. When the page settles, detach the old output, call `select(settledIndex)` and attach the new output |
| Load more items | Call `append(items)` to keep the current selection and index |
| Advance automatically | `setSequentialPreload(true)` predicts the next item in a circular queue and ignores drag hints. When `state.ended` arrives, advance the pager and select after it settles |
| Pause or background | Call `pause()` for a user pause. A host managing its own foreground state calls `setForeground(owner, false)` with the same owner when backgrounded |
| Recycle a page or leave the feed | For custom output, call `detachSurface(oldSurface)` before releasing the Surface you created. For standard controls, unbind with `view.setController(null)`. Call `feed.close()` when leaving the feed permanently |
| Playback failure | Inspect `state.error` and call `play()` when the user retries. A `preloadError` alone allows the current item to continue |

## Preparing the next item

| Engine | Preparation | Trade-off |
| --- | --- | --- |
| Media3 | `Media3Engine.forFeed` owns source and buffer preloading | Duration is a target. Actual buffering depends on the network and media source |
| System, IJK, Ali | `FeedEngineFactory` prepares one independent, muted and paused candidate without a foreground target | One extra instance at most. Decoder capacity, input format and Ali licensing can constrain preparation |

`preloaded` marks candidate readiness. `warmSelection` identifies selection of an already prepared candidate. Check the first frame and texture delivery separately. Native preparation gives no fixed guarantee about seconds of buffered media.

During a quick reversal a decoder may send its only rendering event before the new surface attaches. A custom TextureView host can call `controller.reportPresentedFrame(selection, surface)` from `onSurfaceTextureUpdated`. Pass the selection and output that produced the frame. The controller ignores previous selections and retired outputs. A timer, progress change or ready event cannot confirm a displayed frame.

The Demo targets 1.5 seconds. The [Media3 feed profile](../gsyVideoPlayer-media3/src/main/java/com/shuyu/gsyvideoplayer/media3/Media3Engine.java) caps the requested preload duration at 3 seconds and targets 8 MiB for preload buffering and 6 to 12 seconds for foreground streaming. Segments, indexes and network buffering can cause additional reads.

## When to disable preloading

- Set `live(true)` for live sources. Use `setPreloadDurationMs(0)` for one-item queues, memory pressure or disallowed networks.
- Relinquish foreground ownership in the background. Restore the same page and pause intent on return.
- Online videos preload only on a verified unmetered network by default. Bundled clips exercise handoffs. Use network sources to measure online first-frame latency.

## Verify preloading and disk caching independently

1. **Preloading only.** Enter at least two cacheable VOD URLs in **Playback settings**. Turn off **Cache while playing** and enable **Preload next video**. Open the gauge on the first clip, wait for **Video 2 ready**, then swipe up. Check for **Preload reused**, a visible new frame and advancing playback. Keep the engine and URLs unchanged, turn off preloading, swipe down to the first clip, then swipe up to the second again. Check for **Normal load**.
2. **Disk caching only.** Leave preloading off. Enable **Cache while playing** for a supported progressive HTTP(S) MP4. Replay the same range and compare requests and bytes transferred at the origin. The System, IJK and Ali proxy cache bypasses HLS and DASH manifests and live playback. Recheck cache identity when the account, headers or media version changes.
3. **Handoffs.** Swipe up several times and immediately reverse direction. Check that picture and sound belong to the settled page. Background and return once while playing and once while paused. The [device gesture script](../tests/verify-feed.py) checks candidate status, engine first-frame events and texture callbacks in a debug build.

[Cache policy](CACHE_EN.md) · [Device tests](DEVELOPMENT_EN.md)
