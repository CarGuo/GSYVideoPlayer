# 四种内核与协议

[English](ENGINES_17_EN.md) · [项目首页](../README_CN.md) · [文档目录](GSYVIDEO_PLAYER_PROJECT_INFO.md)

## 同一个界面，四种工厂

| 内核 | 工厂 | 重点验证 |
| --- | --- | --- |
| Android 系统 | `SystemPlaybackEngine::new` | 本地与网络 MP4、HLS、RTSP。解码、倍速与轨道依赖平台和机型 |
| IJK | `IjkPlaybackEngine::new` | 本地、MP4、HLS、RTSP、RTMP。原生库应覆盖目标 ABI |
| Media3 | `Media3Engine::new` | MP4、HLS、DASH、RTSP、RTMP。核对扩展依赖和设备解码器 |
| AliPlayer | `AliPlaybackEngine::new` | 先验证应用授权，再测本地、MP4、HLS 和业务流 |

表中列出适配目标。能打开一个 MP4 不代表同容器中的另一种编码一定可以播放。点播应检验定位和回放，直播应检验持续前进、断流、恢复与不可定位窗口。只有设备回执能作为对应场景的验收结果。

## 有差异时如何显示控件

- 通过 `state.can(Command.SEEK)` 判断当前源能否定位。`getStreamPositionMs()` 是流内部时间，在滑动窗口中可能跳变，不能直接用作定位目标。
- `TrackSelection` 为空或没有可用音轨时禁用选择按钮。换源之后重新获取轨道 ID。只有 `canAuto(type)` 返回真才显示自动选轨。
- Media3、IJK 和 Ali 支持 `withDecoderPreference`。`DecoderPreference` 表示请求的偏好，最终解码器需要独立观测。系统播放器使用平台策略。
- IJK 直连需要证书验证时使用 `IjkPlaybackEngine.withVerifiedHttps(context, pem)`。必须传入可信、可读的 PEM 文件，这一路绕过本地代理和磁盘缓存。

## 阿里云授权

工程接入 `7.20.0-full`。先用[官方应用](https://help.aliyun.com/zh/apsara-video-sdk/demo-for-mediabox-sdk)和[官方 Android 示例](https://github.com/MediaBox-Demos/AliPlayer-Android)验证媒体，再按[授权说明](https://help.aliyun.com/zh/vod/developer-reference/obtain-the-player-sdk-license)为实际包名和签名配置。`AliPlaybackException.isLicenseError()` 返回真时把结果记为授权阻塞，不能算通过。

## 检查实际解码器

首帧后通过 `session.capability(VideoDecoderInfo.class)` 查询。Media3 上报已初始化的解码器名，IJK 上报底层解码器信息。先判空，再读 `getVideoDecoderName()`。未就绪时返回空字符串。系统播放器由平台选择，阿里云需要厂商授权。不可将 `DecoderPreference` 本身当作实际启用了硬解的证据。

IJK 软解默认用 EGL 输出，切换时可以把同一块画面交给硬解。Android 10 及以上如果 IJK 没找到合适的旧式解码器，两个入口都会继续查找可用的 Codec2 硬件解码器。自定义 `overlay-format` 会覆盖默认值，请在真机复测软硬解双向切换。
