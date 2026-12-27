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

### Filing a report

Include the version, modules, device, API, ABI, page size, engine, protocol, codec, minimal steps and sanitized event sequence. Use reproducible public media or a fixture name. Remove account details, authorization headers, signed query parameters and user files.
