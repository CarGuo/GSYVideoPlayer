# 外挂字幕与播放时钟

[English](SUBTITLE_EN.md) · [场景索引](DEMO_COVERAGE_17.md)

在 Demo 打开字幕页。使用内置 SRT、WebVTT，或通过系统文件选择器打开 UTF-8 字幕。实现位于 [MediaActivity](../app/src/main/java/com/example/gsyvideoplayer/session/media/MediaActivity.kt) 和 [MediaSupport](../app/src/main/java/com/example/gsyvideoplayer/session/media/MediaSupport.kt)。

- 文件读取和解析放在后台，Demo 将输入限制为 2 MiB。字幕更新前核对加载代次，避免慢请求覆盖新选择。
- Demo 使用 Media3 的字幕解析工具和 `SubtitleView`，播放时间来自统一控制器。使用系统、IJK 或 Ali 内核时也能通过同一时钟选择字幕。
- 将字幕放入 `PlayerView.getOverlayContainer()`。验证暂停、定位、偏移调整、语言切换与界面重建。注意区分外挂文本和媒体中的内嵌轨道。

[轨道能力](ENGINES_17.md) · [设备测试](DEVELOPMENT.md)

## 标准控件的单字幕与多字幕

使用 `gsyVideoPlayer-java` 的 `StandardGSYVideoPlayer` 时，可直接传入 [GSYSubtitleSource](../gsyVideoPlayer-java/src/main/java/com/shuyu/gsyvideoplayer/subtitle/GSYSubtitleSource.java)。单条字幕用 `player.setSubtitleSource(zh)`。下例的 `zhUrl` 与 `enUrl` 分别指向 SRT 和 WebVTT。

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

未指定 MIME 时，`.vtt` 和 `.webvtt` 推断为 `text/vtt`，其余按 `application/x-subrip` 解析。无后缀的 WebVTT 要显式指定格式。默认选中首个标记为默认的字幕，否则选中第一条。`selectSubtitle` 也接受语言、标签或 URL，同语言多轨建议用稳定 ID。返回 `true` 代表找到了匹配项，加载和解析在之后完成。

## 样式和偏移

```java
player.setSubtitleStyle(new GSYSubtitleStyle.Builder()
    .setTextColor(android.graphics.Color.WHITE).setTextSizeSp(16)
    .setShadow(android.graphics.Color.BLACK, 3, 1, 1)
    .setPosition(android.view.Gravity.BOTTOM | android.view.Gravity.CENTER_HORIZONTAL, 16, 56)
    .build());
player.setSubtitleOffsetMs(-500);
```

[位置参数](../gsyVideoPlayer-java/src/main/java/com/shuyu/gsyvideoplayer/subtitle/GSYSubtitleStyle.java)依次是对齐方式、水平和垂直边距，单位为 dp。[标准控件](../gsyVideoPlayer-java/src/main/java/com/shuyu/gsyvideoplayer/subtitle/GSYSubtitleController.java)按「播放位置 + 全局偏移 + 字幕源偏移」查找文本。字幕源偏移为 0 时，`-500` 让字幕晚出现 500 毫秒。Demo 的「延后 500 毫秒」用播放位置减去延迟，移植时注意正负号。

## 内嵌字幕与异常处理

标准控件可用 `setSubtitleTextFromPlayer(text)` 接收宿主转换的内嵌字幕。外挂字幕加载中或有效时优先显示外挂内容。加载失败或没有有效字幕时，可重新显示已提供的内嵌文本。业务需要自行接入内核的字幕事件，不能仅凭一个 MKV 文件名判断内嵌轨道可用。

在「SRT 与 WebVTT 字幕」中切换 [SRT](../app/src/main/res/raw/demo_subtitle.srt) 与 [WebVTT](../app/src/main/res/raw/demo_subtitle_vtt.vtt)，暂停、定位、调整偏移，确认文本和时间一致。标准控件还要验证全屏往返、字幕请求失败、快速换源时没有旧文本残留。拖动时显示缩略图请看[进度预览](RECENT_FEATURES.md)。
