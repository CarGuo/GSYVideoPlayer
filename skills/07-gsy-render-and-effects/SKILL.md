---
name: gsy-render-and-effects
description: 配置 17 输出、传统渲染载体和画面比例，验证 GL 重绘与窗口切换。
when_to_use: 需要画面填充、调整宽高比、滤镜、截图，或排查全屏切换后的黑屏问题。
inputs:
  - name: render_type
    description: TEXTURE / SURFACE / GLSURFACE
    required: true
  - name: show_type
    description: 显示比例枚举
    required: false
outputs:
  - 明确的渲染目标、尺寸策略和逐帧检查结果。
references:
  - file: gsyVideoPlayer-ui/src/main/java/com/shuyu/gsyvideoplayer/ui/PlayerView.java
  - file: gsyVideoPlayer-ui/src/main/java/com/shuyu/gsyvideoplayer/ui/VideoOutput.java
  - file: gsyVideoPlayer-ui/src/main/java/com/shuyu/gsyvideoplayer/ui/GlVideoOutput.java
  - file: app/src/main/java/com/example/gsyvideoplayer/session/effects/EffectsActivity.kt
  - file: gsyVideoPlayer-java/src/main/java/com/shuyu/gsyvideoplayer/utils/GSYVideoType.java
  - file: gsyVideoPlayer-java/src/main/java/com/shuyu/gsyvideoplayer/render/GSYRenderView.java
  - file: gsyVideoPlayer-java/src/main/java/com/shuyu/gsyvideoplayer/utils/GifCreateHelper.java
  - file: doc/KEEP_LAST_FRAME.md
  - file: doc/EFFECTS.md
---

# 视频输出、比例、滤镜与截图

## 会话输出

[PlayerView](../../gsyVideoPlayer-ui/src/main/java/com/shuyu/gsyvideoplayer/ui/PlayerView.java) 默认使用 [VideoOutput](../../gsyVideoPlayer-ui/src/main/java/com/shuyu/gsyvideoplayer/ui/VideoOutput.java) 的直接输出。使用 [GlVideoOutput](../../gsyVideoPlayer-ui/src/main/java/com/shuyu/gsyvideoplayer/ui/GlVideoOutput.java) 时把输出实例保存在当前页面，筛选错误后交给 UI。以下代码中的 `view` 是已绑定控制器的 `PlayerView`，`listener` 实现 `GlVideoOutput.ErrorListener`。

```java
GlVideoOutput output = new GlVideoOutput(listener);
view.setVideoOutput(output);
output.setFilter(GlVideoOutput.Filter.MONO);
```

可选 `ORIGINAL`、`MONO`、`WARM`、`NEGATIVE`、`PIXELATE` 和 `HIGH_CONTRAST`。用 `getRenderedFilter()` 和 `getRenderedFrames()` 核对实际绘制。暂停后连续换滤镜应更新同一画面，播放位置保持不变。参照 [EffectsActivity](../../app/src/main/java/com/example/gsyvideoplayer/session/effects/EffectsActivity.kt)。

## 标准控件

| 设置 | 处理方式 |
| --- | --- |
| `GSYVideoType.setRenderType` | `TEXTURE` 适合普通变换，`SURFACE` 使用独立表面，`GLSURFACE` 对接自定义着色器。创建目标前配置 |
| `GSYVideoType.setShowType` | `SCREEN_TYPE_DEFAULT`、`SCREEN_TYPE_16_9`、`SCREEN_TYPE_4_3`、`SCREEN_TYPE_18_9`、`SCREEN_TYPE_FULL` 或 `SCREEN_TYPE_CUSTOM` |
| 自定义比例 | 先用 `setScreenScaleRatio` 设置有效宽高比，再选自定义模式。对当前控件调用 `changeTextureViewShowType()` |
| 特效 | `setEffectFilter`、`setCustomGLRenderer`、`setMatrixGL` 作用于支持这些操作的目标。多步渲染检查上下文释放和重建 |
| 截图 | `taskShotPic` 取画面，`taskShotPicWithView` 包含可合成的界面。保存使用 `saveFrame` 或 `saveFrameWithView`，检查异步结果 |

[GSYVideoType](../../gsyVideoPlayer-java/src/main/java/com/shuyu/gsyvideoplayer/utils/GSYVideoType.java) 的静态配置跨实例共享。与 [GSYRenderView](../../gsyVideoPlayer-java/src/main/java/com/shuyu/gsyvideoplayer/render/GSYRenderView.java) 配合时不要在外层再次固定原片比例。媒体解码偏好由内核决定，GL 仅处理输出。

## 验收

用横屏、竖屏和带旋转元数据的样片切换比例，核对裁切和拉伸。切换窗口时先移交目标，禁止旧目标的销毁回调清掉新 Surface。截图、[GIF 导出](../../gsyVideoPlayer-java/src/main/java/com/shuyu/gsyvideoplayer/utils/GifCreateHelper.java) 都应限制分辨率与频率，受保护画面遵循内容权限。等待新首帧显示占位的策略见 [画面保留](../../doc/KEEP_LAST_FRAME.md) 和 [特效指南](../../doc/EFFECTS.md)。
