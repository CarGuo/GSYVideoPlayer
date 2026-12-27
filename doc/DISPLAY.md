# 显示、输出与解码配置

[English](DISPLAY_EN.md) · [项目首页](../README_CN.md) · [文档目录](GSYVIDEO_PLAYER_PROJECT_INFO.md)

## 把选择放在正确的位置

| 目标 | 17 的会话或 UI 入口 |
| --- | --- |
| 保持画面比例 | 外层容器负责布局，播放器根据视频宽高适配 |
| 使用直接输出 | `player.setVideoOutput(VideoOutput.DIRECT)` |
| 切换滤镜 | 设置同一 `GlVideoOutput` 的 `filter`，避免重开视频 |
| 改变解码偏好 | 按 [内核能力](ENGINES_17.md) 创建带偏好的引擎工厂 |
| 控制缓存和直播 | 在 `PlaybackItem.Builder` 上按请求设置 |

使用 `GSYVideoType` 的项目应先记录 `getShowType()`、`getRenderType()` 和 `isMediaCodec()` 的调用位置。它们是静态设置，无法表达同一进程中两个会话的不同意图。新接入的页面分别配置自己的控件和工厂。不要从静态标志推断当前实际使用的解码器。

验收时将两个窗口同时打开，分别设置直接输出和滤镜，确认一方切换效果没有重置另一方的进度。

[自定义输出](EXTENSIONS.md) · [滤镜示例](EFFECTS.md)
