# Changelog

[中文](UPDATE_VERSION.md) · [Guides](GSYVIDEO_PLAYER_PROJECT_INFO_EN.md)

<a id="v17"></a>

## 17.0.0 source tree · Breaking changes

> **Existing aggregate users can keep the same dependencies.** Once 17.0.0 is available on your channel, update the version and keep the same repository, group and artifact names. Existing View, builder and Compose screens use the new core without creating a session manually. See the [migration guide for 15 and 16](MIGRATION_17_EN.md) and the exceptions below.

### Before upgrading

- `gsyvideoplayer-cast` now depends on `gsyvideoplayer-core`. Apps that imported standard widgets through the cast module must add `gsyvideoplayer-java` or the aggregate explicitly.
- The standalone IJK artifacts `gsyvideoplayer-armv5` and `gsyvideoplayer-x86` have been removed. The aggregate includes `gsyvideoplayer-ex_so` at runtime for `arm64-v8a`, `armeabi-v7a` and `x86_64`.
- `AnimatedGifEncoder.setTransparent(-1)` now makes white transparent. Call `clearTransparent()` to disable the color key.

### Architecture and playback

[PlaybackController](USE_EN.md) owns playback, queue, focus and video output. Screens can implement shared features across engines.

- The [four engines](ENGINES_17_EN.md) create independent players. Higher-level widgets bind through a session. See [API migration](MIGRATION_17_EN.md) for existing consumers.
- The [vertical feed](SHORT_VIDEO_EN.md) uses native Media3 preloading and one independent candidate for System, IJK and Ali. The [offline interface](CACHE_EN.md) separates download from playback.
- Existing `ProxyCacheManager` screens keep `gsy-proxy-v2`. Independent System, IJK and AliPlayer engines use `gsy-proxy-v3` for default proxy caching. If switching paths, check offline availability with `inspect` and download missing content as needed.
- [Video effects](EFFECTS_EN.md) use pluggable outputs and media time. [CastRoute](CAST_TEST_PLAYBOOK_EN.md) attaches to a session.
- AliPlayer moves from 7.5.0-full to 7.20.0-full. Configure a license for the host application.
- IJK updates `libijkplayer.so` for all three ABIs. Switching SoundTouch modes could stall playback when the first audio samples fell below the AudioTrack startup threshold. The shared manager also preserves the initial audio mode unless explicitly changed. FFmpeg n6.1.7, OpenSSL 3.5.10 and SDL are unchanged from 16.0.0. Check the [native manifest](IJK_FFMPEG6_NATIVE.md#files) for stale binaries in the app package.
- [Device tests](DEVELOPMENT_EN.md) and the [regression matrix](REGRESSION_17_EN.md) describe validation. Assess release readiness against the actual candidate builds and device results.

## Released versions

<a id="v16"></a>
<a id="v1600-2026-12-26"></a>

### v16.0.0 (2026-12-27)

#### Upgrading from v15

1. Align all GSY modules to `16.0.0`. For the Maven Central aggregate, use `implementation("io.github.carguo:gsyvideoplayer:16.0.0")`. For Compose, add `implementation("io.github.carguo:gsyvideoplayer-compose:16.0.0")`. Core modules require API 23. Optional DLNA requires API 26.
2. The aggregate includes `ex_so`. Modular IJK users should choose either `ex_so` or [individual ABI artifacts](https://github.com/CarGuo/GSYVideoPlayer/blob/v16.0.0/doc/DEPENDENCIES_EN.md). Check for stale copies in `jniLibs`. The 64-bit libraries passed 16 KiB ELF alignment checks. Verify your final APK and other SDKs as well.
3. Review headers, IJK initialization, Compose startup seeks and custom players below. Exercise authenticated playback, source changes, background transitions and fullscreen in a minified release build.

#### Key refactoring & fixes

- Replace IJK, SDL and FFmpeg together on all three ABIs. The [patched native bundle](https://github.com/CarGuo/GSYVideoPlayer/blob/v16.0.0/doc/IJK_FFMPEG6_NATIVE.md) retains FFmpeg n6.1.7 and OpenSSL 3.5.10, shortens excessive waits at loop boundaries and fixes integer overflow in SoundTouch.
- On Android 8.0 and later, visible hardware-accelerated views with the system backend and stock TextureView bind the video output before playback starts. Adding video after starting audio could cause an implicit seek followed by repeated late frames. Audio-only hosts can still start without a video surface.
- Hosts receive availability for a pre-bound output after it has a nonempty layout. Opening fullscreen in the playing callback transfers the initial seek and network listener to the same session in its new window. Release or source changes invalidate the old callbacks.
- The system player can move its existing TextureView buffer queue between windows. A recreated SurfaceView still binds its output again. Permanent audio focus loss follows the current owner of the same playback.
- Detail and list ads check content ownership, manual pause and fullscreen state on foreground return. Delayed ad requests expire when a row is reused.
- Direct reuse of an older proxy instance rechecks the URL, headers and directory. Media3 prefetch uses one header snapshot for the cache key and HTTP request.


1. **`PlaybackSession` & read-only snapshots (S01–S14)**
   - Every `prepare` owns a dedicated `PlaybackSession` that freezes factories, headers, options, speed, and MediaCodec flags.
   - Added `GSYVideoBaseManager.getPlaybackSnapshot()` and Compose `controller.playbackSnapshot` exposing `sessionId`, `attemptId`, `outputId`, `playRound`, `seekId`, `eventSeq`, `phase`, `playRequested`, `suppressions`, `actualPlaying`, `waitingFor`, `totalWaitingMs`, and `hardwareDecoderObserved` (no URLs or headers).
   - Added paired per-manager `GSYVideoManager.instance().setPlaybackFactories(playerClass, cacheClass)` (`null, null` restores globals). Active sessions are isolated from global mutations and neighboring list-item bindings.
   - A seek has its own `seekId`. Backends without numbered callbacks serialize seeks and coalesce intermediate targets. Replay advances `playRound`. Wait for `releaseMediaPlayer(callback)` to confirm release before quitting a custom thread. Queue failure reports `-193` without releasing an engine from a foreign thread.
   - The builder checks candidate list identity before applying it. Compose starts accepted media only and retains the last request during a window transition. Release or source replacement in a click callback cancels that action. A speed change issues one backend command.
2. **Multi-engine & Cast contracts (E01–E07, T01–T04)**
   - Media3 (`IjkExo2MediaPlayer`) decouples `onPlaybackStateChanged` from `onPlayWhenReadyChanged(playWhenReady, reason)` so focus loss or remote reasons are no longer reported as buffering or completion.
   - `Exo2PlayerManager` and `AliPlayerManager` forward `setSpeedPlaying` to `setSpeed`; `Exo2PlayerManager` allocates `PlaceholderSurface` lazily; `AliMediaPlayer.seekTo` clamps out-of-range targets or notifies completion instead of dropping silently.
   - `getNetSpeed()` is uniformly reported in **B/s** across all engines (Media3 measures per-instance network transfer; System samples UID RX bytes).
   - Discovery callbacks belong to one scan. Control writes are serialized. A failed position query cannot invalidate a successful playback status. The demo waits for a confirmed stop and a foreground host before resuming locally. Manual IP selection requires exactly one discovered device.
3. **Cache, header isolation & offline export (N01–N11)**
   - Proxy, streaming, and retained downloads move to isolated **`gsy-proxy-v2`**, **`exo-v2`**, and **`gsy-download-v2`** subdirectories, scoped by SHA-256 header fingerprint with `null` keys/values filtered out.
   - A subscription reuses a healthy writer and can replace a failed one once requests drain. Continuations and direct seeks validate the strong ETag and known length. Chunked 206 responses must match the advertised range. An unknown total requires a later response confirming EOF.
   - UI-thread `cachePreview` reads memory. Warm cold entries with `probeCacheAsync`. Cleanup or eviction invalidates old callbacks. Stale hits cannot bypass mobile-data confirmation for direct playback or manifests.
   - Media3 separates playback cache from retained downloads. Run `CacheHelper.inspect` off the UI thread. Export uses one complete copy. Gaps fail offline and trigger a full network read if allowed. MP4 validation checks a video track, sample tables or fragments, and media data before publication.
   - IJK inspects `content://` descriptors. Files and slices support random access. Pipes, including those with a declared length, use the stream reader with a bounded rewind window. Media3 accepts both `assets://dir/file` and `assets:///dir/file`. For extensionless HLS and DASH, `setOverrideExtension` accepts `m3u8`, `.m3u8`, `mpd` and `.mpd`.
   - `ListGSYVideoPlayer` drops its queue after accepting a single source, including lazy setup. Rejected requests preserve the queue. Compose clamps positive `seekRelative` offsets before adding them to avoid wrapping to the beginning.
   - `RawDataSourceProvider` handles both 2-slash and 3-slash `assets://` URIs; `StreamDataSourceProvider` spools into an unlinked disk ring buffer (default 512 MiB).
4. **Rendering, capture, GIF, subtitles & Compose (R01–R06, U01–U08)**
   - `createGif` preserves input frames and avoids upscaling. Live capture samples for up to 60 seconds. Each staging file is capped at 64 MiB including the trailer. Oversized frames roll back to the last complete frame. Publishing needs separate space.
   - `FileUtils.SHOT_WRITER` and `GSYSurfaceView.COPIER` use `corePoolSize=1` with `allowCoreThreadTimeOut(true)` to prevent spurious `RejectedExecutionException`.
   - `GSYSubtitleController` schedules via media-clock boundary lookup (16ms floor); `GSYSubtitleLoader` supports `assets://` / `file:///android_asset/` and strips custom headers across cross-origin redirects (4 MiB / 100k cue limits).
   - Compose detachment pauses inline playback and retains the host for disposal. The original and fullscreen views share an entry record so normal exit and release during animation restore system bars once and remove the overlay.
5. **R8 Full Mode, toolchain & dependency isolation (B01–B08)**
   - The base AAR protects IJK JNI entry points including `IjkMediaException` and `FFmpegApi`. The Java AAR keeps constructors used by window transitions and public no-arg constructors used by factories. Keep classes loaded by name in your app. Test a minified build before removing broad legacy `-keep` and `-dontwarn` rules.
   - This repository uses Gradle `9.6.0`, AGP `9.5.3`, Kotlin `2.2.10` and R8 `9.5.29`. `gsyvideoplayer-exo2` brings in `media3-cast` at runtime with Cast Framework 22.1.0. Apps importing Google Cast APIs must declare their own SDK dependency. See [verification](https://github.com/CarGuo/GSYVideoPlayer/blob/v16.0.0/doc/DEVELOPMENT_EN.md).

#### Breaking changes & migration guide

| Area | Legacy usage (≤ 15.0.0) | 16.0.0 migration |
|---|---|---|
| **Headers & accounts** | Global headers or changing headers after setup | Writing `ProxyCacheUserAgentHeadersInjector.mMapHeadData` no longer injects headers. Supply headers before each setup, even for the same URL. A rejected plain View setup retains staged headers only for a retry at that URL. Explicit, lazy, Builder and playlist calls own their headers, including an empty set. Compose consumes `setHeaders` once. |
| **IJK network recovery** | The hook could grant repeated retries. Truncation could trigger a replay. | A terminal read error stops even a looping stream. Use `ijkhttphook:` with stable, range-capable media and a strong ETag. The default callback allows one eligible retry per player. Explicit FFmpeg reconnect options take precedence. Configure a timeout and handle errors. See [recovery checks](https://github.com/CarGuo/GSYVideoPlayer/blob/v16.0.0/tests/r8-consumer/DEVICE.md). |
| **IJK initialization** | Casting or checking `instanceof IjkMediaPlayer` directly | The IJK init callback now tracks channel levels through a proxy, so `player instanceof IjkMediaPlayer` (Kotlin `is IjkMediaPlayer`) evaluates to `false`. Change volume through its `player.setVolume` or `IPlayerManager.setVolume`. Use `IPlayerInitSuccessListener.unwrap(player)` for IJK-specific methods, or register `IPlayerInitSuccessListener.withRawPlayer(oldListener)` for existing casts/checks. Direct native volume writes after unwrapping cannot be read back. |
| **Quality change** | Assuming only the active engine invokes the initializer | A candidate from `tmpInstance` follows changes to its source initializer until it sets its own listener (including null) or takes over. After handoff it keeps that registration. Use the callback argument to identify the engine during preparation. |
| **Google Cast** | Importing Cast classes through the aggregate | For Media3 Cast, add `implementation("androidx.media3:media3-cast:1.10.1")`. Cast Framework 22.1.0 contains Kotlin 2.1 metadata, so select a compatible compiler for direct use. The separate DLNA module is unaffected. |
| **Compose output handoff** | Reconfiguring the same video on return from detail | Keep one controller and move `GSYPlayerSurface`. Call `setUp` when the media changes. User pause remains distinct from host suspension. |
| **Cache directories** | `video-cache/`, `exo/` | On the UI thread `clearAllDefaultCache(context)` asynchronously clears identifiable entries for the selected backend. Unknown files and independent downloads are retained. Upgrade Java and proxy modules together |
| **Lifecycle pause/resume** | `GSYVideoManager.onPause()` / `onResume()` | For Activities not extending `GSYBaseActivityDetail`, migrate to `player.getCurrentPlayer().onHostPause()` / `onHostResume()` to preserve manual pauses |
| **Audio focus CanDuck** | No-op | Built-in players multiply the requested channel levels by 0.2. Use `IPlayerManager.setVolume` so changes during mute or ducking survive focus gain. Players without tracked gain, custom initializers with unknown levels and `setPauseWhenAudioDucked(true)` use pause. |
| **Mute** | Shared mute for list items | Use `setMuteWhenInline(true)` for lists, `setSessionMuted(true)` after prepare for the current session and `setNeedMute` for a persistent preference |
| **Custom `IjkExo2MediaPlayer`** | Overriding `prepareAsyncInternal()` | Override `createTrackSelector()` / `bindMediaSource(ExoPlayer)` instead |
| **Custom `GSYVideoView`** | Overriding `startPrepare()` | Override `prepareSource(GSYVideoViewBridge, Map)` instead |
| **Custom `GSYVideoBaseManager`** | Calling `playerManager.xxx()` directly | Use `setDisplayOutput(Surface, Object)`, `executePlayerCommand(...)`, and `postSourceEvent(...)`. `HANDLER_PREPARE` still requires a `GSYModel` in `msg.obj`. After release, `getPlayer()`, `getCurPlayerManager()` and `getCurCacheManager()` can return `null`. Wait for `releaseMediaPlayer(callback)` to confirm success across threads. |
| **`ListGSYVideoPlayer` models** | Casting `mUriList.get(pos)` to custom subclass | Override `copyPlaylistItem(GSYVideoModel)` to preserve subclass type/fields |
| **Media3 export & GIF** | Four-argument `export` and automatic frame deletion | The four-argument overload can use the network. For offline-only export call `Media3CacheExportUtils.export(context, url, cacheDir, headers, targetFile, false, callback)`. Clean up temporary input frames after `createGif`. |
| **Compose options** | Mixing controller setters with Builder calls | Both `setUp(url)` and `setUp(builder)` inherit looping, preload, extension, pause cover and audio focus settings. Explicit Builder values including `false` and `null` replace and clear the corresponding controller defaults. |
| **Compose startup seek** | Reusing the previous startup position | `setSeekOnStart(ms)` applies once. While queued, preparing or paused after preload it belongs to that request and expires on source change. Before setup or after playback starts it applies to the next setup. Pass `0` to cancel. Use `seekTo` to seek immediately. |
| **Compose `setCachePath`** | Updating pending options | Set the directory before setup. Subsequent requests reuse it until changed or cleared with `null`. Queued and active requests retain their original paths. |
| **Aliyun network speed** | Converting `getNetSpeed()` from bits per second | The result is now in B/s. Remove any division by eight. Initial and reset values are zero. |
| **3-ABI & RTMP** | Omitting `abiFilters` | `gsyvideoplayer-rtmp` keeps `x86` while `ex_so` ships 3 ABIs; set `ndk { abiFilters "arm64-v8a", "armeabi-v7a", "x86_64" }` when using the default bundle |

See [Development & Verification](https://github.com/CarGuo/GSYVideoPlayer/blob/v16.0.0/doc/DEVELOPMENT_EN.md) for detailed test coverage and remaining device validation items.

<a id="v15"></a>

### v15.0.0 (2026-12-16)

The IJK backend moves to **FFmpeg n6.1.7 and OpenSSL 3.5.10**. When upgrading from `v14.1.0`, set all GSY modules to `15.0.0`. Java and Compose APIs, backend selection and Android minimum SDKs are unchanged.

#### Native changes

- [#4273](https://github.com/CarGuo/GSYVideoPlayer/pull/4273) fixes silent playback when a reopened AudioTrack needs more accounting entries than the old limit allowed. IJK allocates up to 131,072 entries as needed. System buffering and audio routing are unchanged.
- [#4275](https://github.com/CarGuo/GSYVideoPlayer/pull/4275) prevents small AAC timestamp rounding differences from repeatedly flushing SoundTouch. Seeking, format changes and real discontinuities still reset processing.
- [#4278](https://github.com/CarGuo/GSYVideoPlayer/pull/4278) and [#4279](https://github.com/CarGuo/GSYVideoPlayer/pull/4279) update FFmpeg, player and SDL together on three ABIs and retain both audio fixes. The final build restores redirects during initial RTSP OPTIONS, DESCRIBE, SETUP and PLAY, preserves timeout and interrupt handling, binds FFmpeg internal symbols locally and restores static OpenSSL build options. OpenSSL runtime paths no longer contain temporary host directories.

#### Migration checklist

1. The aggregate includes `arm64-v8a`, `armeabi-v7a` and `x86_64`. For modular integration, choose `ex_so` or the standalone ABIs you need. Remove older copies from the app. Legacy `armeabi`, `x86` and RTMP libraries are unchanged. See the [dependency guide](https://github.com/CarGuo/GSYVideoPlayer/blob/v15.0.0/doc/DEPENDENCIES_EN.md) for size changes and module selection.
2. **HLS** playlists without a `.m3u8` or `.m3u` extension should use `Content-Type: application/vnd.apple.mpegurl`. FFmpeg 6 can fail to detect extensionless playlists served as `application/octet-stream`. For HTTPS server authentication, set FORMAT `tls_verify=1` and supply a trusted PEM `ca_file`. Verification still defaults to 0.
3. **MP4/MOV rotation** depends on stream probing for display matrices. Keep the default PLAYER option `find_stream_info=1`. With probing disabled, rotation can be reported as 0°.
4. **Known issue** [#4280](https://github.com/CarGuo/GSYVideoPlayer/issues/4280) tracks an integer-sample calculation in SoundTouch that may affect audio splice points at software playback rates. It reproduces on both the previous and current source and is separate from the timestamp fix in #4275.

#### Verification

The GSY manager and final native libraries passed 19 checks per ABI on an Android 13 device running ARM64 and ARMv7 processes. Tests covered seek and completion, speed, AudioTrack reopen, default MP4 rotation, HTTP, HTTPS, HLS, four RTSP redirect stages and network timeout. Java, Cast and Compose passed 52 test executions across Debug and Release. All 48 session checks passed. The signed Release APK passed the 16 KiB ZIP alignment check. Device playback used muted audio without a rendering surface. This run did not assess audible quality, rendered frames, x86_64 runtime or a 16 KiB device.

See the [native manifest and validation scope](https://github.com/CarGuo/GSYVideoPlayer/blob/v15.0.0/doc/IJK_FFMPEG6_NATIVE.md), [build instructions](https://github.com/CarGuo/GSYVideoPlayer/blob/v15.0.0/doc/BUILD_SO_EN.md) and [full comparison](https://github.com/CarGuo/GSYVideoPlayer/compare/v14.1.0...v15.0.0).

### v14.1.0 (2026-11-11)

This release covers the matched IJK native-library updates and two Compose playback-state fixes in `v14.0.0..v14.1.0`. This version uses `14.1.0`; the FFmpeg **n5.1.10** / OpenSSL **3.5.9** baseline and default ABI selection are unchanged.

#### IJK three-ABI native libraries

- Synchronize matched `libijkffmpeg.so` / `libijkplayer.so` / `libijksdl.so` tuples in `gsyvideoplayer-ex_so` and standalone arm64 / armv7a / x64 modules. Both copies of each ABI are byte-identical; see the [native-library guide](https://github.com/CarGuo/GSYVideoPlayer/blob/v14.1.0/doc/IJK_THREE_ABI_SO_UPDATE.md) for all nine hashes and pinned source identities.
- Repair H.264 visible-size propagation on MediaCodec output-format events, including crop-only and single-axis changes. This requires a device-provided format event; it does not recreate the decoder.
- Add the opt-in PLAYER `mediacodec-h264-crop-workaround`, **disabled by default (0)**. For supported H.264 SPS/PPS+IDR crop transitions, drain the old decoder generation, recreate and replay once. Scope is a bounded H.264 subset on asynchronous MediaCodec input; HEVC, software decoding and synchronous input are excluded. Existing `mediacodec-handle-resolution-change=1` can remain enabled.
- Repair asynchronous MediaCodec EOS input waiting: allow output to progress while EOS waits for an input slot, instead of holding the output codec mutex and blocking drain. This applies automatically, including AVC/HEVC with the crop option disabled, without changing synchronous input or default options.
- Retain HTTPS/OpenSSL. Server authentication still requires explicit FORMAT `tls_verify=1` and a trusted `ca_file`; the default remains 0. ARM64/x86_64 retain a 16 KiB ELF layout and ARMv7 retains 4 KiB; final APK/AAB native-library packaging must also be aligned correctly.

#### Compose and shared player state

- Fix [#4267](https://github.com/CarGuo/GSYVideoPlayer/issues/4267): remove the Controller's duplicate speed cache and read Host configuration for both `snapshot.speed` and `stateFlow.speed`. Publish immediately after applying a new builder or attaching a Host, preserving the new builder's speed precedence.
- Fix [#4268](https://github.com/CarGuo/GSYVideoPlayer/issues/4268): buffering notifications only wrap active playback; repeated START does not recapture state, and late START/END cannot replace later pause/resume intent. Logical playing/buffering states can pause even when the backend temporarily reports `isPlaying=false`. Preserve deferred pause during preparation, preloading and `seek=false`. The shared Java-core repair covers Compose, Wrapper and traditional View callers.
- Add eight Robolectric regressions using real Host state methods for speed configuration, source changes, attachment, direct Host updates, and interleaved lifecycle/buffering events. They run in the existing Compose unit-test tasks.

#### Release verification scope

On 2026-11-11, Java, cast and Compose Debug/Release unit tests passed in **52 executions (26 unique cases across two builds)**, along with **48 session regressions**. Debug/Release demo builds, local publication of all 15 modules under both GitHub Packages and Maven Central coordinates, and cast dependency-isolation POM checks passed. The Release APK was verified as version `14.1.0` and passed 16 KiB native-library packaging alignment checks.

All new speed regressions fail on the original code; three lifecycle issue regressions fail before the fix, while the two compatibility cases pass before and after it.

All nine files in the current three-ABI bundle were checked against their matched hashes, with aggregate and standalone ABI copies identical. This round did not repeat device playback verification on these final bytes; the v14.0.0 device results below and earlier candidate-library records do not qualify this bundle. Option scope, source pins and file hashes are recorded in the [native-library guide](https://github.com/CarGuo/GSYVideoPlayer/blob/v14.1.0/doc/IJK_THREE_ABI_SO_UPDATE.md).

### v14.0.0 (2026-10-10)

This release covers all 27 commits in `v13.2.1..v14.0.0`, including two merges. See the [release audit](https://github.com/CarGuo/GSYVideoPlayer/blob/v16.0.0/doc/V14_RELEASE_REVIEW.md) for the commit-by-commit mapping. `ffmpeg-5.0` is the migration branch name; the actual FFmpeg baseline is **n5.1.10**.

#### IJK, audio and network playback

- Update `gsyvideoplayer-ex_so` and standalone `gsyvideoplayer-arm64` / `gsyvideoplayer-armv7a` / `gsyvideoplayer-x64` to **FFmpeg n5.1.10 + OpenSSL 3.5.9**. Each ABI ships a matched `libijkffmpeg.so` / `libijkplayer.so` / `libijksdl.so` tuple; aggregate and standalone modules contain identical bytes.
- Default `gsyvideoplayer` and `gsyvideoplayer-ex_so` package only `arm64-v8a` / `armeabi-v7a` / `x86_64`. Legacy `armeabi` / `x86` remain available through explicitly selected `gsyvideoplayer-armv5` / `gsyvideoplayer-x86` and are not upgraded to FFmpeg 5. Migrated standalone modules share the `ex_so` codec configuration; choose them for ABI selection and size.
- Rebuild IJK/SDL for `AVCodecParameters` / `AVChannelLayout` and other FFmpeg 5 APIs, including HLS, subtitle and HEVC parameter handling. Add the HTTP multipart MJPEG demuxer and raw MJPEG parser; repair MJPEG EOF, MOV/HEVC seek/replay and mid-stream parameter-set handling.
- Retain 16 KiB ELF segment alignment on `arm64-v8a` / `x86_64` and `__stack_chk_fail` linkage on `armeabi-v7a`. ELF and APK alignment checks pass; runtime coverage is stated below.
- Add `GSYIjkMediaCodecSelector`: preserve IJK's decoder choice first, then consider regular `c2.*` decoders reported as hardware accelerated on Android 10+ (API 29+) if the original selection is empty. Exclude software-only codecs and those requiring secure or tunneled playback.
- Support API 23+ `AudioTrack` platform rates and rate-aware EOF completion. `soundtouch=1` uses **0.25x–4x** software tempo, including 3x; the platform range with `soundtouch=0` remains device-dependent.
- Repair resampling, non-audio-master synchronization and submitted-audio timing/completion. Runtime tempo-engine handoff drains old audio and preserves the latest rate across seek/cancellation. A synthetic-silence-only startup epoch no longer blocks startup; real PCM retains its drain barrier.
- Continue after a rejected platform rate only when restoration is verified; otherwise stop output. Enter Error before notifying a terminal-error listener, requiring reset/reopen before subsequent seek/start/pause, and prevent a failed seek from leaving buffering stuck.
- Support initial RTSP `OPTIONS` / `DESCRIBE` / `SETUP` / first `PLAY` `3xx` redirects; forward FORMAT `timeout` in **microseconds** and `rtsp_transport`. `ijklivehook` derives RTSP live capability from the opened inner stream.
- Add opt-in PLAYER `rtsp-live-max-buffer-ms`: `0` disables it; `500..60000` ms bounds live queue recovery at normal 1x. Recovery may discard old media and cause jumps or audio gaps. It does not provide playback-time REDIRECT, independent multi-control sessions or automatic reconnect.
- Isolate callbacks, queued messages and buffering watchdogs in `GSYVideoBaseManager` by player identity and session generation, covering rapid switches, port revisits, release/prepare ordering and initialization failures.
- **Fix the ARMv7 HTTPS certificate-loading crash**: disable the invalid loop-unrolling optimization for OpenSSL built with NDK r22b / Clang 11 and include flags in the TLS cache identity. Upstream OpenSSL source is unchanged.
- Preserve explicitly configured TLS verification, CA, peer-name and proxy policy for nested HLS playlists, segments, keys, initialization resources and keepalive reconnects. Default verification behavior is unchanged; see the [TLS regression record](https://github.com/CarGuo/GSYVideoPlayer/blob/v16.0.0/tests/tls-native/README.md).

#### GL rendering and effects

- Add `GLFrameBuffer` and `GSYVideoGLViewMultiPassRender` with OES conversion, FBO ping-pong, a multi-size FBO pool and downsampling pyramids. Composite passes can also sample the original scene.
- Add `GaussianBlurMultiPassEffect` (horizontal/vertical Gaussian), `IterativeBlurPyramidEffect` (Kawase pyramid blur) and `BloomEffect` (bright extraction, blur and scene composition).
- Add `LookupEffect` using a 512x512 / 8x8 tiled 64³ LUT with adjustable blend strength. `TextureShaderInterface` manages texture creation, binding and release on the GL thread; the demo bundles identity, teal_orange and cyberpunk LUTs.
- Add `BeautyEffect` with edge-preserving smoothing and warm whitening; the demo provides natural and strong presets.
- Inject `uTime` in seconds and add `GlitchEffect`, `CrtEffect` and `OldTvSignalEffect` for digital glitches, CRT scanlines and analog-TV interference.
- Repair zero division, unused shader variables, sampling steps and alpha handling; remove redundant `glFinish` from custom renders. `DetailFilterActivity` exposes the new multi-pass, pyramid, Bloom, LUT and single-pass effects; see [recent features](https://github.com/CarGuo/GSYVideoPlayer/blob/v16.0.0/doc/RECENT_FEATURES_EN.md).

#### Foldable demos

- Add XML `FoldDetailActivity` and Compose `FoldComposeActivity` using Jetpack WindowManager 1.3.0 `FoldingFeature` for FLAT / BOOK / TABLETOP layouts with real hinge-sized separation.
- XML fullscreen clones support BOOK side-by-side and TABLETOP stacked layouts. Compose uses a stable custom `Layout` to preserve the player node across posture changes. Reapply posture after rotation/unfold, repair fullscreen listeners overwritten by the builder, and handle Back to exit fullscreen.
- Add opt-in `extra_posture=0/1/2` for FLAT / BOOK / TABLETOP test injection; absent extras retain real fold information. Both the main screen and Compose list expose the demos, increasing runnable Compose entries from 24 to **25**. Injected matrix evidence is distinct from physical folding-sensor qualification.

#### Compose and buffering

- Fix #4259 by separating `detachHost` from `dispose`, retaining the host until unified release and guarding detached-view operations with attached state so MediaPlayer, Surface and audio focus are released.
- Fix #4261 by merging polled Exo/Ali buffering into `snapshot.bufferPercent` and `BufferingProgress` events. Traditional View `mBufferPoint`, secondary progress and progress callbacks use the same buffered value, including playing, paused, buffering and completed states.
- Make `GSYTextureRenderView.changeTextureViewShowType()` public and expose `controller.changeTextureViewShowType()` for Compose. Call it after `GSYVideoType.setShowType()` to update embedded/fullscreen aspect ratio; the full-controls demo adds ratio choices and restores the prior setting on exit.
- Extend the cache demo with IJK + ProxyCache / EXO + ExoCache switching, long/short fixtures, buffering and cache-hit state, restoring player/cache factories on exit. Display buffering percentage in the Exo multi-source demo.

#### Build, R8, documentation and regressions

- Upgrade Gradle Wrapper **8.7 → 8.12** and AGP **8.6.1 → 8.9.1**, pin R8 **9.4.14** in `settings.gradle`, and retain Kotlin **2.0.21**, local JDK **17** / CI JDK **21**.
- Narrow the demo R8 rules and FAQ examples to IJK JNI, fullscreen/small-window reflection constructors, PlayerFactory / CacheFactory no-arg constructors and required third-party rules. Remove package-wide GSY/Media3 keeps, unused ButterKnife rules and duplicates. The [R8 report](https://github.com/CarGuo/GSYVideoPlayer/blob/v16.0.0/doc/R8_ANALYZER_REPORT.md) describes a historical comparison, not the v14 APK size.
- Add [13 GSYVideoPlayer integration skills](https://github.com/CarGuo/GSYVideoPlayer/blob/v16.0.0/skills/README.md) covering setup, Builder, fullscreen, kernels, lists, cache, rendering, subtitles, live/ads, cast, Compose, custom views and R8. Document the optional cast dependency in direct setup.
- Ignore `app/test_evidence` locally and remove tracked screenshots/dumps/scratch evidence; add GL implementation plans and execution records.
- Add the `48` session regressions and Compose unit tests to CI plus an independent native CA-loading gate. Align both publication channels to `14.0.0` while retaining optional cast dependency isolation.

#### Release verification scope

On 2026-10-10 the repaired ARMv7 and ARM64 tuples each passed CA loading and **15 GSY/JNI playback checks** on the originally affected Redmi M2104K10AC / API 33. Scope includes default/verified HTTPS, nested HLS wrong-CA/SAN rejection, initial RTSP redirects, seek/completion, 1x/3x audio and 96 kHz resampling. Debug/Release builds, 48 session regressions, 36 unit executions (18 unique cases across both builds), three-ABI static/packaging checks and local publication for both channels passed.

Current x86_64 and 16 KiB-page runtime, hardware-decoded pixels and the complete acoustic gate on the new tuples remain unqualified. Older-library results do not qualify new bytes. Source pins, nine-library SHA-256 values, every commit and detailed results are in the [release audit](https://github.com/CarGuo/GSYVideoPlayer/blob/v16.0.0/doc/V14_RELEASE_REVIEW.md); original crashing controls remain in the [historical TLS record](https://github.com/CarGuo/GSYVideoPlayer/blob/v16.0.0/tests/tls-native/README.md#historical-controls-and-investigation).

### v13.2.1 (2026-08-19)

- Add the independently published optional `gsyvideoplayer-cast` module and move `JupnpDlnaProvider`, `JupnpDlnaSession`, jUPnP 3.0.3, and Jetty 9.4.53 out of `gsyvideoplayer-java`.
- Default `gsyvideoplayer` / `gsyvideoplayer-java` consumers no longer resolve jUPnP or Jetty and keep the API 23 floor required by Media3 1.10.1; only explicit cast consumers require API 26.
- Let the cast AAR merge the jUPnP service, network/multicast permissions, and reflection-safe R8 consumer rules, with publishing-POM isolation and Release/R8 regression checks.
- Fix the startup race where a renderer's transient `STOPPED` state ended a healthy cast; explicit disconnect now sends `Stop` first and restores local playback only once.

### v13.2.0 (2026-08-19)

- Add the independently publishable `gsyvideoplayer-rtmp` module, rebuild its Media3 RTMP native client from pinned upstream source with the project's existing NDK r22b, and verify its 16 KB PT_LOAD/RELRO layout with both documented linker flags; update AliPlayer to 7.5.0, its first official 16 KB-compatible release.
- Add first-class DLNA/UPnP casting on jUPnP 3.0.3 with a stable SPI and an on-device Loopback Receiver test path.

### v13.1.0 (2026-06-30)

- Publish the `gsyvideoplayer-compose` artifact to the Maven Central / GitHub Packages dual-channel release flow.
- Add the `gsyVideoPlayer-compose` module with Wrapper (AndroidView bridge) and Native (Compose-drawn controls) integration modes.
- Add 24 runnable Compose demo activities covering basic playback, lists, auto-play, multi-window, source switching, cache/download, subtitles, ads, custom danmaku, filters, WebView mixed layouts, audio-only, local files, and MediaCodec switching.
- Add the smart MediaCodec fallback demo and research notes for identifying hardware-decoder-related failures before downgrading to software decode.
- Improve the auto-play list demo lifecycle handling to reduce playback state drift during list reuse.
- Improve Exo cache lifecycle and max-size configuration, with regression coverage for export/configuration behavior.
- Add Java / Compose regression playbooks and align dual-channel publishing docs and dependency examples to v13.1.0.

### v13.0.0 (2026-05-07)

- Add an Exo HLS master / DASH MPD adaptive quality demo with video track listing, TrackSelector auto mode, and fixed video track override.
- Add a recent playback features guide covering WebVTT seek preview, unified subtitles, keep-last-frame demo, screenshots, GL effects, multi-URL quality switching, and Exo adaptive quality.
- Unified external subtitles support SRT/WebVTT across IJK, System, and Media3; subtitle failures do not interrupt video playback.
- Seek preview now uses WebVTT thumbnail tracks and supports standalone images and sprite crop coordinates.
- Screenshot handling now reports SurfaceView, TextureView, and GLSurfaceView failure paths and adds composed player screenshot APIs including UI.
- GL demos include more effect scenes and safer renderer lifecycle, screenshot, and release behavior.
- Multi-URL quality switching improves position sync, timeout handling, failure fallback, and temporary manager release to reduce jump-back-to-0 risk.
- Add a keep-last-frame demo and guide for validating cover and Surface retention behavior after natural completion.
- Player core creation and initialization failures now route through error callbacks and cleanup to reduce direct crash risk.
- Improve Exo cache lifecycle handling and cleanup after GIF creation finishes or fails.
- Fix subtitle loader release and resume behavior during detach, fullscreen, and small-window transitions to avoid leaked threads, lost subtitle state, and interrupted loads that do not recover.
- Fall back to non-cache playback when the Exo cache folder is locked, and avoid stale hadCached state.
- Fix bitmap cleanup when SurfaceView screenshot capture fails.
- Fix stale preview VTT async loads overwriting a cleared or replaced provider.

### v12.1.0 (2026-04-01)

- update media3 1.10.0
- ex_so: fix ex_so (x86_64) https #4238

### v12.0.0 (2026-03-13)

- ex_so: update ffmpeg 4.3
- ex_so: x86_64 support 16k page size
- ex_so: armv7a update ffmpeg n4.3
- ex_so: #4224 add common-page-size for 64-bit linker flags for Stack Canary
- fix #4225 ff_hevc_sao_band_filter_neon_8+100)
- #4178 exo player rtmp fix 16k
- #4226 Fix NPE in Kotlin implementations of ExoMediaSourceInterceptListener
- #4228 Fix fullscreen player requiring two clicks to resume from paused state
- Update mediaVersion to 1.9.2
- fix #4218 support export exo cache
- Update minSdk to 23 and media version to 1.9

### v11.3.0 (2025-12-05)
- link #3019
- fix #4211

### v11.2.0 (2025-11-25)
- fix #4169
- fix #4174
- fix #4171
- add new function with clearVideoSurface [IjkExo2MediaPlayer]
- fix #4199
- fix #4204


### v11.1.0 (2025-08-04)

- update media3 1.8.0

### v11.0.0 (2025-07-10)

- Update and migrate underlying dependencies
- fix #4140


### v10.2.0 (2025-06-03)
- update media 1.7.1
- update aliyun player

###  v10.1.0 (2025-04-01)
- update media 1.6.0
- fix #4078
- link 4075 fix glsurface adapter video rotate info
- Add exo to switch tracks
- miniSdk 21, compileSdk 35


###  v10.0.0 (2024-11-01)
- update media3 1.4.1
- update FFMpeg 4.1.6
- update openssl-1.1.1w
- support 16k page size
- fix #3999 & #3649
- fix #4014
- fix #4019
- fix #4023
- fix #4021
- update AGP

###  v9.0.0-release-jitpack (2024-07-29)
* ex_so support 16k page size
* update media3 1.4.0
* fix #4014
* fix #3999 & #3649 system mediaPlayer setSpeed cause play
* fix #3972 ListGSYVideoPlayer carousel scene focus not removed, causing player status error


###  v8.6.0-release-jitpack (2024-03-07)
* update media 1.3.0
* update exo source intercept listener
* fix #3900


###  v8.5.0-release-jitpack (2023-11-20)
* update media 1.2.0 & compileSdk 34
* update exoplayer to androidx media
* fix #3874
* fix issues 3855 (#3856)
* add #3843


###  v8.4.0-release-jitpack (2023-07-17)
* update exoplayer to androidx media
* fix #3824 with ExoPlaybackException
* update aliyun sdk version
* fix AGP8
* support exoplayer file sink
* fix #3798


### v8.3.5-release-jitpack (2023-03-15)
* update exo 2.18.4
* fix #3773
* fix #3756
* fix #3683

### v8.3.4-release-jitpack (2022-09-01)
* update exo 2.18.1
* fix #3673
* fix #3677
* fix #3676
*
### v8.3.3-release-jitpack (2022-07-14)
* ijk adds support for assets playback
* fix #3625
* fix #3615


### v8.3.2-release-jitpack (2022-06-24)
* update exo 2.18.0
* fix #3608 compatible with secondary screen

### v8.3.1-release-jitpack (2022-06-23)
* fix #3609
* fix #3600

### v8.3.0-release-jitpack (2022-06-06)
* fix #3559 ProxyCacheManager
* remove dependencies: transitionsEverywhere
* fix #3568 HttpProxyCache & HttpUrlSource
* support AliPlayer
* surfaceView supports screenshots
* fix #3580
* feat(Media DataSource): Video playback data source supports data input stream.(Currently only IJK kernel is supported) (#3582)


### v8.2.0-release-jitpack (2022-04-15)
* fix #3542 break change progress time int 2 long
* fix #3546
* fix #3531 clearCache custom path
* update exoplayer sdk 2.17.1

### v8.1.9-release-jitpack(2022-02-14)
* fix #3496
* exo support rtsp

### v8.1.6-jitpack(2021-09-13)

* Add support for horizontal full screen and vertical screen changes, the screen does not rotate, [SimpleActivity](https://github.com/CarGuo/GSYVideoPlayer/blob/v16.0.0/app/src/main/java/com/example/gsyvideoplayer/simple/SimpleActivity.java) [SimpleDetailActivityMode2](https://github.com/CarGuo/GSYVideoPlayer/blob/v16.0.0/app/src/main/java/com/example/gsyvideoplayer/simple/SimpleDetailActivityMode2.java)
* Fix the problem that the timeout is set and it becomes invalid after retrying
* Add for some dataBinding scenarios, which will occur when the context detach activity is recycled.
* exo player 2.14.2
* fix DataSource error

### v8.1.4-jitpack(2021-06-16)

* update #3294 fix StorageUtils
* update fix #3275
* update exo '2.14.0'
* update fix #3241

### 8.1.3

* update exoplayer 2.14.0
* Fix known issues
* #3241
* #3275
* ExoSoucrcManager adds `setDatabaseProvider` method
* Modify ExoMediaSourceInterceptListener

```
       ExoSourceManager.setExoMediaSourceInterceptListener(new ExoMediaSourceInterceptListener() {
            @Override
            public MediaSource getMediaSource(String dataSource, boolean preview, boolean cacheEnable, boolean isLooping, File cacheDir) {
                //If it returns null, the default will be used
                return null;
            }

            /**
             * Through a custom HttpDataSource, you can set a self-signed certificate or ignore the certificate
             * The GSYExoHttpDataSourceFactory in the demo uses an ignored certificate
             * */
            @Override
            public DataSource.Factory getHttpDataSourceFactory(String userAgent, @Nullable TransferListener listener, int connectTimeoutMillis, int readTimeoutMillis,
                                                               Map<String, String> mapHeadData, boolean allowCrossProtocolRedirects) {
                //If it returns null, the default will be used
                GSYExoHttpDataSourceFactory factory = new GSYExoHttpDataSourceFactory(userAgent, listener,
                        connectTimeoutMillis,
                        readTimeoutMillis, allowCrossProtocolRedirects);
                factory.setDefaultRequestProperties(mapHeadData);
                return factory;
            }
        });
```


## 8.1.2 (2021-03-29)

* update support exo_player2 = '2.13.2'
* ijk uri.getScheme #3194
* fix error cache server when HostnameVerifier & TrustManager null


## 8.1.1 (2021-03-15)

* #3174 fix HostnameVerifier for google play

## 8.1.0 (2021-02-02)

* fix #3126 crash arm64 with Android11
* update support #3128 pass MotionEvent
* update target 30


## 8.0.0 (2020-12-01)

* fix #3040 CommonUtil gets network information null pointer exception
* update ijk to FFMPEG 4.0

## 7.1.8 (2020-10-26)

* update support exoplayer 2.12.1
* fix #3016, [#3009](https://github.com/CarGuo/GSYVideoPlayer/issues/3009)


## 7.1.6 (2020-09-08)

* fix #2922 deprecated SkipSSLChain, support api custom dataSource
* Because ignoring certificates will cause some Google Play review issues, it is changed to custom support
* If you need to use SkipSSLChain, you can refer to the exosource in the demo
* In addition, you can also customize the required HttpDataSource logic through getHttpDataSourceFactory

```
ExoSourceManager.setExoMediaSourceInterceptListener(new ExoMediaSourceInterceptListener() {
    @Override
    public MediaSource getMediaSource(String dataSource, boolean preview, boolean cacheEnable, boolean isLooping, File cacheDir) {
        //If it returns null, the default will be used
        return null;
    }

    /**
     * Through a custom HttpDataSource, you can set a self-signed certificate or ignore the certificate
     * The GSYExoHttpDataSourceFactory in the demo uses an ignored certificate
     * */
    @Override
    public HttpDataSource.BaseFactory getHttpDataSourceFactory(String userAgent, @Nullable TransferListener listener, int connectTimeoutMillis, int readTimeoutMillis, boolean allowCrossProtocolRedirects) {
        //If it returns null, the default will be used
        return new GSYExoHttpDataSourceFactory(userAgent, listener,
                connectTimeoutMillis,
                readTimeoutMillis, allowCrossProtocolRedirects);
    }
});
```


## 7.1.5 (2020-07-30)

* fix #2625 add WeakReference<Activity>
* fix auto full issue
* fix #2813, #2753, #2766


## 7.1.4 (2020-05-14)

* fix #2719 support Exo User-Agent
* fix #2559
* update ex_so lib
* fix proxy cache support Android Q
* proxy cache skip ssl error
* add ProxyCacheManager support DEFAULT_MAX_SIZE
* add ProxyCacheManager FileNameGenerator support custom cache file name
* add touchLongPress Api


## 7.1.3 (2020-03-19)

* update exoplayer 2.11.3
* fix #2588 setOverrideExtension method full screen invalid problem
* fix #2570 add OrientationOption to increase rotation sensitivity adjustment
* add isShowDragProgressTextOnSeekBar to determine whether to display the drag progress at the beginning of the seekbar when dragging the progress bar
* exo kernel adds support for external subtitles
* fix #2456 and update from [1869#issuecomment-569615314](https://github.com/CarGuo/GSYVideoPlayer/issues/1869#issuecomment-569615314)
* fix #2489 optimize network monitoring
* fix #2480 fix screen rotation problem

### 7.1.2(2019-12-02)

* fix #2436 add exo's http timeout
```
ExoSourceManager

 public static void setHttpReadTimeout(int httpReadTimeout)

 public static void setHttpConnectTimeout(int httpConnectTimeout)

```
* Optimize video size display calculation
* Add exo to support raw file playback

```
String url =  RawResourceDataSource.buildRawResourceUri(R.raw.test).toString();
```
* Add a demo of simulating downloading and sharing cache DetailDownloadPlayer
* Adapt to the full screen of android 10
* fix #2382, #2411, #2343, #2379, #2350, #2328
* Add support for setting custom display ratio

```
GSYVideoType.setScreenScaleRatio
```
* Add an example of external subtitles [Support for custom external subtitles in exo2 mode](https://github.com/CarGuo/GSYVideoPlayer/tree/v16.0.0/app/src/main/java/com/example/gsyvideoplayer/exosubtitle)




### 7.1.1(2019-10-12)

* fix #2244, #2252 (resolveFullVideoShow not executed), #2279, #2280
* fix #2303 (remove TimerTask), #2306 (some models do not display when returning to the background)
* Add setNeedAutoAdaptation
```
    /**
     * Whether to adapt to the problem that the title display is covered due to the space occupied by the notch screen or the perforated screen in vertical and horizontal screens
     *
     * @param needAutoAdaptation default false
     */
    public void setNeedAutoAdaptation(boolean needAutoAdaptation)
```


### 7.1.0(2019-09-01)

* update ExoPlayer to 2.10.4
* Add immersive support
* Add IPlayerInitSuccessListener player initialization success callback
```
GSYVideoManager
    .instance()
    .setPlayerInitSuccessListener(new IPlayerInitSuccessListener() {
        ///Player initialization success callback, which can be used for custom settings before playback
        @Override
        public void onPlayerInitSuccess(IMediaPlayer player, GSYModel model) {
            if (player instanceof IjkExo2MediaPlayer) {
                ((IjkExo2MediaPlayer) player).setTrackSelector(new DefaultTrackSelector());
                ((IjkExo2MediaPlayer) player).setLoadControl(new DefaultLoadControl());
            }
        }
    });
```
* fix #2142
* Add hard decoding without garbled screen [RecyclerView3Activity](https://github.com/CarGuo/GSYVideoPlayer/blob/v16.0.0/app/src/main/java/com/example/gsyvideoplayer/RecyclerView3Activity.java)



### 7.0.2(2019-07-01)
* update ExoPlayer to 2.10.0
* Add allowCrossProtocolRedirects

```
Map<String, String> header = new HashMap<>();
        header.put("allowCrossProtocolRedirects", "true");

 xxx.setMapHeadData(header)
```

* Adjust the internal method of onVideoResume
* Modify the default brightness layout and layout compatibility issues
* Upgrade some dependencies
* exo player setSeekParameter

```
 //Set the adjacent frame of seek.
if(detailPlayer.getGSYVideoManager().getPlayer() instanceof Exo2PlayerManager) {
    ((Exo2PlayerManager) detailPlayer.getGSYVideoManager().getPlayer()).setSeekParameter(SeekParameters.NEXT_SYNC);
    Debuger.printfError("***** setSeekParameter **** ");
}
```

### 7.0.1(2019-04-07)
* Upgrade ExoPlayer to 2.9.6
* ExoPlayer adds SSL certificate ignore support
```
ExoSourceManager.setSkipSSLChain(true);
```
* Fix the problem of pressing the back button during the full-screen animation #1938
* Fix the problem of the pop-up window disappearing in full screen #1927
* Fix the audio focus problem during the full-screen switching process #1912
* Fix the button null judgment problem #1919
* Fix the release problem of the surface when switching to full screen


### 7.0.0-beta1(2019-03-03)
* orientation add pause
```
 orientationUtils.setIsPause(true);
```
* update exoPlayer to 2.9.5.
* exoPlayer and mediaPlayer support network speed display.
* Fix some problems.
* Support library switch to androidx


### 6.0.3(2019-01-15)

* update exoPlayer to 2.9.3
* update gradle 3.3.0
* update build sdk 28
* update support sdk 27.1.1
* Fix some problems with the exoplayer kernel.



### 6.0.2(2018-12-21)

* update exoPlayer to 2.9.1
* Deprecated setupLazy
* fix exoPlayer looper
* add `overrideExtension` to exoPlayer


### 6.0.1 (2018-10-14)
* Officially release version 6.0, adjust the player and cache loading mode.

```
PlayerFactory.setPlayManager(Exo2PlayerManager.class);//EXO mode
PlayerFactory.setPlayManager(SystemPlayerManager.class);//System mode
PlayerFactory.setPlayManager(IjkPlayerManager.class);//ijk mode

CacheFactory.setCacheManager(ExoPlayerCacheManager.class);//exo cache mode, supports m3u8, only supports exo
CacheFactory.setCacheManager(ProxyCacheManager.class);//Proxy cache mode, supports all modes, does not support m3u8, etc.
```
* Fix the problem that the ProxyCacheManager header setting is invalid.
* Remove useless resources.
* Fix a memory leak problem in a certain scenario.

### 6.0.0-beta (2018-08-22)
* Upgrade ExoPlayer to 2.8.4.
* Fix the problem that the header information does not exist when the proxy is cached.
* Adjust the code structure, remove the kernel switching in GSYVideoType, and load it directly through PlayerFactory.
* Adjust the code structure, ExoPlayer can be depended on separately, and loaded through PlayerFactory, which is more convenient for custom PlayerManager.

```
//PlayerFactory.setPlayManager(new Exo2PlayerManager());//EXO mode
//PlayerFactory.setPlayManager(new SystemPlayerManager());//System mode
//PlayerFactory.setPlayManager(new IjkPlayerManager());//ijk mode
```

* Adjust the code structure, CacheFactory is more convenient to customize, the default is ProxyCacheManager.

```
//CacheFactory.setCacheManager(new ExoPlayerCacheManager());//exo cache mode, supports m3u8, only supports exo
//CacheFactory.setCacheManager(new ProxyCacheManager());//Proxy cache mode, supports all modes, does not support m3u8, etc.
```

* Add ExoMediaSourceInterceptListener to facilitate the use of custom MediaSource in Exo mode.

```
ExoSourceManager.setExoMediaSourceInterceptListener(new ExoMediaSourceInterceptListener() {
           /**
            * @param dataSource link
            * @param preview Whether to bring the header, the default is true if there is a header
            * @param cacheEnable Whether to cache
            * @param isLooping Whether to loop
            * @param cacheDir Custom cache directory
            * @return When the return is not empty, use the returned custom mediaSource
            */
            @Override
            public MediaSource getMediaSource(String dataSource, boolean preview, boolean cacheEnable, boolean isLooping, File cacheDir) {
                return null;
            }
});
```



### 5.0.2 (2018-08-01)
* Fix the problem of following the screen rotation.
* Modify the handling of Audio conflicts, subclasses can override the method to handle it separately.
* fix #1300
* The default pause image is changed to false



### 5.0.1(2018-07-01)
* Update ListGSYVideoPlayer
* ijkPlayer's ex_so adds avi support
* update ExoPlayer to 2.8.2
* Fix problems in ExoPlayer mode

### 5.0.0-beta(2018-05-24)
* Adjust the cache mechanism and separate the cache manager.
* update ExoPlayer to 2.8.0, fully optimize for ExoPlayer
* Optimize ExoPlayer's problems
* Add ExoPlayer loop playback support
* Add ExoPlayer custom DEMO to demonstrate seamless switching of ExoPlayer
* ijk's `logLevel` and `ijkLibLoader` are set directly through the IJKPlayerManager static method
* Further adjust the framework structure and internal coupling


### 4.1.3(2018-05-11)
* Optimize single and double clicks
* update support and build sdk to 27
* Add whether to automatically select vertical full screen or horizontal full screen according to the video size. Note that the default rotation is invalid at this time.
```
/**
  * Whether to automatically select vertical full screen or horizontal full screen according to the video size. Note that the default rotation is invalid at this time.
  * @param autoFullWithSize default false
  */
 public void setAutoFullWithSize(boolean autoFullWithSize)
```


### 4.1.2(2018-04-14)
* Fix known issues.
* Add ijkplayer's raw playback support.
```
String url = "android.resource://" + getPackageName() + "/" + R.raw.test;
GSYVideoManager.instance().enableRawPlay(getApplicationContext());
```
* danmku branch provides a network barrage demo

### 4.1.1 (2018-04-01)
* 1. update support lib to 26.0.2
* 2. Fix the problem that the rendering layer returns the wrong size when taking a screenshot under certain conditions.
* 3. Some detailed optimization processing.
* 4. Add Manager's isFullState method
```
 /*
  * Whether it is currently in full screen state
  *
  * @return Whether it is currently in full screen state, true means yes.
  */
 public static boolean isFullState(Activity activity)
```

### 4.1.0 (2018-02-26)
* 1. update to ijk 0.8.8
* 2. Remove the log library dependency of the cache module
* 3. Remove useless dependencies of the exo module
* 4. Add resume playback method parameters
```
 XXXXManager related
/**
  * Resume paused state
  *
  * @param seek Whether to generate a seek action, live broadcast is set to false
  */
 public static void onResume(String key, boolean seek)

 Video related
 /**
  * Resume paused state
  *
  * @param seek Whether to generate a seek action
  */
 @Override
 public void onVideoResume(boolean seek)

```

### 4.0.0-beat1 (2018-02-06)
* 1. Add simple opening ad support.
`GSYSampleADVideoPlayer and DetailADPlayer`
* 2. Optimize ListGSYVideoPlayer and add `playNext()` interface.
* 3. Optimize the code structure and adjust some API interfaces (slightly adjust, occasionally incompatible with the old version, refer to the source code and demo to modify the method name).
* 4. Add GSYVideoHelper video helper class to save more resources.
* 5. Add GSYSampleCallBack to save inheritance and optimize the callback of GSYVideoProgressListener.
* 6. Add GSYVideoViewBridge and override the `getGSYVideoManager()` method to implement your own Manager.
* 7. Support custom rendering layer, `CustomRenderVideoPlayer` in the demo demonstrates how to set a custom rendering layer.
* 8. `ListMultiVideoActivity` and `MultiSampleVideo` demonstrate how to play multiple videos at the same time.
* 9. `DetailADPlayer2` and `ListADVideoActivity` demonstrate ad and intermediate insertion ad support.
* 10. Add audio focus method.
```
/**
  * Long time loss of audio focus, pause the player
  *
  * @param releaseWhenLossAudio default true, only pause when false
  */
 public void setReleaseWhenLossAudio(boolean releaseWhenLossAudio)

```


### 3.0.0 (2018-01-14)

1. Add PlayerManager, update to ExoPlayer2, and optimize support for ExoPlayer2.

2. Add system player AndroidMediaPlayer support

3. Add setUpLazy method for the list to optimize possible sliding lag in the list
```
    /**
     * The real setup is performed when the play is clicked
     */
    public boolean setUpLazy(String url, boolean cacheWithPlay, File cachePath, Map<String, String> mapHeadData, String title)

```
4. Optimize GL rendering and handle crash when switching rendering effects.



5. DEMO adds SamllVideoHelper to implement small window logic and update the demo



6. Optimize the pop-up box for touch volume, brightness, and progress, and optimize the degree of customization
```
    /**
     * layoutId of the touch progress dialog
     * Can be returned by overriding after inheritance
     * If there is a custom implementation logic, you can override the showProgressDialog method
     */
    protected int getProgressDialogLayoutId()
    /**
     * progress bar id of the touch progress dialog
     * Can be returned by overriding after inheritance, if not, it can be empty
     * If there is a custom implementation logic, you can override the showProgressDialog method
     */
    protected int getProgressDialogProgressId()

    /**
     * Current time text of the touch progress dialog
     * Can be returned by overriding after inheritance, if not, it can be empty
     * If there is a custom implementation logic, you can override the showProgressDialog method
     */
    protected int getProgressDialogCurrentDurationTextId()

    /**
     * Total time text of the touch progress dialog
     * Can be returned by overriding after inheritance, if not, it can be empty
     * If there is a custom implementation logic, you can override the showProgressDialog method
     */
    protected int getProgressDialogAllDurationTextId()

    /**
     * image id of the touch progress dialog
     * Can be returned by overriding after inheritance, if not, it can be empty
     * If there is a custom implementation logic, you can override the showProgressDialog method
     */
    protected int getProgressDialogImageId()

    /**
     * layoutId of the volume dialog
     * Can be returned by overriding after inheritance
     * If there is a custom implementation logic, you can override the showVolumeDialog method
     */
    protected int getVolumeLayoutId()
    /**
     * percentage progress bar id of the volume dialog
     * Can be returned by overriding after inheritance, if not, it can be empty
     * If there is a custom implementation logic, you can override the showVolumeDialog method
     */
    protected int getVolumeProgressId()

    /**
     * layoutId of the brightness dialog
     * Can be returned by overriding after inheritance
     * If there is a custom implementation logic, you can override the showBrightnessDialog method
     */
    protected int getBrightnessLayoutId()

    /**
     * percentage text id of the brightness dialog
     * Can be returned by overriding after inheritance, if not, it can be empty
     * If there is a custom implementation logic, you can override the showBrightnessDialog method
     */
    protected int getBrightnessTextId()

```


### 2.1.3 (2017-12-24)
* update demo gradle to 4.1
* Add support and demo for CollapsingToolbarLayout
* Small window playback in multiple windows (including desktop) (WindowActivity).
* Add playback progress callback
```
/**
 * Progress callback
 */
public void setGSYVideoProgressListener(GSYVideoProgressListener videoProgressListener)
```

### 2.1.2(2017-12-08)
* Add handling for calling OnVideoPause before Prepared
* The background video is blurred and filled, and the foreground video is played normally
```
Commented in DetailFilterActivity
//Gaussian stretch video to fill the background, replace black, and play at normal ratio in the foreground
```


### 2.1.1(2017-10-29)
* videoCache mode supports adding headers
* Add seamless video switching DEMO SmartPickVideo
* Adjust some code paths and optimize the code
* log input level interface
```
GSYVideoManager.instance().setLogLevel(IjkMediaPlayer.IJK_LOG_SILENT);
```

### 2.1.0(2017-10-10)
* Added the function of composing video frames into gif (in DEMO DetailControlActivity).
* update ijkplayer 0.84

### 2.0.9(2017-10-02)
* Add animation effects for top-level effect rendering.
* Add screenshot function.
* Add custom render support.
* Add watermark, multiple playback, etc.


### 2.0.8 (2017-09-17)
* Add GSYBaseActivityDetail abstract class to facilitate detail mode integration.
* Add some optimizations internally.
* Add simple filter function support.
```
1. Global settings
GSYVideoType.setRenderType(GSYVideoType.GLSURFACE);
2. Set filter
player.setEffectFilter(new BarrelBlurEffect());
```


### 2.0.7(2017-09-13)

* Optimized and added automatic reconnection after network disconnection, you need to add "ijkhttphook:http://ssss" before http
* update ijk to 0.8.3
* Added precise positioning of seekto in the demo to solve the problem of some videos playing from the beginning after seek

### 2.0.6(2017-08-31)
* Adjusted the display problem of the back button.
* Fixed the problem that the buffer may not disappear in full screen.
* Optimized the double-click problem.

### 2.0.5(2017-08-26)
* Add double-click to pause and start.
* Add support for SurfaceView: GSYVideoType.setRenderType(GSYVideoType.SURFACE).
* Optimized touch problems, memory problems, and dismisstime problems.

### 2.0.4(2017-08-08)
* Added empty playback UI support.
* Adjusted GSYVideoOptionBuilder.
* Fixed known issues.
* Added an interface to adjust the playback speed during playback.
```
public void setSpeedPlaying(float speed, boolean soundTouch)
```

### 2.0.3(2017-08-06)
* update ijk to 0.8.2
* fix rtsp playback problem
* fix small window playback problem
* Adjusted some code logic and structure.

### 2.0.2(2017-07-16)
* Perfectly realize that there is no black screen and no sudden change in playback, pause, front and back switching, screen adjustment, etc., and delete the coverImageView class.
* Added pitch-shifting and constant-speed interface under 6.0
* update ijkPlayer to 0.8.1

### 2.0.1(2017-07-11)
* Optimized TextureView display
* Fixed the pause problem of SampleView


### 2.0.0(2017-07-10)
* The project structure has been adjusted and new so support has been added.

### 1.6.9(2017-07-08)

* Modify the setup parameters.
* Upgrade and modify all callback interfaces, and return the current player in the callback interface.
* Fix the error of playing local files and deleting files by mistake.
* Compatible with Appbar, thanks to [@loveRose](https://github.com/loveRose)
* The non-full-screen player can get the full-screen player object.
```
/**
 * Get the full-screen player object
 *
 * @return GSYVideoPlayer returns null if there is none.
 */
public GSYVideoPlayer getFullWindowPlayer()
```

### 1.6.8(2017-06-27)
* fix listVideoUtils title garbled problem
* fix the problem that setSpeed cannot be reset
* fix the problem that the network cannot continue to play after switching
* Add whether to follow the system settings after enabling rotation
```
/**
 * Whether to follow the system rotation, if false, it will rotate even if the system prohibits rotation
 * @param rotateWithSystem default true
 */
public void setRotateWithSystem(boolean rotateWithSystem)
```

### 1.6.7(2017-06-16)
* fix bug #265, the virtual button display problem after pressing the back button in full screen
* so compilation configuration adds protocol crypto
* Add an interface to set the disappearance time of the touch display control UI
```
StandardGSYVideoPlayer.java
/**
 * Set the disappearance time of the touch display control UI
 * @param dismissControlTime milliseconds, default 2500
 */
public void setDismissControlTime(int dismissControlTime)
```
* Adjust the ratio of touch sliding fast forward
```
/**
 * Adjust the ratio of touch sliding fast forward
 * @param seekRatio The ratio of sliding fast forward, the default is 1. The larger the value, the smaller the seek generated by sliding
 */
public void setSeekRatio(float seekRatio)
```
* Added configuration for stretching and filling
```
GSYVideoType.java
//Full-screen stretching display, when using this attribute, it is recommended to use FrameLayout for surface_container
public final static int SCREEN_MATCH_FULL = -4;
```

### 1.6.6(2017-05-24)
* update ijkplayer to 0.8.0
* update videocache to 2.7.0

### 1.6.5(2017-05-05)
* Add mirror rotation demo SampleVideo
* Modified the UI problem of loop playback
* Modified the problem of displaying progress for local files or cached files
* Fixed the problem of horizontal and vertical screens
* GSYVideoType adds SCREEN_TYPE_FULL type, which achieves full screen by cropping and enlarging the video according to the ratio
* Add setShowPauseCover interface

```
/**
 * Whether to load and display the paused cover image
 * When it is on, pause and go to the background, and then return to the foreground without a black screen, but it may cause OOM on some models
 * When it is off, pause and go to the background, and then return to the foreground with a black screen
 *
 * @param showPauseCover default true
 */
public void setShowPauseCover(boolean showPauseCover)
```

### 1.6.4(2017-04-20)
* update ijk to 0.7.9 (added soundTouch, the problem of sound changing after speed adjustment is solved)
* Fixed possible null judgment problems and synchronization problems of ListGSYVideoPlayer
* Fixed the problem that the movable small window cannot be moved after the playback ends

### 1.6.3(2017-04-15)
* Modified the problem of selecting 90 degrees when the player is in full screen
* Modified the possible stretching problem of the player
* Add a demo and library support for rotating the playback screen

### 1.6.2(2017-04-05)
* Remove useless code
* Fixed the problem of displaying a small white dot on the dynamic play button
* Added NormalGSYVideoPlayer (a player that uses normal pictures as play buttons and system loading)
* Added a method to dynamically load so
* Added setIsTouchWigetFull method, which can also prohibit the fast forward, sound, and brightness adjustment logic generated by sliding in full screen
```
/**
 * Set a custom so package loading class
 * Needs to be set before instance
 */
public static void setIjkLibLoader(IjkLibLoader libLoader)
```
```
/**
 * Whether the full-screen sliding interface can change the progress, sound, etc.
 * Default true
 */
public void setIsTouchWigetFull(boolean isTouchWigetFull)
```
### 1.6.1(2017-03-23)
* The setSpeed interface is modified to support setting during playback
* Memory optimization
* update ijk to 0.7.8.1
* Add timeout interface GSYVideoManager
```
/**
 * Whether to add an external timeout judgment when buffering, it has no effect on the timeout at the beginning
 *
 * After the timeout, the onError interface will be called, and the player will call back through onPlayError
 *
 * The error code is: BUFFER_TIME_OUT_ERROR = -192
 *
 * Since GSYVideoPlayer's OnError is executed after onError, if you don't want to trigger an error,
 * you can override onError and intercept and handle it before super.
 *
 * public void onError(int what, int extra){
 *     do you want before super and return;
 *     super.onError(what, extra)
 * }
 *
 * @param timeOut Timeout time, milliseconds, default 8000
 * @param needTimeOutOther Whether to delay the setting, default is off
 */
public void setTimeOut(int timeOut, boolean needTimeOutOther) {
    this.timeOut = timeOut;
    this.needTimeOutOther = needTimeOutOther;
}

```

### 1.6.0 (2017-02-19)
* update ijkplayer to 0.7.7.1.
* Added a barrage demo, mainly to demonstrate how to quickly integrate the barrage function.
* Fixed the problem that the loading may not disappear during playback.
* Fixed the problem of incorrect image display in full screen and exiting full screen.
* The image resources of the full-screen switch button support customization.

```
/**
 * Set the button resource for switching to full screen in the lower right corner
 * Must be set before setUp
 * If not set, the default is used
 */
public void setEnlargeImageRes(int mEnlargeImageRes)


/**
 * Set the button resource for exiting full screen in the lower right corner
 * Must be set before setUp
 * If not set, the default is used
 */
public void setShrinkImageRes(int mShrinkImageRes)

```


### 1.5.9
* update ijkplayer to 0.7.7
* update build.gradle to 2.2.3

### 1.5.8
* Fixed the problem with the lock screen touch function after the playback ends.

### 1.5.7
* change AudioManger get.

### 1.5.6
* Fixed the problem that mUrl is empty after error.
* Added the option configuration interface of GSYVideoManager.

```
/**
 * Set the option of IJK video
 */
public void setOptionModelList(List<VideoOptionModel> optionModelList)
```

### 1.5.5
* update ijk 0.7.6.
* Fast and slow playback interfaces support M and below.


### 1.5.4
* Added mute playback interface.

Under GSYVideoManager
Can refer to: ListNormalAdapter
```
/**
 * Whether to mute
 */
public void setNeedMute(boolean needMute)
```

### 1.5.3
* Fixed the problem that the default loading click will be reset during buffering.
* The virtual button will be automatically hidden after a period of time after it pops up.

## 1.5.2
* Added Error callback interface.
* Fixed the compatibility problem of Demo's PlayActivity

### 1.5.1
* The problem that the virtual button affects the progress when sliding in full screen.
* Optimized the pop-up dialog for sliding.
* Fixed some problems.

### 1.5.0
* Added support for using two sets of layouts in full screen and normal playback, and added a demo: LandLayoutVideo.
* Fixed a problem with the recyclerView in the DEMO.
* Fixed some bugs.
* Added a WebView sliding demo.

```

/**
 * If you need to use: support for using two sets of layouts in full screen and normal playback.
 * Then please remember to override the following constructor when overriding the player
 */
public XXXXXXXXXX(Context context, Boolean fullFlag) {
    super(context, fullFlag);
}

····

//This must be configured with the above constructor to take effect
@Override
public int getLayoutId() {
    if (mIfCurrentIsFullscreen) {
        return R.layout.sample_video_land;
    }
    return R.layout.sample_video;
}

```
### 1.4.9
* Added support for continuous playback list ListGSYVideoPlayer.
* Added a list playback demo DetailListPlayer.
* Reduced the size of the https version of so.


### 1.4.8
* The lock screen button adds a lock screen rotation function.
* The lock screen button adds a callback interface.
* Fixed a problem with horizontal screen.

### 1.4.7
* Fixed the problem of flashing when directly in horizontal screen.
* Modified the interface of the traffic prompt.
* Added HTTPS support.

```
/**
 * Whether to display the traffic prompt, the default is true
 */
public void setNeedShowWifiTip(boolean needShowWifiTip)
```

### 1.4.6
* Fixed the problem that the interface display is incorrect after returning to full screen on some mobile phones with virtual buttons.
* Added a test version of CustomGSYVideoPlayer to achieve the effect of previewing the progress bar by sliding (test effect).
* Fixed the problem of dividing by 0 and the invalid UI style adjustment in full screen.
* Note: CustomGSYVideoPlayer currently has better support for fully cached videos or local files, and "poor" support for pure network videos.

```
/**
 * If you need to preview the progress bar, set it to on, the default is off
 */
public void setOpenPreView(boolean localFile)
```

### 1.4.5
* Support switching between IJKPlayer and EXOPlayer, but the problem of EXOPlayer playing in the background and returning to the foreground with a black screen has no solution except seekto.

GSYVideoManager

```
/**
 * Set the playback type of the video
 * GSYVideoType IJKPLAYER = 0 or IJKEXOPLAYER = 1;
 */
public void setVideoType(Context context, int videoType)
```

### 1.4.4

* Adjust the lib, SampleVideo in the DEMO adds support for adjusting the clarity, and the DEMO borrows the URL of jjdxm_ijkplayer.
* Optimized the display between Cache cache and IJK cache.


### 1.4.3

* Added setting display ratio GSYVideoType.
* DEMO adds SampleVideo, which is used in PlayActivity to adjust the display ratio effect.
* Added interfaces to enable and disable hard decoding GSYVideoType.

GSYVideoType
```
/**
 * Set display ratio
 */
public static void setShowType(int type)

/**
 * Enable hard decoding, set before playback
 */
public static void enableMediaCodec() {
    MEDIA_CODEC_FLAG = true;
}

/**
 * Disable hard decoding, set before playback
 */
public static void disableMediaCodec()
```

### 1.4.2

* Fixed the problem of deformation of the paused screen when playing rotated video/vertical screen.
* Adjusted the sensitivity of the brightness and optimized the brightness adjustment.

### 1.4.1

* Added a full-screen lock switch, the screen click is invalid after locking.
* Added global pause and play, supporting list status.
* Fixed the problem of brightness adjustment.

StandardGSYVideoPlayer/ListVideoUtil

```
/**
 * Whether to need full-screen lock screen function
 * If used alone, please set setIfCurrentIsFullscreen to true
 */
public void setNeedLockFull(boolean needLoadFull)
```

GSYVideoManager

```
/**
 * Pause playback
 */
public static void onPause()

/**
 * Resume playback
 */
public static void onResume()
```


### 1.4.0 (3.8 and 3.9 were difficult to produce)

* Added support for lib cover to reuse cover and demo.
* Fixed the buffer progress bar;
* Added recyclerViewDemo.
* update VideoCache, remove error out put log output.
* Fixed the conflict between hiding the virtual keyboard and the actionbar in the list.



### 1.3.7
* Optimized the pop-up box.
* Optimized the problem of black screen when paused (full screen/restore full screen/exit to).
* Solved the problem of dragging the progress bar when paused.


### 1.3.6
* Differentiated the prompts for no network and no wifi.
* Updated the Demo detailPlayer to directly rotate to full screen.
* Return to the normal details effect.


### 1.3.5
* Added full-screen hiding of virtual buttons.
* Fixed the problem that the loading animation stopped during buffering.

```
/**
 * Hide virtual buttons in full screen, default is on
 */
public void setHideKey(boolean hideKey)
```

### 1.3.4
* Added an interface to clear the default cache.
* Added playback offset.
* Optimized the problem of playback time jumping caused by dragging the progress bar or caching.

GSYVideoManager

```
/**
 * Delete all default cache files
 */
public static void clearAllDefaultCache(Context context)

/**
 * Delete the default cache file corresponding to the url
 */
public static void clearDefaultCache(Context context, String url)
```

GSYVideoPlayer

```

/**
 * Clear the current cache
 */
public void clearCurrentCache()

/**
 * Where to start playing
 * At present, there is a problem of jumping in the first few seconds
 */
public void setSeekOnStart(int seekOnStart)

```

### 1.3.3

* Optimized some memory leak problems.
* Updated the demo.

### 1.3.2

* Solved the problem that the actionbar failed to hide due to compatibility with FragmentActivity.

### 1.3.1
* Updated the null judgment of lastListener.

### 1.3.0
* Support configuring cache path and adding some interfaces of ListVideoUtils.

Normal mode

```
//Default cache path method
holder.gsyVideoPlayer.setUp(url, true , "");

···

//The video cache path of a list is the same
holder.gsyVideoPlayer.setUp(url, true, new File(FileUtils.getTestPath(), ""));

···

//If the cache paths in a list are different, you need to use the following method

//To avoid being unavailable when returning from full screen, only initialize the UI that is not at the current position
if (playPosition < 0 || playPosition != position ||
        !GSYVideoManager.instance().getPlayTag().equals(ListNormalAdapter.TAG)) {
    holder.gsyVideoPlayer.initUIState();
}

//If you set that you can play by clicking the cover, if the cache list path is inconsistent, you also need to set the cover click
holder.gsyVideoPlayer.setThumbPlay(true);

holder.gsyVideoPlayer.getStartButton().setOnClickListener(new View.OnClickListener() {
    @Override
    public void onClick(View v) {
        //Need to switch the cache path
        holder.gsyVideoPlayer.setUp(url, true, new File(FileUtils.getTestPath(), ""));
        holder.gsyVideoPlayer.startPlayLogic();
    }
});

holder.gsyVideoPlayer.getThumbImageViewLayout().setOnClickListener(new View.OnClickListener() {
    @Override
    public void onClick(View v) {
        //Need to switch the cache path
        holder.gsyVideoPlayer.setUp(url, true, new File(FileUtils.getTestPath(), ""));
        holder.gsyVideoPlayer.startPlayLogic();
    }
});
```
ListVideoUtils

```
public void setCachePath(File cachePath)

public void setObjects(Object[] objects)

public void setMapHeadData(Map<String, String> mapHeadData)

```


### 1.2.9

* Added an interface for download speed.

```
/**
 * Network speed
 * Note that if caching is enabled here, because the local proxy is read, there is still speed after the cache is successful
 * When you open the cached local file again, the network speed will return to 0. Because you are playing a local file
 */
public long getNetSpeed()

/**
 * Network speed
 * Note that if caching is enabled here, because the local proxy is read, there is still speed after the cache is successful
 * When you open the cached local file again, the network speed will return to 0. Because you are playing a local file
 */
public String getNetSpeedText()

```

### 1.2.8

* Upgrade IJKPlayer to 0.7.5.
* Added changing playback speed (speed of 0-2), but only supports 6.0 and above.

```
/**
 * Playback speed
 */
public void setSpeed(float speed)
```

### 1.2.7
* Modified that the control UI is not popped up when replaying in loop playback.
* Modified the actionBar problem of FragmentActivity.


### 1.2.6

* Fixed the full-screen callback problem of the StandardGSYVideoPlayer interface.
* Added a loop playback interface.

```

public void setLooping(boolean looping)

```


### 1.2.5

* Added a new interface to support direct horizontal screen lock interface.
* Turn off full-screen animation and use the combined interface.

##### GSYVideoPlayer

```
/**
 * Full-screen animation
 *
 * @param showFullAnimation Whether to use full-screen animation effect
 */
public void setShowFullAnimation(boolean showFullAnimation)

/**
 * Whether to enable automatic rotation
 */
public void setRotateViewAuto(boolean rotateViewAuto)

/**
 * Lock the screen horizontally as soon as it is full screen, the default is false for vertical screen, can be used with setRotateViewAuto
 */
public void setLockLand(boolean lockLand)
```

##### ListVideoUtil

```
/**
 * Whether to rotate automatically
 *
 * @param autoRotation Whether to support gravity rotation
 */
public void setAutoRotation(boolean autoRotation) {
    this.autoRotation = autoRotation;
}

/**
 * Whether to be horizontal immediately in full screen
 *
 * @param fullLandFrist If so, it will switch to horizontal screen when in full screen
 */
public void setFullLandFrist(boolean fullLandFrist) {
    this.fullLandFrist = fullLandFrist;
}

/**
 * Full-screen animation
 *
 * @param showFullAnimation Whether to use full-screen animation effect
 */
public void setShowFullAnimation(boolean showFullAnimation) {
    this.showFullAnimation = showFullAnimation;
}
```


### 1.2.4

* Compatible API modified to 16, full-screen animation compatible with all APIs.


### 1.2.3

* Added dependencies of X86 type, individuals can add the support type they want in the build of the APP according to their hobbies.

arm64 and -86_64 are not added, if you need to add them yourself, because the minimum compilation requires API21

```
android {
···
defaultConfig {
    ···
    ndk {
        //Set the supported SO library architecture
        abiFilters 'armeabi', 'armeabi-v7a', 'x86'
    }
}

```


### 1.2.2

* Opened the interfaces for getting duration and total duration.
* Added the onPrepared callback for the completion of preparing the video in VideoAllCallBack.

```

 listVideoUtil.getDuration()
 listVideoUtil.getCurrentPositionWhenPlaying();

 GSYVideoPlayer.getDuration()
 GSYVideoPlayer.getCurrentPositionWhenPlaying();

```


### 1.2.1

* Adjusted the situation where the small window callback intercepts errors.
* Added SampleListener to update the page when the close button is clicked in the list small window.

```
//The callback handles the reply page when the small window close is clicked
listVideoUtil.setVideoAllCallBack(new SampleListener(){
    @Override
    public void onQuitSmallWidget(String url, Object... objects) {
        super.onQuitSmallWidget(url, objects);
        //Greater than 0 means there is playback, //The corresponding playback list TAG
        if (listVideoUtil.getPlayPosition() >= 0 && listVideoUtil.getPlayTAG().equals(ListVideoAdapter.TAG)) {
            //The current playback position
            int position = listVideoUtil.getPlayPosition();
            //When it is not visible
            if ((position < firstVisibleItem || position > lastVisibleItem)) {
                //Release the video
                listVideoUtil.releaseVideoPlayer();
                listVideoAdapter.notifyDataSetChanged();
            }
        }
    }
});
```

### 1.2.0

* Removed some useless dependent libraries and upgraded IJKPlayer to 0.7.4.

Easier to import, reducing useless dependencies, and removing the problem of needing to configure gradle.properties when importing.

### 1.1.9

* Fixed the callback result of the callback interface VideoAllCallBack, added comments, which can be overridden after inheritance as needed.

There are interface callbacks from full screen to non-full screen, from small window to non-full screen, end playback error touch, etc., added Debuger, which can enable or disable debugging output.

### 1.1.8

* Added handling to clear the cache file if a playback exception occurs in the Cache file (prevention).
* StandardGSYVideoPlayer adds some UI configuration interfaces.

```
/**
 * Bottom progress bar - pop-up
 */
public void setBottomShowProgressBarDrawable(Drawable drawable, Drawable thumb)


/**
 * Bottom progress bar - non-pop-up
 */
public void setBottomProgressBarDrawable(Drawable drawable)

/**
 * Sound progress bar
 */
public void setDialogVolumeProgressBar(Drawable drawable)


/**
 * Middle progress bar
 */
public void setDialogProgressBar(Drawable drawable)

/**
 * Middle progress bar font color
 */
public void setDialogProgressColor(int highLightColor, int normalColor)

```

### 1.1.7

* Added a second type of list ListVideoUtil that supports draggable small windows.

```
@Override
public void onScroll(AbsListView view, int firstVisibleItem, int visibleItemCount, int totalItemCount) {
    int lastVisibleItem = firstVisibleItem + visibleItemCount;
    //Greater than 0 means there is playback, //The corresponding playback list TAG
    if (listVideoUtil.getPlayPosition() >= 0 && listVideoUtil.getPlayTAG().equals(ListVideoAdapter.TAG)) {
        //The current playback position
        int position = listVideoUtil.getPlayPosition();
        //When it is not visible
        if ((position < firstVisibleItem || position > lastVisibleItem)) {
            //If it is a small window, no need to handle it
            if (!listVideoUtil.isSmall()) {
                //Small window
                int size = CommonUtil.dip2px(ListVideo2Activity.this, 150);
                listVideoUtil.showSmallVideo(new Point(size, size), false, true);
            }
        } else {
            if (listVideoUtil.isSmall()) {
                listVideoUtil.smallVideoToNormal();
            }
        }
    }
}
```

### 1.1.6
* Optimized the full-screen effect of the second type of list ListVideoUtil, which is consistent with the full-screen effect of the first list. The two full-screen effects add an interface to open and close.

```
/**
 * Full-screen animation
 *
 * @param showFullAnimation Whether to use full-screen animation effect
 */
public void setShowFullAnimation(boolean showFullAnimation)
```

### 1.1.5

* Optimized some UI and added some interesting animations, such as the play button.
* Recommend this animation effect [ENViews](https://github.com/codeestX/ENViews).
* Added a custom inheritance template **SampleExtendsPlayer**, I personally suggest copying **StandardGSYVideoPlayer** and modifying it.

### 1.1.4
* Optimized the full-screen animation of the first type of list, the expansion and return transition is smooth on 5.0 and above, and supports the opening and closing of automatic rotation.
* Fixed the problem that the sliding interface is abnormal in full screen, it automatically becomes sliding in full screen, and can be set in non-full screen.

```
/**
 * Whether the sliding interface can change the progress, sound, etc.
 */
public void setIsTouchWiget(boolean isTouchWiget)

```


### 1.1.2
* Added TAG and position to solve the sliding dislocation problem of the first type of list (list implementation in non-ListVideoUtil mode).

```

videoList.setOnScrollListener(new AbsListView.OnScrollListener() {
    @Override
    public void onScrollStateChanged(AbsListView view, int scrollState) {
    }

    @Override
    public void onScroll(AbsListView view, int firstVisibleItem, int visibleItemCount, int totalItemCount) {
        int lastVisibleItem = firstVisibleItem + visibleItemCount;
        //Greater than 0 means there is playback
        if (GSYVideoManager.instance().getPlayPosition() >= 0) {
            //The current playback position
            int position = GSYVideoManager.instance().getPlayPosition();
            //The corresponding playback list TAG
            if (GSYVideoManager.instance().getPlayTag().equals(ListNormalAdapter.TAG)
                    && (position < firstVisibleItem || position > lastVisibleItem)) {
                //If it slides out, the top and bottom are no, just like Toutiao
                GSYVideoPlayer.releaseAllVideos();
                listNormalAdapter.notifyDataSetChanged();
            }
        }
    }
});

····

holder.gsyVideoPlayer.setPlayTag(TAG);
holder.gsyVideoPlayer.setPlayPosition(position);

```

### 1.1.1
* Added whether the ListVideoUtil is displayed in horizontal screen in full screen, and whether the full screen is automatically rotated.
* Added an interface to hide the status bar and title of ListVideoUtils.
