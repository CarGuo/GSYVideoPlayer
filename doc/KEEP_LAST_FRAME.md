# 切换前后的画面保留

[English](KEEP_LAST_FRAME_EN.md) · [文档目录](GSYVIDEO_PLAYER_PROJECT_INFO.md)

竖滑页面在新画面到达前需要占位。Demo 的 [ShortFeedPlayback](../app/src/main/java/com/example/gsyvideoplayer/compose/host/ShortFeedPlayback.kt) 维护当前选择和可见画面的序号。[FeedOutput](../app/src/main/java/com/example/gsyvideoplayer/compose/host/FeedOutput.kt) 管理页面提供的纹理目标。

1. 在解码或图片线程准备有权显示的封面。条目、账号或授权改变后不得沿用旧画面。
2. 页面停稳时更新选择和输出。将回调与当前条目、选择序号及目标核对。
3. 等待真正的纹理更新再撤掉占位。`ready` 和预加载命中都可能早于首帧。
4. 切到后台时解除输出，保留暂停意图。退出宿主时释放控制器、封面和订阅。

这个策略管理页面上显示的占位内容。播放器释放后，Surface 不承诺保留最后一帧。需要保存截图时单独检查输出类型、内容权限和保存结果。
