---
name: gsy-subtitle-and-preview
description: 按播放时钟同步 SRT 和 WebVTT，解析缩略图轨并处理精灵图裁切。
when_to_use: 字幕语言切换、时间偏移、拖动预览错误，或把原 Java 字幕功能迁到会话 UI。
inputs:
  - name: subtitle_source
    description: 字幕文件路径或 URL、MIME
    required: false
  - name: preview_source
    description: VTT 预览描述文件
    required: false
outputs:
  - 有来源和时钟检查的字幕显示与预览实现。
references:
  - file: app/src/main/java/com/example/gsyvideoplayer/session/media/MediaActivity.kt
  - file: app/src/main/java/com/example/gsyvideoplayer/session/media/MediaSupport.kt
  - file: gsyVideoPlayer-java/src/main/java/com/shuyu/gsyvideoplayer/subtitle/GSYSubtitleSource.java
  - file: gsyVideoPlayer-java/src/main/java/com/shuyu/gsyvideoplayer/video/base/GSYVideoControlView.java
  - file: doc/SUBTITLE_CN.md
  - file: gsyVideoPlayer-java/src/main/java/com/shuyu/gsyvideoplayer/preview/GSYVideoPreviewVttParser.java
  - file: gsyVideoPlayer-java/src/main/java/com/shuyu/gsyvideoplayer/preview/GSYVideoPreviewProvider.java
  - file: gsyVideoPlayer-java/src/main/java/com/shuyu/gsyvideoplayer/preview/GSYVideoPreviewFrame.java
---

# 外挂字幕、内嵌轨道与拖动预览

## 字幕使用哪条时钟

[MediaActivity](../../app/src/main/java/com/example/gsyvideoplayer/session/media/MediaActivity.kt) 和 [MediaSupport](../../app/src/main/java/com/example/gsyvideoplayer/session/media/MediaSupport.kt) 演示在后台读取字幕，在播放时钟上查询当前文本并显示到覆盖层。内置样例为 SRT 和 WebVTT。示例读取外部 UTF-8 字幕时限制文件大小为 2 MiB。长文件、网络和解码工作放在后台，异步返回时核对媒体标识与选择序号。

已有控件可直接使用 [GSYSubtitleSource](../../gsyVideoPlayer-java/src/main/java/com/shuyu/gsyvideoplayer/subtitle/GSYSubtitleSource.java) 和 [GSYVideoControlView](../../gsyVideoPlayer-java/src/main/java/com/shuyu/gsyvideoplayer/video/base/GSYVideoControlView.java)。

```java
GSYSubtitleSource zh = new GSYSubtitleSource.Builder(zhUrl)
    .setId("zh").setLanguage("zh").setDefault(true)
    .setMimeType(GSYSubtitleMime.APPLICATION_SUBRIP)
    .setCharsetName("UTF-8").build();
player.setSubtitleSource(zh);
player.setSubtitleEnabled(true);
player.setSubtitleOffsetMs(500L);
```

- 多条字幕调用 `setSubtitleSources`，给每条语言或版本分配独立 ID。用 `selectSubtitle(id)` 切换，检查返回值。样式用 `setSubtitleStyle`。
- 内嵌字幕先检查所用内核的轨道能力。有内嵌文本回调时通过 `setSubtitleTextFromPlayer` 更新控件，切源或关闭时清理。外挂文本和内嵌轨道分开验证。
- 暂停、拖动、偏移调整、全屏和换源时核对当前字幕，避免继续使用上一条视频的结果。详见 [字幕接入](../../doc/SUBTITLE_CN.md)。

## WebVTT 缩略图轨

预览轨中的文本指向图片。下一行示例表示从精灵图左上角裁取 284 × 160 像素。

```text
WEBVTT

00:00:00.000 --> 00:00:01.000
thumbs.jpg#xywh=0,0,284,160
```

```java
GSYVideoPreviewProvider provider = GSYVideoPreviewVttParser.parse(vttText, baseUrl);
GSYVideoPreviewFrame frame = provider.getPreviewFrame(positionMs);
```

[GSYVideoPreviewVttParser](../../gsyVideoPlayer-java/src/main/java/com/shuyu/gsyvideoplayer/preview/GSYVideoPreviewVttParser.java) 和 [GSYVideoPreviewProvider](../../gsyVideoPlayer-java/src/main/java/com/shuyu/gsyvideoplayer/preview/GSYVideoPreviewProvider.java) 只提供时间与图片元数据。有效帧用 `getImageUrl()` 取图。[GSYVideoPreviewFrame](../../gsyVideoPlayer-java/src/main/java/com/shuyu/gsyvideoplayer/preview/GSYVideoPreviewFrame.java) 的 `hasCrop()` 为真时按 `getCropX()`、`getCropY()`、`getCropWidth()`、`getCropHeight()` 裁切，检查坐标边界。无帧就隐藏。不要每次拖动都解码整段原视频。

取消旧图片请求，离开时调用 `provider.release()`。拖动仅预览，松手后按 `Command.SEEK` 能力提交一次定位。检查跨秒边界、无帧区间、快速反向拖动和取消。
