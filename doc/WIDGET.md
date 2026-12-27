# 标准控件与全屏

[English](WIDGET_EN.md) · [项目首页](../README_CN.md) · [文档目录](GSYVIDEO_PLAYER_PROJECT_INFO.md)

## 需要现成的播放控件时

`gsyVideoPlayer-java` 提供 `StandardGSYVideoPlayer` 和 `GSYVideoOptionBuilder`。控件内部创建 `PlaybackController`，播放器工厂按实例指定。以下示例还需要 `gsyVideoPlayer-system`。

```java
StandardGSYVideoPlayer player = new StandardGSYVideoPlayer(this);
player.setEngineFactory(SystemPlaybackEngine::new);
setContentView(player);
new GSYVideoOptionBuilder()
    .setUrl(url)
    .setStartAfterPrepared(true)
    .setSeekOnStart(0L)
    .build(player);
player.startPlayLogic();
```

先在 Activity 中放入 `player`，使用有效地址替换 `url`。通过 `getController()` 可以观察会话。已有会话时使用 `setController(session)` 接入，外部持有者负责最终关闭。配置工厂会释放已存在的播放器，因此应在开始播放前完成。

- 全屏按钮或 `startWindowFullscreen(activity, true, true)` 将当前会话移动到全屏控件。
- 返回时先调用 `backFromWindowFull()`，返回 `false` 再交给页面处理。
- 退出页面时调用 `release()`。需要跨重建恢复时先保存当前位置和用户是否暂停。
- 自定义输出用 `setVideoOutput`。添加弹幕和字幕时将覆盖层放入当前 `getPlayerView().getOverlayContainer()`。新窗口需要绑定自己的覆盖层。

## 三种调用方式

| 入口 | 谁管理播放 | 页面退出 |
| --- | --- | --- |
| 原来的 `setUp` 和 `startPlayLogic` | 共享管理器持有当前播放，行内和全屏可能分别使用不同的 View | 由当前页面释放自己的播放器。不要在其他行回收时全局停止 |
| `setEngineFactory(factory)` 后调用 `setUp` | 该控件独立创建会话，沿用原 XML、手势和控件状态 | `release()` 关闭控件持有的会话 |
| `setController(session)` | 外部业务层创建会话并设置媒体，控件绑定输出 | `setController(null)` 解绑，最终由外部所有者 `close()` |

`getPlayerView()` 适用于独立会话路径，经典共享入口可能返回 `null`。读取它不会切换播放器。先决定谁管理媒体，再设置工厂或传入控制器，以免无意间替换正在播放的请求。

### 保留手势、全屏和自定义布局

[标准控件示例](../app/src/main/java/com/example/gsyvideoplayer/session/WidgetActivity.kt)用 `setIsTouchWiget(true)` 和 `setIsTouchWigetFull(true)` 分别启用行内与全屏手势。拖动控制进度，竖向滑动按区域调整亮度和音量。`setNeedLockFull(true)` 开启锁屏按钮。保留蜂窝网络确认时，用户点开始或封面会先检查网络。程序主动调用 `startPlayLogic()` 前应自行完成播放决策。

- Activity 可用 `GSYVideoManager.isFullState(activity)` 检查全屏，在返回事件里先调用 `GSYVideoManager.backFromWindowFull(activity)`。该方法返回 `true` 时，保留当前页面。
- 独立会话的全屏窗口重新绑定控制视图。已有子类继续用 `changeUiToPlayingShow` 等钩子更新状态。额外按钮可参照 [GSYSampleADVideoPlayer](../gsyVideoPlayer-java/src/main/java/com/shuyu/gsyvideoplayer/video/GSYSampleADVideoPlayer.java) 覆盖 `bindControlViews(View root)`，先调用父类实现，再通过当前 `root` 获取按钮。
- [ListGSYVideoPlayer](../gsyVideoPlayer-java/src/main/java/com/shuyu/gsyvideoplayer/video/ListGSYVideoPlayer.java) 通过 `playNext()` 处理连播，广告列表可以在片头结束后自动进入正片。业务覆盖 `onAutoCompletion()` 时需要保留父类的换集逻辑。

[从头管理会话](DEPENDENCIES.md) · [滤镜与广告](EFFECTS.md) · [窗口切换](WINDOWS.md)
