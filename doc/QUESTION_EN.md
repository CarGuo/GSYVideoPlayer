# Troubleshooting playback

[中文](QUESTION.md) · [Guides](GSYVIDEO_PLAYER_PROJECT_INFO_EN.md)

### Progress or sound without visible video

Compare `selection`, `ready`, `firstFrameMs` and displayed pixels. `active` means playback is permitted. A first-frame event alone cannot establish visibility. During handoff check surface validity, foreground ownership and old-window teardown order. For audio-only streams use `audioReady`. See [events and errors](EVENTS_EN.md).

### Seeking is unavailable on a live stream

Use `state.can(Command.SEEK)` to enable the control. Stream time can jump on sliding windows. Avoid seeking with `getStreamPositionMs()`. An HLS suffix alone cannot distinguish VOD from live content. Mark live items with `live(true)`.

### Next-page playback is slow after preparation

Record candidate preparation, `warmSelection`, first-frame events and visible texture delivery separately. Network policy, memory pressure, reversal and live flags can cancel a candidate. Check the device's ability to prepare a second decoder. See [feed policy](SHORT_VIDEO_EN.md).

### Offline playback fails

Check `supports` and `inspect` against the exact source, headers and directory. Require a complete matching request. Preserve cache-miss errors without connecting to the origin. See [cache and downloads](CACHE_EN.md).

### IJK library or network errors

Use matching FFmpeg, player and SDL files. Check the installed ABI, [build guide](BUILD_SO_EN.md) and [codec inventory](DECODERS_EN.md). For direct HTTPS certificate verification use `withVerifiedHttps`. Check CA trust, hostname and expiration separately.

### Ali authorization fails

Test media using the [vendor app](https://help.aliyun.com/zh/apsara-video-sdk/demo-for-mediabox-sdk), then check your actual package and signature. If `isLicenseError()` is true, record only the numeric error code. See the [isolated test host](../tests/session-consumer/README.md).

### Integration and shrinking

- **Release-only failures.** Check [dependencies](DEPENDENCIES_EN.md) and the [minified consumer](../tests/r8-consumer/build.gradle). Look for mixed runtime versions, retrace the stack and inspect custom factories, reflection and JNI entry points before adding keep rules.
- **`UnsatisfiedLinkError`.** Inspect the installed APK or ABI split for `libijkffmpeg.so`, `libijkplayer.so` and `libijksdl.so`. IJK supports `arm64-v8a`, `armeabi-v7a` and `x86_64`. Use the relevant ABI artifacts or `ex_so`. Run `adb shell getprop ro.product.cpu.abilist` and `adb shell getconf PAGE_SIZE` to check the device. Investigate codecs after confirming that the libraries load.

### Fullscreen stops, rotation restarts or the cover turns black

A recycled row must leave the session owned by the fullscreen window alive. Detach a custom Surface by identity. Before Activity recreation save the item, position, mute and pause intent. See [window handoff](WINDOWS_EN.md), [rotation](ORIENTATION_EN.md) and [cover handling](KEEP_LAST_FRAME_EN.md).

### Cookies, headers and initial position

Put only the headers intended for this origin, including `Cookie` if required, in `Map<String, String> requestHeaders`. Rebuild the item when accounts or signatures change. Redact credentials in logs.

```java
PlaybackItem item = new PlaybackItem.Builder(mediaId, url)
    .headers(requestHeaders).live(isLive).cache(!isLive && useCache).build();
session.setMediaItem(item);
session.play();
```

Standard widgets support `GSYVideoOptionBuilder.setMapHeadData(requestHeaders)` and `setSeekOnStart(ms)`. For a session, check `state.can(Command.SEEK)` before calling `session.seekTo(ms)`. For HTTP 400, check that non-ASCII path segments were encoded once. For 403 or 404, inspect expiration, redirects and final paths without rewriting signed query strings.

### HLS caching

- **Stale live playlists.** Use `setCacheWithPlay(false)` on 16.0.0 widgets. In 17 set `live(true)` and disable caching. The built-in [Media3 router](../gsyVideoPlayer-media3/src/main/java/com/shuyu/gsyvideoplayer/media3/Media3DataSourceRouter.java) fetches online playlists and HLS keys from upstream while allowing media and initialization segments in the playback cache. The progressive HTTP proxy skips HLS.
- **Local m3u8 or extensionless input fails.** Check child playlists, relative segments, key URLs and permissions. For extensionless HLS confirm a server MIME type of `application/vnd.apple.mpegurl`. Verify all required data before offline use.
- **Slow startup, seek drift or repeated buffering.** Disable preloading and disk caching separately on the same source. Compare first frames, segment latency and Range responses. Long keyframe intervals increase seek cost. Wait for seeking to settle, inspect output and check `seekError`. The standalone IJK engine in 17 enables `enable-accurate-seek`.

### RTSP plays on IJK but Media3 shows no frame

For `missing sprop parameter`, inspect the H.264 SDP returned by DESCRIBE. The `a=fmtp` line should contain `sprop-parameter-sets` with SPS and PPS matching the bitstream. TCP and timeout adjustments cannot supply missing data. See [Media3 RTSP formats](https://developer.android.com/media/media3/exoplayer/rtsp).

### 28. How IJK options reach the player

The standalone [IjkPlaybackEngine](../gsyVideoPlayer-ijk/src/main/java/com/shuyu/gsyvideoplayer/ijk/IjkPlaybackEngine.java) sets startup, SoundTouch and accurate seeking itself and ignores global options. The example below applies only to the shared [IjkPlayerManager](../gsyVideoPlayer-java/src/main/java/com/shuyu/gsyvideoplayer/player/IjkPlayerManager.java) path. Set [VideoOptionModel](../gsyVideoPlayer-base/src/main/java/com/shuyu/gsyvideoplayer/model/VideoOptionModel.java) entries before preparation. The manager copies the list. For an RTSP server supporting TCP, preserve other options and set a 20-second timeout.

```java
GSYVideoManager manager = GSYVideoManager.instance();
int format = IjkMediaPlayer.OPT_CATEGORY_FORMAT;
List<VideoOptionModel> options = new ArrayList<>();
List<VideoOptionModel> current = manager.getOptionModelList();
if (current != null) {
    for (VideoOptionModel item : current) {
        if (item == null) continue;
        if (item.getCategory() == format && ("rtsp_transport".equals(item.getName())
                || "timeout".equals(item.getName()))) continue;
        options.add(item);
    }
}
options.add(new VideoOptionModel(format, "rtsp_transport", "tcp"));
options.add(new VideoOptionModel(format, "timeout", 20_000_000));
manager.setOptionModelList(options);
```

| Category | Options | What to check |
| --- | --- | --- |
| FORMAT | `rtsp_transport`, `timeout` | RTSP timeout uses microseconds. `20_000` is only 20 milliseconds |
| FORMAT | `probesize`, `analyzeduration` | Bytes and microseconds respectively. Short probes can miss tracks or rotation metadata |
| PLAYER | `rtsp-live-max-buffer-ms` | The default 0 disables it. Values from 500 to 60000 ms discard old live media at 1×. Reconnection is separate |
| PLAYER | `soundtouch`, `framedrop` | The former selects rate processing, the latter handles late frames. Measure media time against elapsed time to verify speed |
| CODEC | `skip_loop_filter` | Skipping loop filtering can affect picture quality. Compare decoders at the same resolution and frame rate first |

[IJK categories](../img/code/option1.jpg) · [Configuration to preparation](../img/code/option2.jpg) · [Native options](DECODERS_EN.md)

### IJK interruptions, speed and track selection

- **HTTP interruptions.** The direct IJK recovery callback permits at most one retry per instance. Explicit `Range` or `If-Range` disables this retry. After a terminal error the host can call `play()` to start a fresh attempt.
- **Clock stalls on startup.** Check the first frame, audio playback head and elapsed media time independently. Version 17 fixes premature draining during SoundTouch transitions on Xiaomi. See [native regression notes](IJK_FFMPEG6_NATIVE.md).
- **Silent video or ineffective track changes.** Check mute, focus and available tracks. Use [track selection](ENGINES_17_EN.md) and refresh IDs after a source change. The default native IJK libraries omit subtitle decoders. Use [external captions](SUBTITLE_EN.md) for MKV.

### Filing a report

Include the version, modules, device, API, ABI, page size, engine, protocol, codec, minimal steps and sanitized event sequence. Use reproducible public media or a fixture name. Remove account details, authorization headers, signed query parameters and user files.
