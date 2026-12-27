# Demo screen index

[中文](DEMO_COVERAGE_17.md) · [Project](../README.md) · [API and examples](GSYVIDEO_PLAYER_PROJECT_INFO_EN.md)

Select an engine on the home screen, then open an example. Eight screens host 19 playback entries. Changing the picker changes the factory for the next screen. Independent sessions keep their own factory. Treat navigation counts separately from observed playback and output.

| Source | Examples |
| --- | --- |
| [StandardViewActivity](../app/src/main/java/com/example/gsyvideoplayer/session/StandardViewActivity.kt) | Standard View |
| [StandardComposeActivity](../app/src/main/java/com/example/gsyvideoplayer/session/StandardComposeActivity.kt) | Native Compose |
| [WidgetActivity](../app/src/main/java/com/example/gsyvideoplayer/session/WidgetActivity.kt) | Standard widget, fullscreen and restoration |
| [VerticalShortVideoComposeActivity](../app/src/main/java/com/example/gsyvideoplayer/compose/host/VerticalShortVideoComposeActivity.kt) | Four-engine feed and preload policy |
| [EffectsActivity](../app/src/main/java/com/example/gsyvideoplayer/session/effects/EffectsActivity.kt) | GL filters, comments, ads |
| [CastActivity](../app/src/main/java/com/example/gsyvideoplayer/session/cast/CastActivity.kt) | DLNA discovery, control and return |
| [MediaActivity](../app/src/main/java/com/example/gsyvideoplayer/session/media/MediaActivity.kt) | Source, cache, subtitles, tracks and decoder preference |
| [LibraryActivity](../app/src/main/java/com/example/gsyvideoplayer/session/library/LibraryActivity.kt) | Playlist, concurrent players, compact window, TV, foldable and web |

## Suggested checks

1. Start with local H.264, pause, seek and replay. Repeat with another engine.
2. Use the dual-track clip and local SRT or WebVTT subtitles. Confirm that the selected stream and displayed controls agree.
3. Try progressive MP4, HLS VOD, rolling live media and supported RTSP or RTMP inputs. Match the live option to the actual stream.
4. Swipe forward and immediately reverse, then background and restore. Record the content position at an ad break. Compare filters on the same paused frame.
5. Connect to a physical DLNA receiver and listen for overlapping audio after returning to the phone.

| View | Compose | Feed |
| --- | --- | --- |
| [![View playing a local video](../img/readme/v17-view.webp)](../img/readme/v17-view.webp) | [![Compose player](../img/readme/v17-compose.webp)](../img/readme/v17-compose.webp) | [![Vertical feed](../img/readme/v17-feed.webp)](../img/readme/v17-feed.webp) |

[Run device checks](DEVELOPMENT_EN.md) · [Offline data](CACHE_EN.md)
