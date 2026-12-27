# 管理器与会话所有权

[English](MANAGER_API_EN.md) · [项目首页](../README_CN.md) · [文档目录](GSYVIDEO_PLAYER_PROJECT_INFO.md)

## 先确认播放由谁创建

新页面直接创建 `PlaybackController`，或者由标准控件创建并通过 `getController()` 访问。一个会话对应一组队列、监听、输出和焦点策略。页面 A 退出时不能停止仍在工作的页面 B。

已有工程中，`GSYVideoManager.instance()` 是共享入口。`onPause()`、`onResume()` 和 `releaseAllVideos()` 的影响范围应按该入口绑定的对象来验证。不要将这些方法用作所有独立会话的广播。需要并行播放时，为每一路创建独立控制器，关闭时释放对应实例。

| 业务操作 | 直接控制会话 |
| --- | --- |
| 用户暂停、继续 | `session.pause()`、`session.play()` |
| 临时退到后台 | 让 `PlayerView` 或 `Player` 交还前台权 |
| 读取当前进度 | `session.getCurrentPosition()` |
| 改变当前媒体 | `session.setMediaItem(item)` |
| 结束整个会话 | `session.close()` |

迁移前覆盖同一进程里两个播放器的并行用例。让其中一路换源、退出全屏、释放，再确认另一路的进度和回调仍正常。

[会话与队列](USE.md) · [迁移](MIGRATION_17.md)
