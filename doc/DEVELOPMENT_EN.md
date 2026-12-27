# GSYVideoPlayer 16.0.0 Development & Verification Record

> **[中文版](DEVELOPMENT.md)**

## 1. Release Summary

Version **`16.0.0`** completes the architecture refactoring started after `v15.0.0` (`9d37a8f8`), preserving the default IJK backend and existing Java/Kotlin public signatures while fixing session-ownership, caching, rendering, Compose, R8, and toolchain-compatibility bugs.

### Highlights

- The [native bundle](IJK_FFMPEG6_NATIVE.md) retains FFmpeg **n6.1.7** and OpenSSL **3.5.10**. [Three source patches](../third_party/gsy-ijk/README.md) fix excessive waits at loop boundaries, terminal reads that could restart playback, mismatched HTTP ranges and SoundTouch integer overflow. The default GSY callback allows one eligible retry per player for `ijkhttphook:` and defers to explicit FFmpeg reconnect options. Recovery requires a strong ETag, matching final URL and size, and the exact byte range.

- **PlaybackSession & Snapshot**: One `PlaybackSession` per `prepare`, freezing factories, headers, options, speed, and MediaCodec flags. Read-only `getPlaybackSnapshot()` / `controller.playbackSnapshot` expose `sessionId`, `attemptId`, `outputId`, `playRound`, `seekId`, `eventSeq`, `phase`, `playRequested`, `suppressions`, `actualPlaying`, `waitingFor`, `totalWaitingMs`, and `hardwareDecoderObserved` without URLs or headers.
- **Factories and sessions**　Set player and cache factories together. Seek callbacks settle only their original operation. Replay invalidates old completion events. Wait for the main-thread success callback from `releaseMediaPlayer(callback)` before quitting an owner thread. A failed receipt means release was unconfirmed. Queue failure reports `extra=-193`.
- **Mute and focus**　Use `setMuteWhenInline(true)` for lists, `setSessionMuted` after prepare for temporary mute and `setNeedMute` for a persistent preference. Built-in players multiply the requested channel levels by 0.2. Use `IPlayerManager.setVolume` so changes during mute or ducking survive focus gain. Players without tracked gain, custom initializers with unknown levels and `setPauseWhenAudioDucked(true)` use pause.
- **Proxy**　A subscription reuses a healthy writer and can replace a failed one once requests drain. Continuations and direct seeks validate the strong ETag and known length. Chunked 206 responses must match the advertised range. An unknown total requires a later response confirming EOF. Unverifiable cross-response splicing fails. A continuous sequential response can play without a strong ETag.
- **Preview and cleanup**　UI-thread preview reads memory. Warm a cold cache with `probeCacheAsync`. Main-thread cleanup is asynchronous and delegates to the selected backend. Legacy entries require a recognized proxy filename or an unlocked, UID-marked Exo directory with v3 spans. Unknown files, links and retained downloads survive.
- **Media3**　Media3 separates playback cache from retained downloads. Run `CacheHelper.inspect` off the UI thread. Export uses one complete copy. Gaps fail offline and trigger a full network read if allowed. MP4 validation checks a video track, sample tables or fragments, and media data before publication.
- **GIF and subtitles**　Source images remain caller-owned. Live recording samples for up to 60 seconds. Staging is limited to 64 MiB including the trailer. Atomic publication needs separate space. Subtitle requests drop custom headers across origins.
- **Compose and windows**　Call `setHeaders` before each `setUp`. Only the latest valid request may start after a transition. Disposal removes the window and restores system bars even during an exit animation.
- **Cast**　Discovery callbacks belong to one scan. Control writes are serialized. A failed position query cannot invalidate a successful playback status. The demo waits for a confirmed stop and a foreground host before resuming locally. Manual IP selection requires exactly one discovered device.
- **R8 full mode**　Gradle 9.6.0, AGP 9.5.3, Kotlin 2.2.10 and R8 9.5.29. `gsyvideoplayer-exo2` brings in `media3-cast` at runtime with Cast Framework 22.1.0. Apps importing Google Cast APIs must declare their own SDK dependency. Excluding the transitive standard library only on the Cast runtime edge prevents AGP 8 from aligning the compile classpath to Kotlin 2.1. The aggregate resolves 2.0.20 and both Compose graphs resolve 2.0.21. Direct Media3 Cast imports still require a compiler that accepts Cast Framework metadata 2.1.

## 2. Host Migration Checklist

See the full migration table in [UPDATE_VERSION_EN.md](UPDATE_VERSION_EN.md#v1600-2026-12-27). Key action items:

1. Supply headers before each setup, even for the same URL. A rejected plain View setup retains staged headers only for a retry at that URL. Explicit, lazy, Builder and playlist calls own their headers, including an empty set. Compose consumes `setHeaders` once.
2. Migrate Activities not extending `GSYBaseActivityDetail` from `GSYVideoManager.onPause()`/`onResume()` to `player.getCurrentPlayer().onHostPause()`/`onHostResume()`.
3. Delete `prepareAsyncInternal()` overrides on custom `IjkExo2MediaPlayer` subclasses; override `createTrackSelector()` / `bindMediaSource(ExoPlayer)` instead.
4. Delete `startPrepare()` overrides on custom `GSYVideoView` subclasses; override `prepareSource(GSYVideoViewBridge, Map)` instead.
5. In custom `GSYVideoBaseManager` subclasses, use `setDisplayOutput`, `executePlayerCommand`, `postSourceEvent`, and ensure `HANDLER_PREPARE` sends a `GSYModel`.
6. In `ListGSYVideoPlayer` subclasses holding custom `GSYVideoModel` subtypes, override `copyPlaylistItem(GSYVideoModel)`.
7. With the three-ABI aggregate or `ex_so` and RTMP, use `ndk { abiFilters "arm64-v8a", "armeabi-v7a", "x86_64" }`.
8. The IJK init callback now tracks channel levels through a proxy. Change volume through its `player.setVolume` or `IPlayerManager.setVolume`. Use `IPlayerInitSuccessListener.unwrap(player)` for IJK-specific methods, or register `IPlayerInitSuccessListener.withRawPlayer(oldListener)` for existing casts. Direct native volume writes after unwrapping cannot be read back.
9. Keep the same Compose controller across inline and detail surfaces. Moving the output preserves the playback session and user pause. An explicit release or source replacement cancels a queued start. Natural completion of the previous item leaves a newer setup intact.

## 3. Reproducible Verification

```bash
bash tests/verify-release.sh -Pandroid.builder.sdkDownload=false
bash third_party/rtmp-client/verify-aar.sh
```

`tests/verify-release.sh` executes:
- Host session lifecycle regressions (`tests/rtsp-session/run_host_tests.py`: 48 legacy + 40 session checks).
- Unit tests across `java`, `exo_player2`, `proxy_cache`, `cast`, `compose` (Debug & Release), and `app`.
- Release Lint for seven library modules, the demo, the Java and Compose consumers and the playback lab.
- Local publication and POM + Gradle `module.json` checks across all 15 modules for both `github` (`com.shuyu`) and `mavenCentral` (`io.github.carguo`) channels, verifying both `jUPnP/Jetty` isolation and direct `kotlin-stdlib` declarations.
- Compose `GSYPlayerController.class` `@kotlin.Metadata(mv=[2,0,0])` verification.
- R8 full mode APK and AAB builds for the demo, the Java and Compose consumers and the playback lab. Run `python3 tests/r8-consumer/run-installed.py` for the installed Java consumer and add `--compose` for the Compose build.
- All three published compile graphs are checked using Kotlin 1.9.20, 2.0.21, 2.1.0 and 2.2.10 with Android SDK classes. The 12 smaller metadata checks are separate. The Compose APK additionally exercises the actual Kotlin 2.2.10 compiler plugin.
- IJK 3-ABI SHA-256 and 64-bit 16 KiB ELF alignment checks.

The [standalone legacy host](../tests/kotlin-legacy-host/build.gradle) compiles an Android app with AGP 8.13.1, Kotlin 1.9.20 and Compose Compiler 1.5.5. After the main script has produced the local artifacts, run `"$GRADLE_814" -p tests/kotlin-legacy-host -Pandroid.builder.sdkDownload=false assembleRelease` with an existing Gradle 8.14 executable.

The release checks covered 88 host cases and 260 tests per build variant (Java 28, Media3 20, proxy 18, Cast 18, Compose and cross-module 141, demo 35). All 520 Debug and Release executions passed without skips. A separate rerun covered the original 20 contract cases. The current suite also checks permanent focus loss. Across the original ten Release Lint reports, 743 of 888 warnings were resolved. The remaining 145 comprise 127 in the demo, 17 in the Java player and one Kotlin dependency advisory. No new warning or error was added to those reports. The demo still permits user-selected HTTP streams and local receivers. That policy belongs to the demo APK only.

[Compose regression tests](../gsyVideoPlayer-compose/src/test/java/com/shuyu/gsyvideoplayer/compose/native_/GSYPlayerLifecyclePauseTest.kt) cover explicit Builder values, startup seeks, cancellation, queued setup and lazy playback. Two R8 runs on PLP110 covered extensionless HLS preload, DASH, MP4 source changes and sliding-window live HLS. The device used 4 KiB pages. The 16 KiB checks covered file alignment only.

Screen-on requests now follow each visible player across windows. Playback and prefetch share a cache writer while holding separate subscriptions. The demo uses Media3 certificate validation, updates default headers on subsequent requests and releases Cast receiver sessions independently. TV seeking waits for the last directional key and cancels on ownership changes. See the [device test procedure](../tests/r8-consumer/DEVICE.md) for old-toolchain, network and playback checks.

The three dependency graphs passed 12 compiler checks using Gradle module metadata and 12 more using POMs alone. The separate legacy host also built an optimized APK with R8 Full 8.13.17. See [device samples](DEVELOPMENT.md#真机样本) for runtime coverage.

The three ABI sets matched the manifest across 138 IJK copies. All 64-bit ELF files and six APKs passed alignment checks. Four AABs specified `PAGE_ALIGNMENT_16K`. Local bundletool 1.18.3 splits covered 12 SDK variants and 36 native APKs. The 201 uncompressed native entries were 16 KiB aligned. All 108 IJK entries matched the reference and all 129 64-bit ELFs met the alignment requirement. This did not exercise Play delivery. On the arm64 PLP110, the rebuilt FFmpeg library read a trusted HTTPS fixture, reported truncation and rejected the wrong CA or hostname before sending any HTTP request. The previous and patched lab APKs differed only in the nine IJK entries. With looping enabled, the patched build reported terminal errors for direct truncation, a changed ETag and an empty retry. A valid range resumed playback.

**Cloud results before the native update.** The same R8 Full test APK pair passed eight physical device configurations in Firebase Test Lab, including a 32-bit Galaxy A13 and a Galaxy A56 on API 35 and 36. All eight processes reported 4096-byte pages. The standard ARM64 virtual configurations on API 36 and 37 and the separate API 36 backcompat configuration each reported 16384 bytes at runtime. The three backends completed 66 seeks and 75 fullscreen round trips in total. Both directions required two distinct frame updates, a frame no older than 500 ms, advancing position and nonblack pixels. See the [device matrix](DEVELOPMENT.md#云端实体机与-16-kib-运行验证). The runner dependency failure, OEM launch restriction, system player rewind and stale frame cases are recorded separately.

On an arm64 PLP110 running API 37 with 4 KiB pages, the updated R8 Full test apps passed 21 Java backend flows and 9 Compose backend flows. The latter included 27 moves with one prepare per stream, advancing output IDs, pause checks, position checks and nonblack texture samples. This includes one run per app with a temporary OPENED framework override, restored and verified after each run. The physical phone remained closed. The Java app injected the transient focus callback. These tests used a muted local video. After a system sleep immediately before the initial Compose run, the wait for video timed out. The same APK and checks passed after waking the device. The older Kotlin 1.9.20 host also passed two runs on all three backends. All four installed APKs matched the signed test builds. All 504 Java and 511 Compose entries outside the signature records matched the unsigned builds. See [device samples and artifact hashes](DEVELOPMENT.md#真机样本).

On the same device, nine HTTP runs recovered after roughly five seconds of throttling followed by five seconds without data. Three MP4 responses were truncated. All three backends requested the exact remaining range, with the IJK retry hook enabled for that run. The system player took about ten seconds to display the first frame in both MP4 cases. IJK and Media3 also passed four RTSP runs covering direct playback and initial redirects. See the [network results](DEVELOPMENT.md#真机弱网和-rtsp).

A fresh 600-second IJK loop run completed 28 wraps. The longest texture gap was 350 ms, compared with 1673 ms on 15.0.0, which failed the wrap-count check. The new run passed both release checks. A separate attempt interrupted by Android activity recreation was excluded. See the [long playback results](DEVELOPMENT.md#长时间播放与内核切换).

Additional [playback and SDK tests](DEVELOPMENT.md#点播直播与-sdk-补测) covered HTTP and HTTPS MP4, HLS on demand and live on all three backends, RTMP on IJK and Media3, and DASH on Media3. Android content files and asset slices passed forward and backward seek checks after the IJK input fix. The Media3 fixture verified extensionless manifests, asset paths, cache inspection and offline export. Unindexed FLV played sequentially. Media3 declined a seek with −38 and continued playback. Indexed FLV supported seeking.

## 4. Remaining Device Validation Scope

Real hardware coverage still recommended before production rollout:
- 16 KiB page-size physical device runtime.
- Physical DLNA TV renderer disconnect / control-rejection recovery.
- Real weak-network / process-kill offline cache recovery.
- Physical foldable posture transitions.
- Audible output, Bluetooth routing and power impact of the [SoundTouch fix](../third_party/gsy-ijk/patches/soundtouch.patch) for [#4280](https://github.com/CarGuo/GSYVideoPlayer/issues/4280).
