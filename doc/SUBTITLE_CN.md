# 外挂字幕与播放时钟

[English](SUBTITLE_EN.md) · [场景索引](DEMO_COVERAGE_17.md)

在 Demo 打开字幕页。使用内置 SRT、WebVTT，或通过系统文件选择器打开 UTF-8 字幕。实现位于 [MediaActivity](../app/src/main/java/com/example/gsyvideoplayer/session/media/MediaActivity.kt) 和 [MediaSupport](../app/src/main/java/com/example/gsyvideoplayer/session/media/MediaSupport.kt)。

- 文件读取和解析放在后台，Demo 将输入限制为 2 MiB。字幕更新前核对加载代次，避免慢请求覆盖新选择。
- Demo 使用 Media3 的字幕解析工具和 `SubtitleView`，播放时间来自统一控制器。使用系统、IJK 或 Ali 内核时也能通过同一时钟选择字幕。
- 将字幕放入 `PlayerView.getOverlayContainer()`。验证暂停、定位、偏移调整、语言切换与界面重建。注意区分外挂文本和媒体中的内嵌轨道。

[轨道能力](ENGINES_17.md) · [设备测试](DEVELOPMENT.md)
