# Short video feeds and preloading

[中文](SHORT_VIDEO.md) · [Architecture and class diagrams](GSYVIDEO_PLAYER_PROJECT_INFO_EN.md) · [Demo source](../app/src/main/java/com/example/gsyvideoplayer/compose/host/VerticalShortVideoComposeActivity.kt)

This guide covers **development sources after v16.0.0**. The published 16.0.0 libraries provide playback sessions, per-request factories and cache isolation. Build the current source tree to use the queue and the Media3 preload backend described here.

## Run the demo

Run `./gradlew :app:assembleDebug`, install the APK and open **Short videos · Preload** on the home screen. The demo starts muted and cycles through four bundled videos over 20 pages. Tap the speedometer for first-frame and preload status. Open settings to pick a backend or supply HTTP(S) video-on-demand URLs.

- **Swipe up or down** to change clips. In manual mode the prediction can change while dragging. Playback switches once the page settles. Tap to pause or resume, or hold to play at 2× until release.
- **Drag the progress bar** to seek. The right-hand controls toggle audio and fit or crop. Double tapping likes a clip locally.
- **At the end** the current clip loops by default. Enable auto-advance to move to the next page and wrap around to the first.
- **To measure preloading**, turn off the disk cache and test the same URLs with preloading on and off. Network preloads are restricted to unmetered connections by default. Wait for the second item to finish preloading, then swipe and check the takeover indicator. Current-item readiness, candidate readiness and first frame are distinct events.

## Integrate a screen

Keep one [PlaybackController](../gsyVideoPlayer-base/src/main/java/com/shuyu/gsyvideoplayer/core/PlaybackController.java) per screen. The host owns the Surface and lifecycle. The controller manages intent, selection and preload policy. Pages share a player. Existing View integrations can keep using their current APIs.

```kotlin
import android.content.Context
import com.shuyu.gsyvideoplayer.core.PlaybackController
import com.shuyu.gsyvideoplayer.core.PlaybackItem
import tv.danmaku.ijk.media.exo2.Media3FeedBackend

fun createQueue(context: Context, urls: List<String>): PlaybackController {
    val items = urls.mapIndexed { index, url -> PlaybackItem(index.toString(), url) }
    return PlaybackController(Media3FeedBackend(context), items).apply {
        setMuted(true)
        setPreloadDurationMs(1_500)
    }
}
```

Pass a nonempty list. Create and operate the controller on the main thread. This example disables disk caching and assumes the host has allowed preloading. See [ShortFeedPlayback](../app/src/main/java/com/example/gsyvideoplayer/compose/host/ShortFeedPlayback.kt) for network changes, memory pressure and audio focus.

| Host event | Action |
| --- | --- |
| First appearance or resume | Call `setForeground(true)` in `onResume`. Attach a valid output with `setSurface(surface)`. Call `select(0)` for the initial page |
| Drag and settle | Optionally call `anticipate(target)` during the drag. On settle, detach the previous output, call `select(index)` and attach the new output. Selection lets the player take over the prepared source |
| More results arrive | Call `append(items)` to extend the queue while keeping playback and indices stable |
| Auto-advance | With `setSequentialPreload(true)`, the controller targets the next item in circular order and ignores `anticipate(target)`. When `state.ended` arrives, advance the pager and call `select` after it settles |
| Pause, loss of focus or background | Use `setPlayWhenReady(false)`, `setAudioFocus(false)` or `setForeground(false)` respectively. Preserve a manual pause across lifecycle changes |
| Recycle or leave | Call `detachSurface(oldSurface)` before releasing that Surface. Call `close()` when the host is done with the controller |
| Playback fails | Read `state.error` and call `select(index)` to retry. A separate `preloadError` permits current playback to continue |

## Choose a backend and cache

| Scenario | Backend | Data path |
| --- | --- | --- |
| Media3 short VOD | `Media3FeedBackend(context)` | A single builder creates ExoPlayer and DefaultPreloadManager. The player can consume an already prepared media source and its compressed samples |
| IJK, Android MediaPlayer or AliPlayer | `ManagerPlaybackEngine(context, IjkPlayerManager::class.java, ProxyCacheManager::class.java)` (swap the `IPlayerManager` class as needed) | Use `ProxyCacheManager` for supported progressive HTTP(S) files. Platform decoding depends on the device. AliPlayer requires its SDK setup |
| Existing Exo2 plugin | `ManagerPlaybackEngine(context, Exo2PlayerManager::class.java, ExoPlayerCacheManager::class.java)` | Continue using the existing manager APIs |

The [adapter](../gsyVideoPlayer-java/src/main/java/com/shuyu/gsyvideoplayer/player/ManagerPlaybackEngine.java) owns its manager and leaves the global factory alone. Check `supportsPreload()` before offering candidate preloading. The demo menu includes Media3, IJK and Android MediaPlayer.

- **Preloading** is off by default. Set a positive duration for VOD. The current item must be ready and report its first frame before the controller requests one neighbor. Buffering takes priority. Call `setPreloadDurationMs(0)` on metered networks or under memory pressure. Leave preloading off for live streams.
- **Budget**. The demo requests 1.5 seconds. The backend targets up to 3 seconds and 8 MiB for the candidate and 6 to 12 seconds of streaming buffer for current playback. Progressive network loading checks its progress at allocator-segment intervals. Complete segments, file indexes and transport buffering may cause extra reads.
- **Disk caching** is independent and uses the `cache` option on `PlaybackItem`. Live and online manifests and HLS keys go to the origin. Media data can use the streaming cache. A complete download can be read separately. Partial downloads stay out of online playback. Closing the controller keeps disk data intact.
- **Identity**. Use the same item instance for preloading and takeover. Close the old controller and create a new queue when credentials or accounts change. Use versioned URLs for files replaced at the origin. Keep URLs and request headers out of logs.
