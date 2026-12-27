# 17 投屏的接入边界

[双语操作说明](CAST_TEST_PLAYBOOK.md) · [接收端要求](CAST_RECEIVER_DESIGN.md) · [播放架构](ARCHITECTURE.md)

投屏是一项会话扩展。`CastRoute` 将本地选择与接收端连接关联，`CastProvider` 负责发现和连接，`CastSession` 负责远端播放命令。DLNA 模块提供 jUPnP 的实现，应用可按接口替换协议提供者。

| 时刻 | 本地会话 | 接收端 |
| --- | --- | --- |
| 发现 | 保持当前播放 | 返回可用设备列表 |
| 用户选择 | 检查当前条目与可共享性 | 建立连接 |
| 就绪 | 保存进度和播放意图，暂停本地 | 加载获准共享的媒体 |
| 请求回切 | 等待远端确认停止 | 提交停止并报告结果 |
| 连接不确定 | 维持本地暂停，允许重试或手动断开 | 需要人工核对实际播放状态 |

[设备发现](../gsyVideoPlayer-cast/src/main/java/com/shuyu/gsyvideoplayer/cast/dlna/JupnpDlnaProvider.java) · [会话路由](../gsyVideoPlayer-cast/src/main/java/com/shuyu/gsyvideoplayer/cast/CastRoute.java)
