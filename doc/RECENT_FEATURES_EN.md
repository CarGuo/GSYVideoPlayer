# Features in 17

[中文](RECENT_FEATURES.md) · [Guides](GSYVIDEO_PLAYER_PROJECT_INFO_EN.md)

| Goal | SDK entry | Verification |
| --- | --- | --- |
| Move a session between views | `PlayerView.setController`, `Player` | [Window handoff](WINDOWS_EN.md) |
| Multi-engine feed | `FeedEngineFactory` | [Prepared handoffs, reversal and background cancellation](SHORT_VIDEO_EN.md) |
| Strict offline playback | `OfflineMediaStore` | [Download, progress, cancellation and misses](CACHE_EN.md) |
| GPU rendering and filters | `GlVideoOutput`, `VideoOutput` | [Compare paused pixels](EFFECTS_EN.md) |
| Pre-roll and mid-roll ads | `AdSchedule` | [Skipping and content restoration](EFFECTS_EN.md) |
| Comments and subtitles | `DanmakuView`, `getOverlayContainer` | [Subtitle example](SUBTITLE_EN.md) |
| Remote playback | `CastRoute` | [Connect, stop and return](CAST_TEST_PLAYBOOK_EN.md) |
| Foldables and compact windows | Output handoff under one owner | [Demo index](DEMO_COVERAGE_17_EN.md) |

## WebVTT seek previews

Pass a thumbnail track to [GSYVideoPreviewVttParser](../gsyVideoPlayer-java/src/main/java/com/shuyu/gsyvideoplayer/preview/GSYVideoPreviewVttParser.java) using `parse` and a base URL for relative image references. The app fetches, decodes and crops the images. Verify actual seek output separately from the preview.

```text
WEBVTT

00:00:00.000 --> 00:00:01.000
sprite.jpg#xywh=0,0,284,160
```
