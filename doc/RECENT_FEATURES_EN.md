# Recent Playback Features

This document summarizes recent demo and playback changes so maintainers can quickly find the entry points, APIs, and regression scope.

## Entry Points

| Feature | Demo entry | Main classes | Notes |
| --- | --- | --- | --- |
| [Adjacent item preloading](SHORT_VIDEO_EN.md) | `Short videos · Preload` | `PlaybackController`, `Media3FeedBackend` | Development source after v16.0.0. Preload one adjacent VOD item after the first frame and reuse its media source when selected. |
| WebVTT seek preview | `Open VIDEO` | `PreViewGSYVideoPlayer` | Uses a WebVTT thumbnail track, supporting standalone images and sprite crop coordinates. |
| Unified external subtitles | `Custom EXO subtitles`, `Common subtitles non-EXO` | `GSYSubtitleController`, `GSYSubtitleView` | SRT/WebVTT are parsed and rendered by the UI layer and can work across IJK, System, and Media3. |
| Keep last frame on completion | `Keep last frame` | `KeepLastFrameVideo` | Demo-level flag to keep the current render frame after natural playback completion. |
| Screenshot semantics | Filter and MediaCodec demos | `StandardGSYVideoPlayer`, `GSYRenderView` | Keeps video-only screenshots and adds composed player screenshots including UI. |
| GLSurfaceView effects and lifecycle | `Filter` | `DetailFilterActivity`, `GSYVideoGLView*Render` | Cleans up GL renderer lifecycle and adds filter, texture, multi-window, mask, and blur scenes. |
| Multi-URL quality switching | `Seamless switch` | `SmartPickVideo` | Keeps the two-manager approach and improves position sync, timeout, fallback, and temporary manager release. |
| Exo adaptive quality | `EXO adaptive quality` | `ExoAdaptiveTrackActivity`, `GSYExo2MediaPlayer` | Uses one HLS master playlist or DASH MPD and lets Media3 TrackSelector switch video tracks in one media timeline. |
| Graceful player init failure handling | Global capability | `GSYVideoBaseManager`, each `IPlayerManager` | Routes player creation/init failures through error callbacks and cleanup instead of crashing directly. |
| Exo cache lifecycle and GIF cleanup | Global capability | `ExoSourceManager`, `GifCreateHelper` | Tightens Exo cache open/release behavior and cleans GIF generation state more reliably. |
| DLNA/UPnP casting | `Cast Demo` | `CastCapability`, `JupnpDlnaProvider`, `JupnpDlnaSession`, `SampleCastControlVideo`, `CastDemoActivity` | The protocol-neutral SPI stays in core while optional `gsyvideoplayer-cast` supplies jUPnP 3.0.3 DLNA `AVTransport:1`; `SetAVTransportURI → Play → Seek` preserves the local position and an on-device Loopback Receiver supports end-to-end tests. |
| v14 GL pipeline/effects | Filter demo | `GSYVideoGLViewMultiPassRender`, `LookupEffect`, `BeautyEffect` | Multi-pass/pyramid/Bloom/LUT/animated effects; examples below. |
| Foldables | XML / Compose foldable entries | `FoldDetailActivity`, `FoldComposeActivity` | FLAT / BOOK / TABLETOP, hinges and fullscreen; 25 Compose entries. |
| Compose state/aspect ratio | Full-controls / cache demos | `GSYPlayerController` | Release, polled buffering and ratio API; see COMPOSE_USE.md. |

## v16.0.0 IJK

- Update all three [IJK libraries](IJK_FFMPEG6_NATIVE.md) together. The build retains FFmpeg n6.1.7 and OpenSSL 3.5.10 and fixes excessive loop delays, truncated HTTP reads and SoundTouch integer overflow.

## v15.0.0 IJK

- **IJK** now uses FFmpeg n6.1.7 and OpenSSL 3.5.10 on arm64-v8a, armeabi-v7a and x86_64. Update the player, SDL and FFmpeg libraries together.
- The update retains redirects during RTSP setup, handles large AudioTrack buffers on reopen and avoids repeated SoundTouch flushes on small timestamp changes.
- For extensionless HLS playlists, serve `application/vnd.apple.mpegurl`. Keep `find_stream_info=1` for MP4/MOV rotation metadata. See the [15.0.0 migration notes](UPDATE_VERSION_EN.md#v1500-2026-12-16).

## v14.1.0 state fixes

- `GSYPlayerController.snapshot.speed` / `stateFlow.speed` now share the current host configuration; each new `setUp` follows that builder's speed (#4267).
- The Java core preserves pause/resume intent during buffering, so late or repeated buffer notifications cannot prevent lifecycle resume (#4268).

See the [v14.1.0 release notes](UPDATE_VERSION_EN.md#v1410-2026-11-11) for native-library updates and the full changes.

## v14.0.0 commit coverage

See [V14_RELEASE_REVIEW.md](V14_RELEASE_REVIEW.md) for every one of the 27 commits in `v13.2.1..v14.0.0`.

## Historical v13.0.0 commit reference

Recent commits map to the docs like this:

| Commit | Documentation coverage |
| --- | --- |
| `Add Exo adaptive quality demo and docs` | `README*`, `USE*`, `RECENT_FEATURES*`, `UPDATE_VERSION*`, `ARCHITECTURE.md`, `GSYVIDEO_PLAYER_PROJECT_INFO*` |
| `Harden smart quality switching` | Multi-URL quality switching section, architecture layer table, regression checklist |
| `Harden GL renderer lifecycle and demo` | GLSurfaceView effects section, architecture layer table, regression checklist |
| `Fix screenshot callbacks and composed capture` | Screenshot section, composed screenshot APIs, architecture layer table |
| `Add keep last frame demo` | Keep-last-frame section, entry table, regression checklist |
| `feat: add unified subtitle support` | Unified subtitles section, `SUBTITLE_CN.md`, entry table, regression checklist |
| `Add WebVTT seek preview support` | WebVTT seek preview section, entry table, regression checklist |
| `Handle player init failures gracefully` | Graceful player init failure handling entry, changelog |
| `Improve Exo cache lifecycle and GIF cleanup` | Exo cache lifecycle and GIF cleanup entry, changelog |

## Documentation Coverage

Recent playback feature notes are covered in:

- `README_CN.md` / `README.md`: top-level feature summary and recent feature links.
- `doc/USE.md` / `doc/USE_EN.md`: demo entry points and core APIs.
- `doc/UPDATE_VERSION.md` / `doc/UPDATE_VERSION_EN.md`: complete published-version changelogs.
- `doc/ARCHITECTURE.md`: layer ownership across UI, Manager, Render, and Exo manager.
- `doc/GSYVIDEO_PLAYER_PROJECT_INFO.md` / `doc/GSYVIDEO_PLAYER_PROJECT_INFO_EN.md`: recent feature mapping in the project structure guide.
- `doc/SUBTITLE_CN.md`: unified subtitle guide.
- `doc/KEEP_LAST_FRAME.md` / `doc/KEEP_LAST_FRAME_EN.md`: keep-last-frame guide.
- `doc/RECENT_FEATURES.md` / `doc/RECENT_FEATURES_EN.md`: full recent feature overview, APIs, and regression checklist.

The existing demo features above are organized by document topic. For the v14.0.0 native-library, ABI and toolchain migration, see the notes below and the build, dependency, publishing, decoder and FAQ guides.

## v14.0.0 GL pipeline and new effects

[DetailFilterActivity.java](../app/src/main/java/com/example/gsyvideoplayer/DetailFilterActivity.java) exposes multi-pass Gaussian, pyramid blur, Bloom and LUT under render scenes, and Beauty, Glitch, CRT and analog-TV interference under filters. Select `GSYVideoType.GLSURFACE` before creating the rendering view.

| Effect | API | Integration |
| --- | --- | --- |
| Multi-pass Gaussian | `GaussianBlurMultiPassEffect(radius)` | `GSYVideoGLViewMultiPassRender` + `setCustomGLRenderer` |
| Kawase pyramid | `IterativeBlurPyramidEffect(levels)` | Same renderer, per-pass output scaling |
| Bloom | `BloomEffect(levels, threshold, knee, intensity)` | Same renderer, bright extraction and original-scene composition |
| LUT | `LookupEffect(assetPath, intensity)` | `setEffectFilter`; 512x512 / 8x8 tiled 64³ LUT |
| Beauty | `BeautyEffect(smoothLevel, whiteLevel)` | `setEffectFilter`; edge-preserving smoothing and warm whitening |
| Animated effects | `GlitchEffect` / `CrtEffect` / `OldTvSignalEffect` | `setEffectFilter`; renderer-bound `uTime` |

```java
// Select GL before creating the rendering view; restore the prior type on exit.
GSYVideoType.setRenderType(GSYVideoType.GLSURFACE);
GSYVideoGLViewMultiPassRender render = new GSYVideoGLViewMultiPassRender();
render.setMultiPassEffect(new GaussianBlurMultiPassEffect(6.0f));
player.setCustomGLRenderer(render);
```

The renderer performs OES-to-2D conversion, FBO ping-pong and multi-size buffer pooling. `GSYVideoGLViewMultiPassInterface` defines passes, `GSYVideoGLViewPyramidInterface` controls output scale, and `GSYVideoGLViewCompositeInterface` exposes original-scene sampling. The GL thread owns resource creation, binding, switching and release.

The three sample LUT PNGs are [demo assets](../app/src/main/assets/lut), rather than default player-AAR assets. Copy the required LUT to your own app assets before calling `new LookupEffect("lut/teal_orange.png", 1.0f)`. `TextureShaderInterface` manages the additional texture lifecycle.

Implementation and historical validation records: [FBO](https://github.com/CarGuo/GSYVideoPlayer/blob/9d37a8f885c7c5d1de9390a0c1d0e62eb417b1e0/doc/FBO_MULTIPASS_FIRST_CARD_PLAN.md), [pyramid](https://github.com/CarGuo/GSYVideoPlayer/blob/9d37a8f885c7c5d1de9390a0c1d0e62eb417b1e0/doc/PYRAMID_ITERATIVE_BLUR_PLAN.md), [Bloom](https://github.com/CarGuo/GSYVideoPlayer/blob/9d37a8f885c7c5d1de9390a0c1d0e62eb417b1e0/doc/BLOOM_FIRST_CARD_PLAN.md), [LUT](https://github.com/CarGuo/GSYVideoPlayer/blob/9d37a8f885c7c5d1de9390a0c1d0e62eb417b1e0/doc/LUT_COLOR_GRADING_FIRST_CARD_PLAN.md), [beauty](https://github.com/CarGuo/GSYVideoPlayer/blob/9d37a8f885c7c5d1de9390a0c1d0e62eb417b1e0/doc/BEAUTY_FIRST_CARD_PLAN.md), [Glitch/CRT](https://github.com/CarGuo/GSYVideoPlayer/blob/9d37a8f885c7c5d1de9390a0c1d0e62eb417b1e0/doc/GLITCH_FIRST_CARD_PLAN.md), [analog TV](https://github.com/CarGuo/GSYVideoPlayer/blob/9d37a8f885c7c5d1de9390a0c1d0e62eb417b1e0/doc/OLDTV_SIGNAL_FIRST_CARD_PLAN.md).

## v14.0.0 foldables and Compose

- Main-screen XML / Compose foldable entries open [FoldDetailActivity](../app/src/main/java/com/example/gsyvideoplayer/FoldDetailActivity.java) / [FoldComposeActivity](../app/src/main/java/com/example/gsyvideoplayer/compose/host/FoldComposeActivity.kt); the Compose demo is also entry 25 in the Compose list.
- WindowManager 1.3.0 `FoldingFeature` selects BOOK side-by-side, TABLETOP stacked and FLAT layouts with actual hinge-sized separation. XML fullscreen uses dedicated posture layouts; stable Compose Layout preserves player-node identity.
- Reapply layout after rotation/unfold and support fullscreen/Back handling. Opt-in `extra_posture=0/1/2` injects FLAT/BOOK/TABLETOP for testing; absent extras use real posture. Injected layouts do not qualify physical folding sensors.
- See [COMPOSE_USE.md](COMPOSE_USE.md) for `detachHost` / `dispose` release, polled buffering, dynamic aspect ratio and IJK/EXO cache examples. There are now **25** runnable Compose demos.

## v14.0.0 native playback and build

See the [full changelog](UPDATE_VERSION_EN.md#v1400-2026-10-10) for FFmpeg n5.1.10 / OpenSSL 3.5.9 audio, Codec2, RTSP and TLS/HLS repairs, the three-ABI migration and Gradle/AGP/R8 upgrades. The ARMv7 TLS crash is repaired; v14.0.0 results and all 27 commits are in the [release audit](V14_RELEASE_REVIEW.md). Evaluate runtime evidence against the corresponding library identity.

## WebVTT Seek Preview

Seek preview no longer extracts many frames from the original video on the client. The app can use a generated WebVTT thumbnail track. Each cue can point to a separate image or a sprite region:

```text
WEBVTT

00:00:00.000 --> 00:00:05.000
thumbs.jpg#xywh=0,0,160,90
```

Main API:

```java
player.setOpenPreView(true);
player.setPreviewVttUrl("https://example.com/thumbs.vtt");
```

Library classes include `GSYVideoPreviewVttParser`, `GSYVideoPreviewProvider`, and `GSYVideoPreviewFrame`.

## Unified External Subtitles

External subtitles are now a UI overlay capability instead of a Media3-only media source merge. `GSYSubtitleController` loads, parses, and refreshes SRT/WebVTT subtitles by playback position. Failures clear the subtitle view but do not interrupt video playback.

Basic usage:

```java
GSYSubtitleSource source = new GSYSubtitleSource.Builder("https://example.com/subtitle.srt")
    .setMimeType(GSYSubtitleMime.APPLICATION_SUBRIP)
    .setLanguage("zh")
    .setLabel("Chinese")
    .setDefault(true)
    .build();

videoPlayer.setSubtitleSource(source);
videoPlayer.setSubtitleEnabled(true);
```

See [SUBTITLE_CN.md](SUBTITLE_CN.md) for the detailed Chinese subtitle guide.

## Keep Last Frame

`KeepLastFrameVideo` is a demo-level implementation. It overrides the natural completion UI transition and keeps the render view instead of returning to the cover immediately. See [KEEP_LAST_FRAME_EN.md](KEEP_LAST_FRAME_EN.md) for details.

```java
keepLastFrameVideo.setKeepLastFrameWhenComplete(true);
```

This is not a global default. Before moving it into base components, confirm the app's cover policy, surface release policy, and replay behavior.

## Screenshots

Existing video-only screenshot APIs stay unchanged:

```java
player.taskShotPic(listener);
player.saveFrame(file, listener);
```

Composed player screenshots include the video frame and player UI:

```java
player.taskShotPicWithView(listener);
player.saveFrameWithView(file, listener);
```

Current fixes:

- SurfaceView PixelCopy now reports every failure path through `null` or `success=false`.
- TextureView, SurfaceView, and GLSurfaceView save callbacks now reflect the actual file write result.
- Composed screenshots capture the video frame first and then draw player UI over it, which is useful for subtitle overlays and controls.

## GLSurfaceView Effects

GL changes are mainly in `DetailFilterActivity` and `GSYVideoGLView*Render`:

- The demo switches to `GSYVideoType.GLSURFACE` while active and restores the previous render type on exit.
- `GSYVideoGLViewBaseRender` and `GSYVideoGLViewSimpleRender` have safer release and screenshot callbacks.
- The `Filter` demo covers regular filters, texture watermark, multi-window playback, image mask, and blurred background scenes.

## Multi-URL Quality Switching

`SmartPickVideo` still targets multiple standalone URLs, such as separate quality URLs or next-episode URLs. It is not standard HLS/DASH ABR. It preloads the target URL with a temporary manager, seeks to the current playback position, and commits when ready.

Current hardening:

- Records the latest playback position to avoid jumping back to 0.
- Adds seek tolerance, retry, and timeout protection.
- Falls back to the original playback and releases the temporary manager on failure.

If the server can provide an HLS master playlist or DASH MPD, prefer the Exo adaptive quality demo below.

## Exo Adaptive Quality

The `EXO adaptive quality` demo uses one HLS master URL or one DASH MPD URL. Exo/Media3 can use multiple bitrate tracks in the same track group for adaptive playback.

Built-in test streams:

- HLS master: `https://test-streams.mux.dev/x36xhzz/x36xhzz.m3u8`
- DASH MPD: `https://dash.akamaized.net/envivio/EnvivioDash3/manifest.mpd`

New APIs:

```java
GSYExoVideoManager.instance().getVideoTrackInfoList();
GSYExoVideoManager.instance().clearVideoTrackOverride();
GSYExoVideoManager.instance().setVideoTrackOverride(groupIndex, trackIndex);
```

Notes:

- `Auto` lets TrackSelector pick tracks based on bandwidth, buffer, and device capability.
- Fixed quality uses `TrackSelectionOverride` for a specific video track.
- Clearing the override restores adaptive playback.

## Graceful Player Init Failures

Player initialization hardening is mainly in `GSYVideoBaseManager` and each core `IPlayerManager`. When IJK, System, Exo, or AliPlayer creation/init fails, the flow tries to report `onError` and release resources instead of throwing directly into the app.

There is no standalone demo entry for this global safety behavior. Regression should cover invalid URLs, missing codec capability, or intentionally failed init paths and verify the app enters the error state without crashing.

## Exo Cache Lifecycle And GIF Cleanup

`ExoSourceManager` now handles Exo cache open/reuse/release more carefully to reduce stale resource risks. `GifCreateHelper` also cleans temporary state more reliably after GIF creation finishes, fails, or is cancelled.

There is no standalone entry for this capability. Regression should cover Exo cache playback, leaving and re-entering a page, and GIF creation/failure paths in the filter demo.

## Regression Checklist

Run at least:

```bash
./gradlew :gsyVideoPlayer-java:testDebugUnitTest :app:assembleDebug
adb install -r app/build/outputs/apk/debug/app-debug.apk
```

Manual checks:

- `Open VIDEO`: drag the seek bar and confirm WebVTT preview frames appear.
- `Custom EXO subtitles`, `Common subtitles non-EXO`: local SRT, local VTT, and network SRT can switch; failures do not stop playback.
- `Keep last frame`: toggle the flag and confirm completion keeps the last frame or returns to cover.
- `Filter`: switch filters and GL scenes; playback, screenshots, and GIF creation should not crash.
- `Seamless switch`: switch multiple URLs and confirm it does not jump back to 0.
- `EXO adaptive quality`: HLS and DASH play, tracks are listed, and auto/fixed quality switching works.
- Playback failure and init exceptions: confirm they route to error callbacks and do not crash the app.
- Exo cache and GIF: confirm exit/re-enter/failure paths clean resources.
- `Cast Demo`: pick a DLNA device and confirm the local player collapses into a remote-control overlay; on disconnect the local player resumes at the last known remote position. Enable the `Loopback Receiver` for TV-less smoke tests.

## DLNA/UPnP Casting

The protocol-neutral cast SPI remains in `gsyVideoPlayer-java`. Starting with 13.2.1, the default
jUPnP 3.0.3 DLNA `AVTransport:1` implementation is supplied by the optional
`gsyvideoplayer-cast` module. The three SPI interfaces are:

- `CastCapability` — entry point, obtained via `GSYVideoBaseManager.getCastCapability()`.
- `CastProvider` — protocol SPI registered with `CastCapability`; the optional module supplies the default `JupnpDlnaProvider`.
- `CastSession` — a single cast session lifecycle: `setMediaItem(CastMediaInfo)` → `play/pause/stop/seekTo` → `release()`.

Casting from a mid-playback position:

```java
CastCapability cast = GSYVideoManager.instance().getCastCapability();
cast.registerProvider(new JupnpDlnaProvider());
cast.addListener(castListener); // onDeviceListChanged / onSessionStateChanged / onError
cast.startDiscovery(context.getApplicationContext());

// When the user picks a device:
long localPositionMs = videoPlayer.getCurrentPositionWhenPlaying();
CastMediaInfo media = new CastMediaInfo(url, title, "video/mp4", /*durationMs*/ 0L, localPositionMs);
cast.connect(selectedDevice, new CastProvider.ConnectCallback() {
    @Override public void onConnected(CastSession session) {
        session.addListener(sessionListener);
        session.setMediaItem(media); // SetAVTransportURI → Play → Seek(localPositionMs)
    }

    @Override public void onError(Throwable error) { /* show the connection error */ }
});

// When the user ends casting or the screen is destroyed, stop the receiver before cleanup.
CastSession active = cast.getActiveSession();
if (active != null) active.stop();
cast.disconnect();
cast.stopDiscovery();
```

Demo: `MainActivity` exposes a dedicated `Cast Demo` entry (`CastDemoActivity`) that provides both the DLNA device picker and the Loopback Receiver toggle. The demo player `SampleCastControlVideo` collapses into a remote-control overlay once casting succeeds — the local surface and audio are released, and the local player resumes at the last known remote position after disconnect.

On-device Loopback Receiver:
- `DevReceiverService` runs in a dedicated `:dlna` process and registers a jUPnP `LocalDevice` (`urn:schemas-upnp-org:device:MediaRenderer:1`) together with `LoopbackAvTransportService` + `LoopbackRenderingControlService`.
- `CastReceiverFloatingWindow` renders the incoming stream in a SYSTEM_ALERT_WINDOW floating window (`CastReceiverPlayer` embeds an IJK kernel).
- `getPositionInfo` / `getTransportInfo` report real progress and state, so the sender's 1 Hz polling shows the actual remote position.
- Service ↔ Activity state changes are synchronised via `setPackage` private broadcasts (`ACTION_STATE_READY` / `ACTION_STATE_STOPPED` / `ACTION_STATE_ERROR`). `RECEIVER_NOT_EXPORTED` is applied on Android 13+.

Dependency toggle: add `io.github.carguo:gsyvideoplayer-cast:16.0.0` when DLNA is required. The
artifact exposes the tested jUPnP/Jetty set and declares its real `minSdk 26`. The default player
does not include Jetty and keeps its API 23 floor (see [DEPENDENCIES_EN.md](DEPENDENCIES_EN.md)).

See [CAST_FEATURE_PLAN.md](CAST_FEATURE_PLAN.md) and [CAST_TEST_PLAYBOOK.md](CAST_TEST_PLAYBOOK.md) for the capability goals and pass/fail criteria.
