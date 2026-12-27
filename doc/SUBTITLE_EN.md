# External subtitles and media time

[中文](SUBTITLE_CN.md) · [Demo index](DEMO_COVERAGE_17_EN.md)

Open the subtitle example and use bundled SRT or WebVTT, or select a UTF-8 file from the system picker. See [MediaActivity](../app/src/main/java/com/example/gsyvideoplayer/session/media/MediaActivity.kt) and [MediaSupport](../app/src/main/java/com/example/gsyvideoplayer/session/media/MediaSupport.kt).

- Read and parse off main. The Demo limits input to 2 MiB and checks the current load generation before displaying a result.
- The Demo uses Media3 subtitle parsing and `SubtitleView` with the controller's clock. The same timing works across System, IJK and Ali.
- Attach the subtitle view to `PlayerView.getOverlayContainer()`. Verify pause, seek, offset, language changes and recreation. Test embedded media tracks separately.

[Track capability](ENGINES_17_EN.md) · [Device tests](DEVELOPMENT_EN.md)

## Single and multiple tracks on the standard widget

With `StandardGSYVideoPlayer` from `gsyVideoPlayer-java`, pass a [GSYSubtitleSource](../gsyVideoPlayer-java/src/main/java/com/shuyu/gsyvideoplayer/subtitle/GSYSubtitleSource.java) to `player.setSubtitleSource(zh)` for one track. In the example below, `zhUrl` points to SRT and `enUrl` to WebVTT.

```java
GSYSubtitleSource zh = new GSYSubtitleSource.Builder(zhUrl)
    .setId("zh-main").setLanguage("zh").setDefault(true)
    .setMimeType(GSYSubtitleMime.APPLICATION_SUBRIP).setCharsetName("UTF-8").build();
GSYSubtitleSource en = new GSYSubtitleSource.Builder(enUrl)
    .setId("en-main").setLanguage("en").setMimeType(GSYSubtitleMime.TEXT_VTT).build();
player.setSubtitleSources(java.util.Arrays.asList(zh, en));
player.setSubtitleEnabled(true);
player.selectSubtitle("en-main");
```

The widget infers `text/vtt` for `.vtt` and `.webvtt` and otherwise defaults to `application/x-subrip`. Specify the MIME type for extensionless WebVTT. It picks the first default track or the first track if none is marked. `selectSubtitle` also accepts language, label or URL. Prefer stable IDs for multiple tracks in one language. A `true` return value indicates a match. Loading and parsing follow asynchronously.

## Style and timing

```java
player.setSubtitleStyle(new GSYSubtitleStyle.Builder()
    .setTextColor(android.graphics.Color.WHITE).setTextSizeSp(16)
    .setShadow(android.graphics.Color.BLACK, 3, 1, 1)
    .setPosition(android.view.Gravity.BOTTOM | android.view.Gravity.CENTER_HORIZONTAL, 16, 56)
    .build());
player.setSubtitleOffsetMs(-500);
```

[Position arguments](../gsyVideoPlayer-java/src/main/java/com/shuyu/gsyvideoplayer/subtitle/GSYSubtitleStyle.java) specify gravity and horizontal and vertical margins in dp. The [standard widget](../gsyVideoPlayer-java/src/main/java/com/shuyu/gsyvideoplayer/subtitle/GSYSubtitleController.java) looks up the cue at playback time plus the global and source offsets. With a zero source offset, `-500` delays captions by 500 ms. The Demo's **500 ms later** button subtracts a positive delay from playback time. Account for the different sign when porting a timing control.

## Embedded captions and failures

Forward embedded text from your engine to the widget using `setSubtitleTextFromPlayer(text)`. External captions take precedence while loading and while valid. If loading fails or yields no cues, the widget can display supplied embedded text again. Connect engine cue events explicitly and check the actual embedded codec, even for MKV.

In **SRT and WebVTT captions**, switch between [SRT](../app/src/main/res/raw/demo_subtitle.srt) and [WebVTT](../app/src/main/res/raw/demo_subtitle_vtt.vtt), pause, seek and adjust the offset. With standard widgets, also verify fullscreen transitions, failed requests and rapid source changes for stale text. For thumbnails while scrubbing, see [seek previews](RECENT_FEATURES_EN.md).
