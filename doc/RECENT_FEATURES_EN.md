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

Open [ToolkitActivity](../app/src/main/java/com/example/gsyvideoplayer/session/ToolkitActivity.kt) and drag the timeline. [ToolkitPlayer](../app/src/main/java/com/example/gsyvideoplayer/session/ToolkitPlayer.kt) reads the bundled thumbnail track, crops the sprite and hides the preview on release. Compare the preview with a captured frame after seeking.

Pass a thumbnail track to [GSYVideoPreviewVttParser](../gsyVideoPlayer-java/src/main/java/com/shuyu/gsyvideoplayer/preview/GSYVideoPreviewVttParser.java) using `parse` and a base URL for relative image references. The app fetches, decodes and crops the images. Verify actual seek output separately from the preview.

```text
WEBVTT

00:00:00.000 --> 00:00:01.000
sprite.jpg#xywh=0,0,284,160
```

```java
GSYVideoPreviewProvider previews = GSYVideoPreviewVttParser.parse(vttText, vttUrl);
GSYVideoPreviewFrame frame = previews.getPreviewFrame(positionMs);
```

Parse once on a worker and look up positions in milliseconds while dragging. Hide the preview if `frame == null`. Otherwise load `getImageUrl()` and display a standalone image directly. If `hasCrop()` is true, crop the sprite using `getCropX()`, `getCropY()`, `getCropWidth()` and `getCropHeight()`. Reuse the sprite and check both the current item and drag position before displaying an asynchronous result. Call `previews.release()` when switching sources.

## Screenshots

Choose one of these [StandardGSYVideoPlayer](../gsyVideoPlayer-java/src/main/java/com/shuyu/gsyvideoplayer/video/StandardGSYVideoPlayer.java) methods. The `WithView` variants include controls and subtitle overlays.

```java
player.taskShotPic(frameListener);
player.taskShotPicWithView(frameListener);
player.saveFrame(frameFile, saveListener);
player.saveFrameWithView(compositeFile, saveListener);
```

Handle `null` in the [frame callback](../gsyVideoPlayer-java/src/main/java/com/shuyu/gsyvideoplayer/listener/GSYVideoShotListener.java) and check `success` in the [save callback](../gsyVideoPlayer-java/src/main/java/com/shuyu/gsyvideoplayer/listener/GSYVideoShotSaveListener.java). A source change, invalid output or protected content can prevent capture. For GIFs, give [GifCreateHelper](../gsyVideoPlayer-java/src/main/java/com/shuyu/gsyvideoplayer/utils/GifCreateHelper.java) a dedicated temporary directory. Use `startGif(dir)` to start, `stopGif(file)` to finish and encode, `cancelTask()` to cancel and `release()` on exit.

## Switching quality across URLs

Use **Sources and live streams** for independent URLs of the same program. Save play intent and VOD position, open the new item and restore the position when seeking is supported. See [MediaActivity.changeSource](../app/src/main/java/com/example/gsyvideoplayer/session/media/MediaActivity.kt). Start other programs and live streams without the old offset. Retain the old request and position if your app needs rollback on failure.

## Adaptive quality in Media3

Open **Audio and video tracks**, choose Media3 and load HLS or DASH. For multiple renditions in one manifest, query [track selection](../gsyVideoPlayer-core/src/main/java/com/shuyu/gsyvideoplayer/core/TrackSelection.java) with `session.capability(TrackSelection.class)`. If available, show only `supported` video tracks from `tracks()`. Use `select(track.id)` for a fixed rendition and `auto(TrackSelection.VIDEO)` to restore automatic choice when `canAuto(TrackSelection.VIDEO)` permits it. Refresh IDs after source changes.

## Initialization failures

Observe [`state.error`](EVENTS_EN.md) and offer retry. A `preloadError` alone lets the current item continue. Remove observers and close sessions you own on exit. See [external captions](SUBTITLE_EN.md), [keeping the final frame](KEEP_LAST_FRAME_EN.md), [GL filters](EFFECTS_EN.md), [DLNA casting](CAST_TEST_PLAYBOOK_EN.md) and [release history](UPDATE_VERSION_EN.md).
