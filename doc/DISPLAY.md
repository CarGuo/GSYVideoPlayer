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

## 既有标准控件的比例与变换

[GSYVideoType](../gsyVideoPlayer-java/src/main/java/com/shuyu/gsyvideoplayer/utils/GSYVideoType.java) 的比例由 [MeasureHelper](../gsyVideoPlayer-java/src/main/java/com/shuyu/gsyvideoplayer/utils/MeasureHelper.java) 根据视频宽高、像素宽高比、旋转角度和容器约束计算。切换后对当前播放器调用 `changeTextureViewShowType()` 重新布局。

| 目标 | `setShowType` 参数 |
| --- | --- |
| 保留原比例，完整显示 | `SCREEN_TYPE_DEFAULT` |
| 指定比例 | `SCREEN_TYPE_16_9`、`SCREEN_TYPE_4_3`、`SCREEN_TYPE_18_9` |
| 保留比例并铺满，允许裁切 | `SCREEN_TYPE_FULL` |
| 直接匹配容器，可能拉伸 | `SCREEN_MATCH_FULL` |
| 业务比例 | 先调用 `setScreenScaleRatio(width / (float) height)`，宽高必须为正，再选 `SCREEN_TYPE_CUSTOM` |

标准控件使用内置渲染时由渲染目标计算比例。自定义 `PlayerView` 输出已实现自己的测量策略时，可调用 `setFitContent(false)` 让目标获得完整容器。恢复直接输出时用 `setFitContent(true)` 恢复默认适配。

### 镜像、旋转和模糊

以下 Java 示例用于标准控件的 GL 渲染。只传矩阵给当前画面，避免把文字和按钮一起镜像。需要旋转时按业务顺序叠加旋转矩阵，先核对片源中已有的旋转角度。

```java
float[] matrix = new float[16];
android.opengl.Matrix.setIdentityM(matrix, 0);
android.opengl.Matrix.scaleM(matrix, 0, -1f, 1f, 1f);
player.setMatrixGL(matrix);
```

[ToolkitEffects](../app/src/main/java/com/example/gsyvideoplayer/session/ToolkitEffects.kt) 演示单次着色和多次渲染。[GaussianBlurMultiPassEffect](../gsyVideoPlayer-java/src/main/java/com/shuyu/gsyvideoplayer/render/effect/GaussianBlurMultiPassEffect.java) 依次进行水平和垂直模糊。若仅需背景模糊，单独准备背景图层，让前景保持清晰。切换窗口后需重新创建当前 GL 上下文使用的纹理。

[自定义输出](EXTENSIONS.md) · [滤镜示例](EFFECTS.md)
