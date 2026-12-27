## GSYVideoPlayer 16.0.0 playback architecture

[简体中文](GSYVIDEO_PLAYER_PROJECT_INFO.md) · [English Wiki](https://github.com/CarGuo/GSYVideoPlayer/wiki/Home-EN)

### What changed in v16

v15 filtered stale callbacks by player and generation. In v16, each accepted `prepare()` starts a session that tracks decoder retries, video output, seeks and replays separately.

[![Fullscreen and IJK fallback keep the session for A. Selecting B starts a new one.](https://cdn.jsdelivr.net/gh/CarGuo/GSYVideoPlayer@461485134258ad456a4c80e2fa07b2227cde4055/img/readme/session.svg)](../img/readme/session.svg)

| Action | Manager behavior |
| --- | --- |
| Enter fullscreen | A new Surface advances `outputId` while `sessionId` and `attemptId` stay the same. Moving the existing render view may preserve the output |
| Smart IJK fallback | An eligible retry switches to software decoding and advances `attemptId` in the same session |
| Seek to 10, 20 and 30 seconds | Each request advances `seekId`. If the first seek is pending, only the 30-second target stays queued |
| Replay on the same engine after completion | `playRound` advances so a late event from the previous round cannot end the replay |
| Prepare another video | Start a new session. The manager selects the engine and cache factories before queuing the request |

Views, Compose and the four playback engines keep their existing entry points. `cacheWithPlay` caches the current stream. The vertical pager examples still prepare a video when its page is selected.

### From controls to video output

[![Playback manager, engines and video output shared by Views and Compose](https://cdn.jsdelivr.net/gh/CarGuo/GSYVideoPlayer@461485134258ad456a4c80e2fa07b2227cde4055/img/readme/StructureChart2.svg)](../img/readme/StructureChart2.svg)

1. **Handle input.** A View screen can use `StandardGSYVideoPlayer` directly. Custom Compose controls use `GSYPlayerController` to operate `GSYComposeHostPlayer`. Both paths reuse the playback logic in `GSYVideoView`.
2. **Manage the session.** The view requests playback through `GSYVideoViewBridge`. The default manager, `GSYVideoManager`, extends `GSYVideoBaseManager` and delivers events to the active view through `GSYMediaPlayerListener`.
3. **Select an engine and cache.** `IPlayerManager` controls the backend. `ICacheManager` integrates the cache. See [Engines and caching](https://github.com/CarGuo/GSYVideoPlayer/wiki/Playback-EN) for IJK, platform MediaPlayer, Media3 and AliPlayer.
4. **Bind the output.** `GSYTextureRenderView` uses `GSYRenderView` to manage a TextureView, SurfaceView or GL renderer. The manager passes the output Surface to the backend.

[Project structure](../img/readme/project.svg) · [View hierarchy](../img/readme/views.svg) · [Module dependencies](../img/readme/p1.svg) · [Playback engines](../img/readme/p2.svg) · [Cache directories](../img/readme/p4.svg)

### Manager and backend interfaces

`GSYVideoBaseManager` owns the `PlaybackSession` and runs player commands on the backend’s thread. Use `PlaybackSnapshot` to read state. `IPlayerManager.getMediaPlayer()` still returns `IMediaPlayer`. The Media3 integration adapts its events through `IjkExo2MediaPlayer`.

[![View, listener, session, engine and cache interfaces](https://cdn.jsdelivr.net/gh/CarGuo/GSYVideoPlayer@461485134258ad456a4c80e2fa07b2227cde4055/img/readme/classes.svg)](../img/readme/classes.svg)

### What changes in fullscreen

In this example, the fullscreen view takes over the running player and binds a new Surface. The `sessionId` and `attemptId` remain the same and `outputId` advances. Moving an existing render view between windows can reuse the same output.

[![The fullscreen view takes over callbacks and binds a new Surface](https://cdn.jsdelivr.net/gh/CarGuo/GSYVideoPlayer@461485134258ad456a4c80e2fa07b2227cde4055/img/readme/StructureChart3.svg)](../img/readme/StructureChart3.svg)

### Recent Features By Layer

Recent playback changes map to the existing architecture like this:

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
