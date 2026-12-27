# External subtitles and media time

[中文](SUBTITLE_CN.md) · [Demo index](DEMO_COVERAGE_17_EN.md)

Open the subtitle example and use bundled SRT or WebVTT, or select a UTF-8 file from the system picker. See [MediaActivity](../app/src/main/java/com/example/gsyvideoplayer/session/media/MediaActivity.kt) and [MediaSupport](../app/src/main/java/com/example/gsyvideoplayer/session/media/MediaSupport.kt).

- Read and parse off main. The Demo limits input to 2 MiB and checks the current load generation before displaying a result.
- The Demo uses Media3 subtitle parsing and `SubtitleView` with the controller's clock. The same timing works across System, IJK and Ali.
- Attach the subtitle view to `PlayerView.getOverlayContainer()`. Verify pause, seek, offset, language changes and recreation. Test embedded media tracks separately.

[Track capability](ENGINES_17_EN.md) · [Device tests](DEVELOPMENT_EN.md)
