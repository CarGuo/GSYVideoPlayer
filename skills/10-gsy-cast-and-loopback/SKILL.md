---
name: gsy-cast-and-loopback
description: 为 17 会话安装 CastRoute，核对现有 CastCapability 接口与模拟接收端测试。
when_to_use: 要发现电视、投送公开媒体、控制远端、停止回切，或验证设备失联与延迟回调。
inputs:
  - name: providers
    description: 一个或多个 CastProvider 实例（DLNA 默认由 jUPnP 提供）
    required: true
outputs:
  - 设备发现、传输状态、回切和脱离控制的实现与验收记录。
references:
  - file: gsyVideoPlayer-cast/src/main/java/com/shuyu/gsyvideoplayer/cast/dlna/JupnpDlnaProvider.java
  - file: gsyVideoPlayer-core/src/main/java/com/shuyu/gsyvideoplayer/cast/CastProvider.java
  - file: gsyVideoPlayer-cast/src/main/java/com/shuyu/gsyvideoplayer/cast/CastRoute.java
  - file: gsyVideoPlayer-java/src/main/java/com/shuyu/gsyvideoplayer/cast/CastCapability.java
  - file: gsyVideoPlayer-cast/src/test/java/com/shuyu/gsyvideoplayer/cast/CastRouteTest.java
  - file: gsyVideoPlayer-java/src/test/java/com/shuyu/gsyvideoplayer/cast/CastCapabilityContractTest.java
  - file: gsyVideoPlayer-core/src/main/java/com/shuyu/gsyvideoplayer/cast/CastSession.java
  - file: app/src/main/java/com/example/gsyvideoplayer/session/cast/CastActivity.kt
  - file: doc/CAST_TEST_PLAYBOOK.md
---

# DLNA 发现、投屏与接收端回切

## 会话接入

投屏模块 `gsyvideoplayer-cast` 最低 API 26。检查合并清单、运行时权限、同一局域网和组播条件。模块提供 [JupnpDlnaProvider](../../gsyVideoPlayer-cast/src/main/java/com/shuyu/gsyvideoplayer/cast/dlna/JupnpDlnaProvider.java)，其他协议需接入相应的 [CastProvider](../../gsyVideoPlayer-core/src/main/java/com/shuyu/gsyvideoplayer/cast/CastProvider.java)。

```java
PlaybackController session = new PlaybackController.Builder(context, factory)
    .withAudioFocus()
    .addExtension(CastRoute.extension(context, JupnpDlnaProvider::new))
    .build();
CastRoute route = session.capability(CastRoute.class);
```

给本地会话设置媒体后，通过 [CastRoute](../../gsyVideoPlayer-cast/src/main/java/com/shuyu/gsyvideoplayer/cast/CastRoute.java) 执行以下流程。

| 阶段 | 交互与检查 |
| --- | --- |
| 发现 | `addObserver` 订阅设备和传输状态。`discover()` 开始发现，离开选择列表后调用 `stopDiscovery()` |
| 选择 | 只使用当前设备列表里经用户确认的可信设备。`CastRoute.canShare(item)` 先过滤本地路径、离线请求、含用户信息或自定义头的请求 |
| 连接 | 确认完整 URL 可向接收端公开，包括查询参数。调用 `connect(device, title)`，核对本地已暂停且电视开始播放 |
| 控制 | 连接且媒体加载完成后调用 `play()`、`pause()`、`setVolume(fraction)`。仅在 `state().seekable` 为真时调用 `seekTo(positionMs)` |
| 回切 | `disconnect()` 请求远端停止。等停止确认，再按原选择、进度和用户意图恢复本地。远端自然播完不自动重播 |
| 失联 | 不能假定远端已停。重试停止或显式 `detach()` 脱离控制，保持本地暂停。退出时关闭观察订阅和持有的会话 |

## 旧入口和回环测试

- 既有项目可继续用 [CastCapability](../../gsyVideoPlayer-java/src/main/java/com/shuyu/gsyvideoplayer/cast/CastCapability.java) 注册和移除协议实现，按提供者管理发现与连接。避免多个 UI 同时对一台设备发送控制命令。
- 用 [CastRouteTest](../../gsyVideoPlayer-cast/src/test/java/com/shuyu/gsyvideoplayer/cast/CastRouteTest.java) 和 [CastCapabilityContractTest](../../gsyVideoPlayer-java/src/test/java/com/shuyu/gsyvideoplayer/cast/CastCapabilityContractTest.java) 的模拟实现检查连接失败、迟到回调、双重断开与换源。模拟接收端通过 [CastSession](../../gsyVideoPlayer-core/src/main/java/com/shuyu/gsyvideoplayer/cast/CastSession.java) 回报状态和位置，无需公开媒体或启动本地服务。
- 真实发现、网络播放和接收端兼容性仍需要电视验证。手机的 `localhost` 不能作为电视可访问地址。按 [CastActivity](../../app/src/main/java/com/example/gsyvideoplayer/session/cast/CastActivity.kt) 和 [投屏指南](../../doc/CAST_TEST_PLAYBOOK.md) 记录设备型号、连接、停止确认与回切结果。
