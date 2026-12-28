# 观察状态与异常

[English](EVENTS_EN.md) · [项目首页](../README_CN.md) · [文档目录](GSYVIDEO_PLAYER_PROJECT_INFO.md)

## 区分意图、准备和出画

| 字段 | 怎么判断 |
| --- | --- |
| `requested` | 用户当前是否希望播放。焦点或窗口丢失时保留此选择 |
| `active` | 当前条件允许播放。要确认播放进度，继续核对内核时间和真实输出 |
| `ready` / `audioReady` | 准备状态和音频就绪。纯音频没有视频首帧 |
| `firstFrameMs` | 从选择到首帧事件的毫秒数，负值表示未收到事件 |
| `selection` / `sessionId` | 关联当前选择和播放会话，异步回调执行前再比对一次 |
| `buffering` / `seeking` | 当前是否缓冲或定位，不能把这段时间当作正常进度 |
| `error` / `preloadError` | 主播放与候选分别报告，下一条失败时不应打断当前内容 |
| `speedError` / `seekError` | 单个命令被拒绝时还原对应的 UI 状态 |

```java
PlaybackController.Subscription events = session.addObserver(state -> {
    seekBar.setEnabled(state.can(PlaybackController.Command.SEEK));
    pauseButton.setEnabled(state.can(PlaybackController.Command.PAUSE));
});
// 界面解绑时
events.close();
```

`addObserver` 立即发送当前状态，多个订阅可以共存。界面销毁后关闭订阅。持续显示进度时，仅在可见且播放中定期读取 `getCurrentPosition()`。诊断等待原因时，用 `getPlaybackSnapshot()` 查看阶段和累计等待时间。勿记录原始地址、请求头或厂商异常全文。

需要缓冲百分比、下载速度、像素宽高比或本地缓存命中时查询 `session.capability(PlaybackMetrics.class)`。该能力可能为空。缓冲比例 `-1` 表示未知，速度 `0` 表示近期没有有效采样。`isCacheFile()` 只表示已确认的本地命中。

`PlaybackController.State.speed` 表示请求倍速。IJK 的 `PlaybackMetrics.getAppliedPlaybackSpeed()` 返回解码线程最近采样的实际倍速。使用 SoundTouch 时，队列中的音频可能仍按原速播放。尚未取得有效采样、换片后等待新采样或内核未提供该指标时，返回 `Float.NaN`。

标准控件的 `setVideoAllCallBack`、`setGSYStateUiListener` 和 `setGSYVideoProgressListener` 对接同一会话。使用会话状态做首帧和准备超时统计。
