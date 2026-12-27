# Engines and protocols

[中文](ENGINES_17.md) · [Project](../README.md) · [API and examples](GSYVIDEO_PLAYER_PROJECT_INFO_EN.md)

## Four factories, one UI

| Engine | Factory | Test first |
| --- | --- | --- |
| Android System | `SystemPlaybackEngine::new` | Local and HTTP MP4, HLS, RTSP. Codecs, rate support and tracks depend on the device |
| IJK | `IjkPlaybackEngine::new` | Local, MP4, HLS, RTSP, RTMP. Include native libraries for each target ABI |
| Media3 | `Media3Engine::new` | MP4, HLS, DASH, RTSP, RTMP. Check extensions and available decoders |
| AliPlayer | `AliPlaybackEngine::new` | Verify the app license before testing local, MP4, HLS and production streams |

These are integration targets. Different codecs in the same container can produce different outcomes. Check seeking and replay for VOD. For live playback check sustained progress, interruption, recovery and non-seekable windows. Record results for each actual device and source.

## Adapt controls to the current source

- Query `state.can(Command.SEEK)` before seeking. `getStreamPositionMs()` can jump with a moving live window. Do not use it as a seek target.
- Disable track choice when `TrackSelection` is absent or no usable tracks exist. Resolve IDs again after changing sources. Offer automatic selection only when `canAuto(type)` allows it.
- Media3, IJK and Ali expose `withDecoderPreference`. Verify the selected decoder independently of the requested `DecoderPreference`. Android System delegates selection to the platform.
- For direct IJK HTTPS with certificate verification use `IjkPlaybackEngine.withVerifiedHttps(context, pem)` with a readable, trusted PEM bundle. This bypasses the local proxy and its disk cache.

## Ali authorization

The project integrates `7.20.0-full`. Check media using the [vendor app](https://help.aliyun.com/zh/apsara-video-sdk/demo-for-mediabox-sdk) and [Android sample](https://github.com/MediaBox-Demos/AliPlayer-Android). Follow the [license guide](https://help.aliyun.com/zh/vod/developer-reference/obtain-the-player-sdk-license) for the actual package and signing identity. A true `AliPlaybackException.isLicenseError()` blocks validation. Report it separately from successful playback.

## Check the active decoder

After the first frame, query `session.capability(VideoDecoderInfo.class)`. Media3 reports the initialized decoder name and IJK reports the underlying decoder details. Check for a null capability before calling `getVideoDecoderName()`. An empty string means the name is not available yet. Android chooses the system decoder. AliPlayer requires vendor authorization. A `DecoderPreference` alone cannot establish hardware decoding.

IJK uses EGL for software output by default. This lets a hardware decoder acquire the same surface after a switch. On Android 10 and later, if IJK finds no suitable legacy component, both entry points check the available hardware Codec2 decoders. A custom `overlay-format` overrides the default. After an override, test both switching directions on a device.
