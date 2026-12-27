# Demo screen index

[中文](DEMO_COVERAGE_17.md) · [Project](../README.md) · [API and examples](GSYVIDEO_PLAYER_PROJECT_INFO_EN.md)

Connect an Android 8.0 or newer phone, run `./gradlew -Pandroid.builder.sdkDownload=false :app:installDebug` and open **GSYVideoPlayer 17**. On the [home screen](../app/src/main/java/com/example/gsyvideoplayer/MainActivity.kt), use **Playback engine** to select Media3, the system player, IJK or a licensed AliPlayer. The choice applies to screens you open next.

Eleven activities host **22 playback entries**, listed in home-screen order. The first column links to the source and the last to integration notes. Feature availability varies by engine, media and device.

## Try the vertical feed first

Choose Media3 on the home screen and open **Short videos · Preload**. The feed starts muted and cycles through four bundled clips across 20 pages. Tap the gauge at the top right. Wait for **Video 2 ready**, swipe up and check **Preload reused**, a new picture and advancing playback. Swipe to the third clip and tap to pause. In **Playback settings**, switch from Media3 to IJK and tap **Apply**. Check the page, position and paused state before resuming and swiping again.

The [feed host](../app/src/main/java/com/example/gsyvideoplayer/compose/host/ShortFeedPlayback.kt) uses `FeedEngineFactory` to prepare one neighbor. Media3 preloads the media source. The other three engines prepare a separate muted instance. The [page output](../app/src/main/java/com/example/gsyvideoplayer/compose/host/FeedOutput.kt) removes the local cover after a texture update. Candidate readiness and the first visible picture are separate events.

| View | Compose | Feed |
| --- | --- | --- |
| [![View playing a local video](../img/readme/v17-view.webp)](../img/readme/v17-view.webp) | [![Compose player](../img/readme/v17-compose.webp)](../img/readme/v17-compose.webp) | [![Vertical feed](../img/readme/v17-feed.webp)](../img/readme/v17-feed.webp) |

## Playback examples

| Home button and source | Try it | What to check |
| --- | --- | --- |
| [Standard View](../app/src/main/java/com/example/gsyvideoplayer/session/StandardViewActivity.kt) | Use **Media** to switch from local H.264 to Audio · MP3. | `PlayerView` stays bound to the session. Check the change from first-frame time to [audio readiness](EVENTS_EN.md). |
| [Native Compose](../app/src/main/java/com/example/gsyvideoplayer/session/StandardComposeActivity.kt) | Pause a local clip and switch from Media3 to the system player under **Playback engine**. | [`Player` and `rememberPlaybackState`](COMPOSE_USE_EN.md) bind the new session. Check the session ID, position and pause state. |
| [Short videos · Preload](../app/src/main/java/com/example/gsyvideoplayer/compose/host/VerticalShortVideoComposeActivity.kt) | Swipe vertically and tap to pause. Where supported, hold for 2× speed and release. | [Selection waits for the page to settle](SHORT_VIDEO_EN.md). Disable **Preload next video** and check for **Normal load** after swiping. |

## Presentation and casting

| Home button and source | Try it | What to check |
| --- | --- | --- |
| [Standard widget and fullscreen](../app/src/main/java/com/example/gsyvideoplayer/session/WidgetActivity.kt) | Enter fullscreen, seek, then press Back. | [`StandardGSYVideoPlayer`](WIDGET_EN.md) transfers the session between windows. The first Back exits fullscreen at the current position. |
| [OpenGL filters](../app/src/main/java/com/example/gsyvideoplayer/session/effects/EffectsActivity.kt) | Pause and tap **Next filter** to compare monochrome, warm and negative. | [`GlVideoOutput`](EFFECTS_EN.md) redraws the paused frame. The position should stay fixed. |
| [Timed comments](../app/src/main/java/com/example/gsyvideoplayer/session/effects/EffectsActivity.kt) | Enter text, tap **Show comment**, then pause and seek. | [`DanmakuView`](EFFECTS_EN.md) follows the playback clock and displays comments for the new time. New comments stay local. |
| [Pre-roll and mid-roll ads](../app/src/main/java/com/example/gsyvideoplayer/session/effects/EffectsActivity.kt) | Skip the pre-roll after 2 seconds. Let the main video reach 8 seconds for the mid-roll. | The screen uses [`AdSchedule`](EFFECTS_EN.md) to disable seeking during ads and resume content where it left off. |
| [Cast to a TV](../app/src/main/java/com/example/gsyvideoplayer/session/cast/CastActivity.kt) | Enter a public HTTP(S) URL without credentials. Tap **Find receivers** and choose only a trusted DLNA device on the same LAN. | [`CastRoute`](CAST_TEST_PLAYBOOK_EN.md) sends the full URL. Tap **Stop casting and return to phone** and check that the TV stops and audio never overlaps. |

## Media and storage

| Home button and source | Try it | What to check |
| --- | --- | --- |
| [Sources and live streams](../app/src/main/java/com/example/gsyvideoplayer/session/media/MediaActivity.kt) | Enable **Keep position when switching videos** for VOD. Use **Enter URL** and check **Live stream** for a live source. | [Live inputs](ENGINES_17_EN.md) skip VOD position restoration. RTMP automatically uses live mode. |
| [Downloads and offline playback](../app/src/main/java/com/example/gsyvideoplayer/session/media/MediaActivity.kt) | Choose an online MP4, tap **Download**, keep the screen open until it finishes, then tap **Check local copy**. | **Play offline** becomes available after [`OfflineMediaStore`](CACHE_EN.md) verifies the copy. Disconnect from the network and try playback. |
| [SRT and WebVTT captions](../app/src/main/java/com/example/gsyvideoplayer/session/media/MediaActivity.kt) | Switch caption samples, change the size, tap **500 ms later** and seek. | The [caption overlay](SUBTITLE_EN.md) reads the session clock. Check the adjusted timing and text. |
| [Audio and video tracks](../app/src/main/java/com/example/gsyvideoplayer/session/media/MediaActivity.kt) | Switch audio tracks in the dual-track clip. Audio is on by default. Try **Video quality** with a multi-bitrate source. | [`TrackSelection`](ENGINES_17_EN.md) determines available choices. Listen for a change in pulse rate and check the track counts. |
| [Video decoder preference](../app/src/main/java/com/example/gsyvideoplayer/session/media/MediaActivity.kt) | With Media3 or IJK, tap **Engine default** and select **Prefer hardware** or **Prefer software**. | Changing [decoder preference](ENGINES_17_EN.md) recreates the session and restores VOD position. Check the active decoder shown after the first frame. The system player chooses automatically. |

## Lists and windows

| Home button and source | Try it | What to check |
| --- | --- | --- |
| [Episodes and autoplay](../app/src/main/java/com/example/gsyvideoplayer/session/library/LibraryActivity.kt) | Choose episode 2, enable **Play next episode automatically** and let it finish. | The [queue](USE_EN.md) advances to episode 3. Repeat with autoplay off and check that the selection stays put. |
| [Two independent players](../app/src/main/java/com/example/gsyvideoplayer/session/library/LibraryActivity.kt) | Pause and resume each video, then tap **Switch audio to video 2**. | [Two controllers](WINDOWS_EN.md) advance independently. The original stream mutes before the other becomes audible. |
| [Mini player and picture-in-picture](../app/src/main/java/com/example/gsyvideoplayer/session/library/LibraryActivity.kt) | Tap **Open mini player**, then **Expand player**. On supported devices try **Enter system picture-in-picture**. | The [in-app window](WINDOWS_EN.md) changes layout while playback continues. System PiP depends on device support and permission. |
| [TV remote controls](../app/src/main/java/com/example/gsyvideoplayer/session/library/LibraryActivity.kt) | Use OK to toggle playback, left or right to seek and Down to focus the episode buttons. Press OK to select. Up on the video plays the previous episode. | [Remote controls](WINDOWS_EN.md) seek in 10-second steps bounded by the start and end of the clip. |
| [Foldable layout](../app/src/main/java/com/example/gsyvideoplayer/session/library/LibraryActivity.kt) | Unfold the device or change the hinge angle. | The [window layout](WINDOWS_EN.md) places video and controls on opposite sides of a separating fold. Check for overlap. |
| [Player in a web page](../app/src/main/java/com/example/gsyvideoplayer/session/library/LibraryActivity.kt) | Choose an episode link in the bundled web page and resize the window. | The [native player](WINDOWS_EN.md) handles selections from the local WebView. Resizing should keep the current episode playing. |

## Three end-to-end integrations

| Entry and source | Try it | Check |
| --- | --- | --- |
| [Compose controls and embedded View](../app/src/main/java/com/example/gsyvideoplayer/session/ComposeWidgetsActivity.kt) | Try `GSYComposePlayer`, then select `GSYVideoPlayerView`. | Both [Compose integrations](COMPOSE_USE_EN.md) use the engine selected on the home screen. Check fullscreen, Back and audio when backgrounding. |
| [Autoplay, detail and picture-in-picture](../app/src/main/java/com/example/gsyvideoplayer/session/ListDetailActivity.kt) | Scroll to a new video, let the list settle and open its details. Return to the list. On supported devices, enter picture-in-picture and switch apps. | The same controller follows the item. Position remains continuous with only one audio stream. |
| [Capture, GIF, previews, subtitles and effects](../app/src/main/java/com/example/gsyvideoplayer/session/ToolkitActivity.kt) | Scrub the sample, switch captions, GL filters, LUTs or watermark, then capture a frame and record a GIF. | [Seek previews](RECENT_FEATURES_EN.md) use WebVTT timings and sprite coordinates. [Subtitles](SUBTITLE_EN.md) use a caption track. Inspect both output files. |

The [widget gallery](../README.md#original-demos) preserves earlier recordings. In the feed, switch between fit and fill. See [display options](DISPLAY_EN.md) for mirroring, rotation and blur.

## Suggested checks

1. Start with local H.264, pause, seek and replay. Repeat with another engine.
2. Use the dual-track clip and local SRT or WebVTT subtitles. Confirm that the selected stream and displayed controls agree.
3. Try progressive MP4, HLS VOD, rolling live media and supported RTSP or RTMP inputs. Match the live option to the actual stream.
4. Swipe forward and immediately reverse, then background and restore. Record the content position at an ad break. Compare filters on the same paused frame.
5. Connect to a physical DLNA receiver and listen for overlapping audio after returning to the phone.

[Run device checks](DEVELOPMENT_EN.md) · [Offline data](CACHE_EN.md)
