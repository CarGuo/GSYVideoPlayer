# DLNA 投屏与回切

[English](CAST_TEST_PLAYBOOK_EN.md) · [项目首页](../README_CN.md) · [文档目录](GSYVIDEO_PLAYER_PROJECT_INFO.md)

## 接入会话

`gsyVideoPlayer-cast` 以 `PlaybackController.Extension` 接入，最低 API 26，包含 jUPnP 发现和控制所需的依赖。宿主应核对合并后的清单、系统版本要求的运行时权限，以及当前局域网是否允许设备间通信和组播。

```java
PlaybackController session = new PlaybackController.Builder(context, factory)
    .withAudioFocus()
    .addExtension(CastRoute.extension(context, JupnpDlnaProvider::new))
    .build();
CastRoute route = session.capability(CastRoute.class);
```

1. 给控制器设置接收端能访问的 HTTP(S) 媒体。调用 `route.addObserver` 订阅设备列表和传输状态，随后调用 `route.discover()`。
2. 用户选择当前设备列表中的接收端后，调用 `route.connect(device, title)`。只允许共享经过批准的地址。`CastRoute.canShare(item)` 会拒绝本地路径、离线请求、用户信息和自定义请求头。调用者仍需检查 URL 查询参数中的隐私数据。
3. 用 `play`、`pause`、`setVolume` 控制远端。只有 `route.state().seekable` 为真才可定位。关闭发现时调用 `stopDiscovery()`。

```mermaid
sequenceDiagram
    participant P as 手机
    participant R as CastRoute
    participant T as 接收端
    P->>R: connect
    R->>T: connect
    T-->>R: onConnected
    R->>P: pause
    R->>T: setMediaItem
    T-->>R: onPositionChanged
    P->>R: disconnect
    R->>T: stop
    T-->>R: STOPPED
    R->>P: 恢复进度和播放意图
```

## 回到手机

`disconnect()` 请求接收端停止。收到停止确认后，只有仍持有同一次选择的本地会话才可按进度和意图恢复。远端主动播完时不在手机上自动重播。接收端失联时不要假定它已经静音。先重试停止，必要时明确调用 `detach()` 断开控制，本地保持暂停。

使用真实电视验证发现、播放、暂停、定位、音量、失联与回切。模拟接收端的单元测试无法确认具体电视的兼容性。

## 17 的超时与切集

电视启动超过 30 秒时发送 Stop。超时或命令失败只代表状态未知，手机继续暂停。收到停止确认后，切集期间用户发出的播放请求才可在新条目执行，旧节目进度不会写到新条目。投屏中关闭发现会延迟到会话结束后解绑。
