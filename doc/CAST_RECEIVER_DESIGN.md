# DLNA 接收端验收

[连接与回切](CAST_TEST_PLAYBOOK.md) · [路由边界](CAST_FEATURE_PLAN.md)

本机 Demo 是控制端。真实接收端需要能独立访问获准共享的 HTTP(S) 地址。主机回环、应用资源、手机文件和专用鉴权头不能直接作为远端媒体来源。确认完整 URL 可安全共享后再连接。

| 用例 | 观察结果 |
| --- | --- |
| 发现与刷新 | 设备增删后列表正确，离开页面后停止发现 |
| 正片接管 | 手机暂停，接收端在对应点播位置开始，只有一路发声 |
| 播放、暂停、音量和定位 | 对照真实屏幕与声音。对不可定位的节目禁用进度拖动 |
| 回到手机 | 远端停止后按同一选择恢复，手动暂停的节目保持暂停 |
| 网络中断或拒绝命令 | 本机显示错误，不会因为超时自动抢播 |
| 远端自然结束 | 手机不擅自重播 |

[CastRouteTest](../gsyVideoPlayer-cast/src/test/java/com/shuyu/gsyvideoplayer/cast/CastRouteTest.java) 验证路由状态。`tests/verify-library.py --mode cast` 只检查发现和本地界面，不能代替上表中的真实投屏验收。
