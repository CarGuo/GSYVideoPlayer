# 切换前后的画面保留

[English](KEEP_LAST_FRAME_EN.md) · [文档目录](GSYVIDEO_PLAYER_PROJECT_INFO.md)

竖滑页面在新画面到达前需要占位。Demo 的 [ShortFeedPlayback](../app/src/main/java/com/example/gsyvideoplayer/compose/host/ShortFeedPlayback.kt) 维护当前选择和可见画面的序号。[FeedOutput](../app/src/main/java/com/example/gsyvideoplayer/compose/host/FeedOutput.kt) 管理页面提供的纹理目标。

1. 在解码或图片线程准备有权显示的封面。条目、账号或授权改变后不得沿用旧画面。
2. 页面停稳时更新选择和输出。将回调与当前条目、选择序号及目标核对。
3. 等待真正的纹理更新再撤掉占位。`ready` 和预加载命中都可能早于首帧。
4. 切到后台时解除输出，保留暂停意图。退出宿主时释放控制器、封面和订阅。

这个策略管理页面上显示的占位内容。播放器释放后，Surface 不承诺保留最后一帧。需要保存截图时单独检查输出类型、内容权限和保存结果。

## 自然播完和临时暂停

16 的 `KeepLastFrameVideo` 属于当时的 [Demo 示例](https://github.com/CarGuo/GSYVideoPlayer/blob/v16.0.0/doc/KEEP_LAST_FRAME.md)。17 里可以在页面层决定结束画面。

| 情况 | 页面处理 |
| --- | --- |
| 点播自然结束 | 观察当前选择的 `state.ended`。需要定格时保留当前输出，或提前准备有权使用的最后画面并显示在覆盖层 |
| 暂停 | 保持会话与输出。标准控件的 `setShowPauseCover` 用于暂停画面，不能替代完成态处理 |
| 错误、主动停止、换源或释放 | 清理本条占位图和旧回调，按对应状态显示重试、封面或空布局 |
| 全屏与行内切换 | 保留展示策略，重新绑定当前窗口的覆盖层。若自然结束后已经进入下一条，不能再显示上一条尾帧 |

需要静态图片时，参考 [截图示例](../app/src/main/java/com/example/gsyvideoplayer/session/ToolkitActivity.kt)。截图应在目标仍有有效画面时发起，回调时再次确认媒体和窗口。
