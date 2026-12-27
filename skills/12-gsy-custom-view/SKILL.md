---
name: gsy-custom-view
description: 用 PlayerView 覆盖层、标准控件子类或 Compose 控件插槽实现播放器 UI，确保全屏和复用后事件仍指向当前会话。
when_to_use: 需要定制播放按钮、控制栏、弹幕、清晰度入口、加载与错误页面。
inputs:
  - name: layout_id
    description: 自定义 XML 布局资源 id
    required: true
outputs:
  - 自定义控件、可选能力与行内和全屏的交互检查。
references:
  - file: gsyVideoPlayer-ui/src/main/java/com/shuyu/gsyvideoplayer/ui/PlayerView.java
  - file: gsyVideoPlayer-java/src/main/java/com/shuyu/gsyvideoplayer/builder/GSYVideoOptionBuilder.java
  - file: gsyVideoPlayer-java/src/main/java/com/shuyu/gsyvideoplayer/video/StandardGSYVideoPlayer.java
  - file: gsyVideoPlayer-java/src/main/java/com/shuyu/gsyvideoplayer/video/NormalGSYVideoPlayer.java
  - file: doc/COMPOSE_USE.md
  - file: gsyVideoPlayer-ui/src/main/java/com/shuyu/gsyvideoplayer/ui/DanmakuView.java
  - file: gsyVideoPlayer-java/src/main/res/layout/video_layout_standard.xml
  - file: gsyVideoPlayer-java/src/main/java/com/shuyu/gsyvideoplayer/video/GSYSampleADVideoPlayer.java
  - file: gsyVideoPlayer-java/src/main/java/com/shuyu/gsyvideoplayer/video/base/GSYVideoControlView.java
  - file: gsyVideoPlayer-java/src/test/java/com/shuyu/gsyvideoplayer/WidgetSessionTest.java
  - file: app/src/main/java/com/example/gsyvideoplayer/session/effects/EffectsActivity.kt
---

# 自定义播放控件和覆盖层

## 优先选择最小改动的入口

| 场景 | 入口 |
| --- | --- |
| 在画面上方显示评论、字幕 | [PlayerView](../../gsyVideoPlayer-ui/src/main/java/com/shuyu/gsyvideoplayer/ui/PlayerView.java) 的 `getOverlayContainer()` |
| 现有控制条换样式 | [GSYVideoOptionBuilder](../../gsyVideoPlayer-java/src/main/java/com/shuyu/gsyvideoplayer/builder/GSYVideoOptionBuilder.java) 的进度条、封面、锁屏和全屏选项 |
| 新设计独立控制栏 | `setUseController(false)`，再按会话状态绘制控件。自行提供加载和错误提示时用 `setShowStatus(false)` |
| 保留旧 XML、手势或自定义按钮 | 继承 [StandardGSYVideoPlayer](../../gsyVideoPlayer-java/src/main/java/com/shuyu/gsyvideoplayer/video/StandardGSYVideoPlayer.java) 或 [NormalGSYVideoPlayer](../../gsyVideoPlayer-java/src/main/java/com/shuyu/gsyvideoplayer/video/NormalGSYVideoPlayer.java) |
| Compose | [原生界面和全屏插槽](../../doc/COMPOSE_USE.md) |

## 用状态驱动控件

```java
PlaybackController.Subscription changes = session.addObserver(state -> {
    seek.setEnabled(state.can(PlaybackController.Command.SEEK));
    pause.setEnabled(state.can(PlaybackController.Command.PAUSE));
});
pause.setOnClickListener(v -> {
    if (!session.isReleased()) session.pause();
});
```

离开界面时调用 `changes.close()`，清理输入事件。若借用的控制器可能先关闭，通过 `session.onRelease(...)` 清理仍需显示的页面，关闭时不能再读 `state()`。弹幕用 [DanmakuView](../../gsyVideoPlayer-ui/src/main/java/com/shuyu/gsyvideoplayer/ui/DanmakuView.java) 的 `setController` 和 `setTimeline`，时间线在后台排序。选轨按钮先检查 `TrackSelection`。错误页要区分媒体错误与当前无法执行的操作。

## 保留标准控件

1. 重写 `getLayoutId()` 并参考 [标准布局](../../gsyVideoPlayer-java/src/main/res/layout/video_layout_standard.xml) 的资源 ID。保留 `surface_container`、`start`、`progress`、`fullscreen`、`back`、`layout_top` 和 `layout_bottom`。删除控件后，所有依赖它的重写点都要处理空值。
2. 保留应用实际使用的公开构造函数。经典全屏副本会查找 `(Context, Boolean)` 或 `(Context)`，XML 构造使用 `(Context, AttributeSet)`。自定义字段按需通过 `cloneParams` 转交并调用父类实现。
3. 独立会话的标准布局随窗口重新绑定。重写 `bindControlViews(View root)` 时使用当前 `root` 查找自定义按钮并调用父类实现。该方法可能在构造阶段执行，不要依赖稍后初始化的字段。参考 [GSYSampleADVideoPlayer](../../gsyVideoPlayer-java/src/main/java/com/shuyu/gsyvideoplayer/video/GSYSampleADVideoPlayer.java)。
4. `changeUiToPlayingShow`、`changeUiToPauseShow`、`changeUiToError` 等只更新显示。手势处理尊重锁屏、取消和可定位性。接口细节见 [GSYVideoControlView](../../gsyVideoPlayer-java/src/main/java/com/shuyu/gsyvideoplayer/video/base/GSYVideoControlView.java)。

核对行内和全屏按钮、拖动取消、关闭时回调清理、锁屏、错误重试和快速换源。使用 [WidgetSessionTest](../../gsyVideoPlayer-java/src/test/java/com/shuyu/gsyvideoplayer/WidgetSessionTest.java) 与 [EffectsActivity](../../app/src/main/java/com/example/gsyvideoplayer/session/effects/EffectsActivity.kt) 对照。
