# 窗口、列表与多实例

[English](WINDOWS_EN.md) · [项目首页](../README_CN.md) · [文档目录](GSYVIDEO_PLAYER_PROJECT_INFO.md)

## 同一个视频换窗口

`PlayerView` 绑定的是调用方持有的会话。全屏、内嵌和小窗间移动时，把同一控制器交给目标控件，再解绑旧控件。只有最终持有者才关闭会话。

```java
fullscreenView.setController(session);
inlineView.setController(null);
// 回到内嵌窗口
inlineView.setController(session);
fullscreenView.setController(null);
```

手动提供画面时使用 `setSurface` 和 `detachSurface(previous)`。每个宿主用自己的对象调用 `setForeground(owner, visible)`。不要让旧窗口的销毁回调直接清空新窗口的画面。

## 多条视频并行

- 列表播放通常只需要一个前台会话。点击新条目时调用 `select`，条目回收时解绑自己的输出。
- 需要两个画面同时播放时创建两个控制器，分别绑定有效输出。先明确哪个会话可以发声，避免两边同时申请独占焦点。低端机上应处理第二路解码器不可用的情况。
- 在画中画、折叠屏或横竖屏切换时优先保留会话。若必须重建，恢复媒体、静音、位置和用户暂停意图。系统画中画能力和实际折痕布局需要在相应设备上检查。
- TV 示例使用方向键切换剧集、前进与后退，确认键控制播放。Web 示例将页面操作路由到宿主控制器。

## 列表复用与应用内小窗

[列表与详情](../app/src/main/java/com/example/gsyvideoplayer/session/ListDetailActivity.kt) 共用同一会话。重排后同时检查条目标识和位置，回收旧行时只解绑该行自己的画面。换到另一条视频时再发起新的选择。

- [ListVideoUtil](../gsyVideoPlayer-java/src/main/java/com/shuyu/gsyvideoplayer/utils/ListVideoUtil.java) 用 `setPlayPositionAndTag` 记录当前列表和位置，用 `addVideoPlayer` 放置控件或封面，调用 `startPlay(url)` 播放。
- `setMapHeadData(headers)` 只覆盖下一次请求。同源列表需要共用时显式设置 `setListHeadersForOrigin(url, headers)`，协议、主机和有效端口必须相同。切换账号后传入 `null` 头部清除配置。
- [GSYVideoHelper](../gsyVideoPlayer-java/src/main/java/com/shuyu/gsyvideoplayer/utils/GSYVideoHelper.java) 和 `ListVideoUtil` 用 `showSmallVideo(size, actionBar, statusBar)` 进入应用内小窗，`smallVideoToNormal()` 回到列表。退出页面时调用 `releaseVideoPlayer()`。
- 标准控件的 `showSmallVideo` 使用像素尺寸 `Point`，返回行内调用 `hideSmallVideo()`。应用内小窗与系统画中画分别验收，参见[窗口示例](../app/src/main/java/com/example/gsyvideoplayer/session/library/LibraryActivity.kt)。

[标准控件全屏](WIDGET.md) · [Demo 页面索引](DEMO_COVERAGE_17.md)
