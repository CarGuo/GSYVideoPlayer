---
name: gsy-cast-and-loopback
description: 使用内核层投屏 SPI（CastCapability + CastProvider）接入 DLNA，或做本地 loopback 回环模拟被投屏端。
when_to_use: 需要接入 DLNA/AirPlay/Chromecast 到已有播放页；做投屏发起端 UI；做集成测试的本地 loopback 接收端；或做多协议聚合发现。
inputs:
  - name: providers
    description: 一个或多个 CastProvider 实例（DLNA 默认由 jUPnP 提供）
    required: true
outputs:
  - CastCapability 单例已注册 provider，可发现设备、连接、控制播放/停止。
references:
  - file: gsyVideoPlayer-java/src/main/java/com/shuyu/gsyvideoplayer/cast/CastCapability.java
  - file: gsyVideoPlayer-java/src/main/java/com/shuyu/gsyvideoplayer/cast/CastProvider.java
  - file: gsyVideoPlayer-java/src/main/java/com/shuyu/gsyvideoplayer/cast/CastSession.java
  - file: gsyVideoPlayer-java/src/main/java/com/shuyu/gsyvideoplayer/cast/CastListener.java
  - file: gsyVideoPlayer-java/src/main/java/com/shuyu/gsyvideoplayer/cast/CastMediaInfo.java
  - file: gsyVideoPlayer-java/src/main/java/com/shuyu/gsyvideoplayer/cast/CastState.java
  - file: gsyVideoPlayer-cast/src/main/java/com/shuyu/gsyvideoplayer/cast/dlna
  - file: app/src/main/java/com/example/gsyvideoplayer/CastDemoActivity.java
  - file: app/src/main/java/com/example/gsyvideoplayer/cast
  - file: doc/CAST_FEATURE_PLAN.md
---

# gsy-cast-and-loopback

## 顶层架构

```text
CastCapability（单例，主线程调用）
  ├─ registerProvider(CastProvider)
  ├─ startDiscovery(Context) / stopDiscovery()
  ├─ getAvailableDevices(): List<CastDevice>
  ├─ connect(CastDevice, CastProvider.ConnectCallback): void
  │   ├─ onConnected(CastSession)
  │   └─ onError(Throwable)
  ├─ getActiveSession(): CastSession（可为 null）
  ├─ addListener(CastListener) / removeListener(CastListener)
  └─ disconnectIfActive(CastSession) / disconnect()
```

对齐 Media3 `Player` 语义：`CastCapability ≈ Player 池`、`activeSession ≈ 当前 Player`、`CastProvider ≈ 渲染后端`、`CastListener/SessionListener ≈ Player.Listener`。见 [CastCapability](../../gsyVideoPlayer-java/src/main/java/com/shuyu/gsyvideoplayer/cast/CastCapability.java) 与 [CastProvider](../../gsyVideoPlayer-java/src/main/java/com/shuyu/gsyvideoplayer/cast/CastProvider.java) 的头 JavaDoc。

## 核心 API

### CastCapability

| 方法 | 位置 | 说明 |
|---|---|---|
| `getInstance()` | [#L38-L47](../../gsyVideoPlayer-java/src/main/java/com/shuyu/gsyvideoplayer/cast/CastCapability.java#L38-L47) | DCL 单例 |
| `registerProvider(CastProvider)` | [#L88-L96](../../gsyVideoPlayer-java/src/main/java/com/shuyu/gsyvideoplayer/cast/CastCapability.java#L88-L96) | 注册；`protocol` 相同则先注销旧值再覆盖 |
| `unregisterProviderIfCurrent(CastProvider)` | [#L99-L103](../../gsyVideoPlayer-java/src/main/java/com/shuyu/gsyvideoplayer/cast/CastCapability.java#L99-L103) | 仅当当前注册的 provider 匹配时注销，避免旧页面误卸新实例 |
| `unregisterProvider(String)` | [#L106-L117](../../gsyVideoPlayer-java/src/main/java/com/shuyu/gsyvideoplayer/cast/CastCapability.java#L106-L117) | 反注册并停止其发现 |
| `startDiscovery(Context)` | [#L120-L149](../../gsyVideoPlayer-java/src/main/java/com/shuyu/gsyvideoplayer/cast/CastCapability.java#L120-L149) | 所有已注册 provider 同时开始发现 |
| `stopDiscovery()` | [#L152-L162](../../gsyVideoPlayer-java/src/main/java/com/shuyu/gsyvideoplayer/cast/CastCapability.java#L152-L162) | 全部停止 |
| `getAvailableDevices()` | [#L165-L173](../../gsyVideoPlayer-java/src/main/java/com/shuyu/gsyvideoplayer/cast/CastCapability.java#L165-L173) | 快照，跨 provider 聚合 |
| `connect(CastDevice, ConnectCallback)` | [#L181-L244](../../gsyVideoPlayer-java/src/main/java/com/shuyu/gsyvideoplayer/cast/CastCapability.java#L181-L244) | 找到对应 Provider 后断开旧会话，通过 `onConnected` 获取新会话 |
| `disconnectIfActive(CastSession)` | [#L247-L251](../../gsyVideoPlayer-java/src/main/java/com/shuyu/gsyvideoplayer/cast/CastCapability.java#L247-L251) | 仅当指定 session 为当前活跃会话时断开 |
| `disconnect()` | [#L253-L268](../../gsyVideoPlayer-java/src/main/java/com/shuyu/gsyvideoplayer/cast/CastCapability.java#L253-L268) | release 当前 session |
| `getActiveSession()` | [#L270-L272](../../gsyVideoPlayer-java/src/main/java/com/shuyu/gsyvideoplayer/cast/CastCapability.java#L270-L272) | 拿当前会话（可能 null） |
| `addListener / removeListener` | [#L274-L280](../../gsyVideoPlayer-java/src/main/java/com/shuyu/gsyvideoplayer/cast/CastCapability.java#L274-L280) | 主线程 listener |

### CastProvider（SPI 契约）

| 方法 | 说明 |
|---|---|
| `getProtocol(): String` | 全小写协议 id（`dlna` / `chromecast` / `airplay`） |
| `startDiscovery(Context, DiscoveryListener)` | 后台线程订阅，回调 postMain |
| `stopDiscovery()` | 释放订阅、解绑 Service |
| `connect(CastDevice, ConnectCallback): CastSession` | Provider 层返回会话，DLNA 建连失败时可返回 `null`。连接结果以回调为准 |

线程约定：所有 network IO 由 provider 自己后台跑，回调都 postMain。

### CastSession（媒体控制）

见 [CastSession](../../gsyVideoPlayer-java/src/main/java/com/shuyu/gsyvideoplayer/cast/CastSession.java)：

| 方法 | 说明 |
|---|---|
| `setMediaItem(CastMediaInfo)` | 推送要投的 URL |
| `play() / pause() / stop()` | 播控 |
| `seekTo(long ms)` | 定位 |
| `setVolume(float volume)` | 音量（`0f..1f`） |
| `getState(): CastState` | IDLE / CONNECTING / LOADING / PLAYING / PAUSED / BUFFERING / STOPPED / ERROR，见 [CastState](../../gsyVideoPlayer-java/src/main/java/com/shuyu/gsyvideoplayer/cast/CastState.java) |
| `addListener(SessionListener)` | 位置/状态回调 |
| `release()` | 归还 |

### CastMediaInfo（要投的媒体）

见 [CastMediaInfo](../../gsyVideoPlayer-java/src/main/java/com/shuyu/gsyvideoplayer/cast/CastMediaInfo.java)。字段：`url`、`title`、`mimeType`、`durationMs`、`startPositionMs`。

## DLNA 参考实现

模块 `gsyvideoplayer-cast` 提供 [JupnpDlnaProvider](../../gsyVideoPlayer-cast/src/main/java/com/shuyu/gsyvideoplayer/cast/dlna/JupnpDlnaProvider.java) 与 [JupnpDlnaSession](../../gsyVideoPlayer-cast/src/main/java/com/shuyu/gsyvideoplayer/cast/dlna/JupnpDlnaSession.java)。业务代码调用：

```java
CastCapability cap = CastCapability.getInstance();
cap.registerProvider(new JupnpDlnaProvider());
cap.addListener(myListener);
cap.startDiscovery(context);
```

发现事件：`CastListener#onDeviceListChanged(List<CastDevice>)`；连接：`cap.connect(devices.get(0), connectCallback)`。

## 本地 Loopback（Demo 测试用）

app 模块下的 [cast/](../../app/src/main/java/com/example/gsyvideoplayer/cast) 提供**可发现的接收端**，方便在同一台设备上完成集成测试：

- [DevReceiverService](../../app/src/main/java/com/example/gsyvideoplayer/cast/DevReceiverService.java) —— foreground service，通过 jUPnP 注册"回环设备"。
- [LoopbackDeviceFactory](../../app/src/main/java/com/example/gsyvideoplayer/cast/LoopbackDeviceFactory.java) —— 构造 UPnP MediaRenderer。
- [LoopbackAvTransportService](../../app/src/main/java/com/example/gsyvideoplayer/cast/LoopbackAvTransportService.java) / [LoopbackRenderingControlService](../../app/src/main/java/com/example/gsyvideoplayer/cast/LoopbackRenderingControlService.java) —— AVTransport / RenderingControl 实现。
- [CastReceiverFloatingWindow](../../app/src/main/java/com/example/gsyvideoplayer/cast/CastReceiverFloatingWindow.java) + [CastReceiverPlayer](../../app/src/main/java/com/example/gsyvideoplayer/video/CastReceiverPlayer.java) —— 可视化播放。

## Demo 对照

- 一体化：[CastDemoActivity](../../app/src/main/java/com/example/gsyvideoplayer/CastDemoActivity.java)
- Cast 相关控制页：[SampleCastControlVideo](../../app/src/main/java/com/example/gsyvideoplayer/video/SampleCastControlVideo.java)
- 设计与测试：[doc/CAST_FEATURE_PLAN.md](../../doc/CAST_FEATURE_PLAN.md)、[doc/CAST_RECEIVER_DESIGN.md](../../doc/CAST_RECEIVER_DESIGN.md)、[doc/CAST_TEST_PLAYBOOK.md](../../doc/CAST_TEST_PLAYBOOK.md)

## 常见坑

- 不同 provider 上报的 `CastDevice` 需要用 `getProtocol()` 分组；未注册的协议会通过 `onError` 报告 `IllegalStateException`。
- Provider 在后台执行网络 IO。`CastCapability` 将 Provider 的连接结果转到主线程，参数或协议错误可能在调用时直接回调。
- Wi-Fi 多播锁没拿 → DLNA 发现不到设备：Provider 需要 `WifiManager.MulticastLock`。
- Loopback 与真实设备同网段时会同时被发现，Demo 里有过滤示例。


## 16.0.0 投屏契约说明

- `CastMediaInfo` 字段为 `url`、`title`、`mimeType`、`durationMs`、`startPositionMs`。
- 发现回调只属于当前一轮。普通控制拒绝和位置查询失败不会自动切回本地。示例恢复本地播放需确认远端已停止且页面在前台。手动 IP 只匹配已发现的唯一设备。
