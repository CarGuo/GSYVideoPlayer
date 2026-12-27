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

[从头管理会话](DEPENDENCIES.md) · [滤镜与广告](EFFECTS.md) · [窗口切换](WINDOWS.md)
