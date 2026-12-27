## GSYVideoPlayer playback architecture

[简体中文](GSYVIDEO_PLAYER_PROJECT_INFO.md) · [Short video feed guide](SHORT_VIDEO_EN.md) · [English Wiki](https://github.com/CarGuo/GSYVideoPlayer/wiki/Home-EN)

These diagrams describe **development source after v16.0.0**. The published `16.0.0` libraries already support playback sessions. Build the current source to use the new queue APIs, native Media3 feed backend and cache routing changes.

### Choose a playback entry point

Existing screens can keep `StandardGSYVideoPlayer` or the Compose host. A screen that owns a queue and its output can use `PlaybackController` directly. That controller gives the engine the selected item, a Surface and the requested playback state.

[![PlaybackController can use the existing player managers or the native Media3 feed backend. Existing views retain the manager path.](../img/readme/StructureChart2.svg)](../img/readme/StructureChart2.svg)

### One queue, two engine paths

[PlaybackController](../gsyVideoPlayer-base/src/main/java/com/shuyu/gsyvideoplayer/core/PlaybackController.java) and [PlaybackEngine](../gsyVideoPlayer-base/src/main/java/com/shuyu/gsyvideoplayer/core/PlaybackEngine.java) live in the base module. The host supplies a list of `PlaybackItem` objects and chooses the engine when it creates the controller.

| Engine | Ownership and behavior |
| --- | --- |
| [ManagerPlaybackEngine](../gsyVideoPlayer-java/src/main/java/com/shuyu/gsyvideoplayer/player/ManagerPlaybackEngine.java) | Owns an independent `GSYVideoBaseManager`. It selects one `IPlayerManager` for IJK, platform MediaPlayer, Exo2 or AliPlayer without changing the global factory. |
| [Media3FeedBackend](../gsyVideoPlayer-exo_player2/src/main/java/tv/danmaku/ijk/media/exo2/Media3FeedBackend.java) | Implements [PreloadingEngine](../gsyVideoPlayer-base/src/main/java/com/shuyu/gsyvideoplayer/core/PreloadingEngine.java). One ExoPlayer renders the current item. A `DefaultPreloadManager` can load one adjacent VOD item. |

[![PlaybackEngine connects to four IPlayerManager implementations through ManagerPlaybackEngine. Media3FeedBackend implements PreloadingEngine directly.](../img/readme/p2.svg)](../img/readme/p2.svg)

### Reuse a preloaded source when the page settles

Preloading starts disabled. For a VOD list, pass a positive duration to `setPreloadDurationMs()` when `supportsPreload()` returns true. The controller waits for the current item to be ready, playing on a valid output and past its first frame. It cancels the candidate while the current video buffers. `anticipate()` can change the preferred direction while the user drags.

[![After A renders its first frame, Media3 preloads B. Selecting B passes its media source to the same ExoPlayer.](../img/readme/session.svg)](../img/readme/session.svg)

When the host selects the same candidate `PlaybackItem`, `Media3FeedBackend` reuses the source registered with the preload manager. A new item instance starts a fresh request. Replace the item when the account, URL or headers change. Keep preloading disabled for live sources. The [short video feed guide](SHORT_VIDEO_EN.md) covers the host lifecycle and network policy.

### Where Media3 reads the bytes

The standard Exo2 integration and the native feed backend both create media sources through [ExoSourceManager](../gsyVideoPlayer-exo_player2/src/main/java/tv/danmaku/ijk/media/exo2/ExoSourceManager.java). Its built-in [Media3DataSourceRouter](../gsyVideoPlayer-exo_player2/src/main/java/tv/danmaku/ijk/media/exo2/Media3DataSourceRouter.java) selects one source for playback.

[![The HTTP proxy has its own store. Media3 routes online playlists and keys upstream, caches media separately and reads complete downloads offline.](../img/readme/p4.svg)](../img/readme/p4.svg)

- **Online playback.** Live playlists and HLS keys bypass the playback cache. Media segments and progressive byte ranges can use `exo-v2`. The HTTP proxy uses a separate `gsy-proxy-v2` directory.
- **Explicit offline downloads.** `gsy-download-v2` holds downloads in a separate scope for each set of request headers. Playback can read a complete download directly. A partial download cannot replace a prefix of the stream. HLS playback also checks that the selected playlists have ended and that their media, initialization ranges and required keys are available.
- **Preloading.** `cacheWithPlay` caches the current stream. A feed requests its next item separately. `CacheHelper.preCacheVideo()` operates on a byte range of one URI.

If your app uses **the published v16.0.0 SDK**, disable Media3 playback caching on live HLS sources to avoid reusing an outdated playlist.

### Existing View and Compose controls

1. The View path starts at `StandardGSYVideoPlayer`. Custom Compose controls use `GSYPlayerController` and `GSYComposeHostPlayer`. Both use `GSYVideoView`.
2. `GSYVideoViewBridge` carries playback commands. `GSYVideoManager` extends `GSYVideoBaseManager` and sends events to the active view through `GSYMediaPlayerListener`.
3. `GSYTextureRenderView` uses `GSYRenderView` to manage a TextureView, SurfaceView or GL renderer. The manager passes the output Surface to the backend.

[![The View hierarchy starts at FrameLayout. NormalGSYVideoPlayer and GSYComposeHostPlayer both extend StandardGSYVideoPlayer.](../img/readme/views.svg)](../img/readme/views.svg)

### Sessions and plug-in callbacks

v15 filtered stale callbacks by player and generation. Since v16.0.0 each accepted `prepare()` on `GSYVideoBaseManager` creates a `PlaybackSession`. `PlaybackSnapshot` exposes the identifiers for the current session and its operations. In the development source, [LegacyPlayerBinding](../gsyVideoPlayer-java/src/main/java/com/shuyu/gsyvideoplayer/LegacyPlayerBinding.java) initializes `IPlayerManager` and binds `IMediaPlayer` callbacks. The Exo2 adapter uses `IjkExo2MediaPlayer`. See [Engines and caching](https://github.com/CarGuo/GSYVideoPlayer/wiki/Playback-EN) for configuration.

[![GSYVideoView sends commands through GSYVideoViewBridge. GSYVideoBaseManager owns the session and returns events to the current listener.](../img/readme/classes.svg)](../img/readme/classes.svg)

| Action | Manager behavior |
| --- | --- |
| Enter fullscreen | A new Surface advances `outputId` while `sessionId` and `attemptId` stay the same. Moving the existing render view may preserve the output |
| Smart IJK fallback | An eligible retry switches to software decoding and advances `attemptId` in the same session |
| Seek to 10, 20 and 30 seconds | Each request advances `seekId`. If the first seek is pending, only the 30-second target stays queued |
| Replay on the same engine after completion | `playRound` advances so a late event from the previous round cannot end the replay |
| Prepare another video | Start a new session. The manager selects the engine and cache factories before queuing the request |

### Fullscreen output handoff

In this example the fullscreen view takes over callbacks and binds a new Surface. Moving an existing render view between windows may preserve the same output.

[![The fullscreen view takes over callbacks and binds a new Surface while retaining the player and playback session.](../img/readme/StructureChart3.svg)](../img/readme/StructureChart3.svg)

### Gradle projects and published artifacts

The demo app depends on the aggregate library and three optional modules. The Java module contains `ManagerPlaybackEngine`. The Exo2 module contains `Media3FeedBackend`.

[![The demo app builds an APK. Java provides the manager adapter and Exo2 provides the native Media3 backend.](../img/readme/project.svg)](../img/readme/project.svg)

The arrows below show the direct dependencies of the Maven artifacts. For a modular build, the dashed line shows which ABI artifacts can replace `gsyvideoplayer-ex_so`.

[![The aggregate library depends on Java, Exo2 and the native bundle. Java and Exo2 share the base playback interfaces.](../img/readme/p1.svg)](../img/readme/p1.svg)

### Playback features by layer

| Feature | Layer | Notes |
| --- | --- | --- |
| v16 session snapshots | Manager | Read the session, attempt and output IDs in `PlaybackSnapshot` to distinguish a new preparation from a window transition. |
| Custom Compose controls | Controller + View | `GSYPlayerController` connects custom controls to the playback view. See the [Compose guide](https://github.com/CarGuo/GSYVideoPlayer/wiki/Compose-EN). |
| Unified external subtitles | Video/UI layer | `GSYSubtitleController` and `GSYSubtitleView` render SRT/WebVTT by playback position; failures do not affect video playback. |
| WebVTT seek preview | Demo + preview provider | `PreViewGSYVideoPlayer` consumes `GSYVideoPreviewProvider`; thumbnail files and sprite coordinates come from the app or server side. |
| Screenshots | Render + Video layer | Render views capture the video frame; `StandardGSYVideoPlayer` adds composed screenshot APIs that include player UI. |
| GLSurfaceView effects | Render layer | GL renderers handle filters, textures, screenshots, and release; the demo restores the previous global render type on exit. |
| Multi-URL quality switching | Video + Manager layer | `SmartPickVideo` preloads the target URL with a temporary manager, syncs seek position, commits when ready, and falls back on failure. |
| Exo adaptive quality | Exo Manager layer | HLS master / DASH MPD use one media timeline; Media3 TrackSelector handles auto track selection, and fixed quality uses TrackSelectionOverride. |
| Keep last frame | Demo Video layer | `KeepLastFrameVideo` validates the business behavior without changing the base player's default completion state. |
| Player init failure handling | Manager + Player layer | `GSYVideoBaseManager` and each `IPlayerManager` route core creation/init exceptions into error callbacks and resource cleanup. |
| Exo cache and GIF cleanup | Cache + Utils layer | `ExoSourceManager` manages the Exo cache lifecycle, while `GifCreateHelper` cleans GIF generation state and temporary resources. |
| v14 multi-pass / LUT / animated effects | Render | GL thread owns FBOs, multi-size passes, extra textures and uTime; demos select/restore GL explicitly. |
| v14 foldables | Demo / View / Compose UI | WindowManager supplies posture; demos own fullscreen clone layouts, stable Compose Layout and hinge separation. |
| v14 session isolation | Manager | Player identity and session generation constrain callbacks, queued events and watchdogs; kernel work stays on existing workers. |
| v14 FFmpeg / TLS / audio | IJK Native | Matched three-ABI tuples implement protocol/audio/TLS repairs; Java Codec2 selection uses platform capabilities. |
| v14 Compose release/buffer/ratio | Controller + View | Separate detach/dispose, merge polled buffering and expose ratio refresh. |

See [RECENT_FEATURES_EN.md](RECENT_FEATURES_EN.md) for entry points, APIs, and regression checks.

### Customization

1. **Control playback.** Start with the [Player API](https://github.com/CarGuo/GSYVideoPlayer/wiki/Player-API-EN). Use `player.getCurrentPlayer()` to operate the visible player, including fullscreen and floating windows.
2. **Replace the layout.** Extend `StandardGSYVideoPlayer`, override `getLayoutId()` and keep the IDs of the controls you reuse. In `cloneParams(from, to)`, call the superclass method before copying your own state. See [SampleCoverVideo](../app/src/main/java/com/example/gsyvideoplayer/video/SampleCoverVideo.java).
3. **Change gestures and dialogs.** [EmptyControlVideo](../app/src/main/java/com/example/gsyvideoplayer/video/EmptyControlVideo.java) demonstrates `touchSurfaceMoveFullLogic` and `touchDoubleUp`. Override `showWifiDialog`, `showProgressDialog` or `showVolumeDialog` as needed.
4. **Handle fullscreen transitions.** Follow `startWindowFullscreen` and `resolveNormalVideoShow` in `GSYBaseVideoPlayer` to see how it creates a view, transfers the listener and restores the original view.
5. **Play multiple videos at once.** See [ListMultiVideoActivity](../app/src/main/java/com/example/gsyvideoplayer/ListMultiVideoActivity.java), [CustomManager](../app/src/main/java/com/example/gsyvideoplayer/video/manager/CustomManager.java) and [MultiSampleVideo](../app/src/main/java/com/example/gsyvideoplayer/video/MultiSampleVideo.java) for an example that assigns a separate manager to each stream.

[Media3 customizations](../app/src/main/java/com/example/gsyvideoplayer/exo) · [More examples](https://github.com/CarGuo/GSYVideoPlayer/wiki/Examples-EN) · [Report an issue](https://github.com/CarGuo/GSYVideoPlayer/issues)
