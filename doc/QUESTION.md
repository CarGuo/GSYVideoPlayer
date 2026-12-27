# 播放问题排查

[English](QUESTION_EN.md) · [文档目录](GSYVIDEO_PLAYER_PROJECT_INFO.md)

### 有声音或进度却看不到视频

先比较 `selection`、`ready`、`firstFrameMs` 和真实画面。`active` 表示允许播放。视频首帧事件不等于最终显示的像素。如果更换窗口后黑屏，检查目标 Surface 的有效性、前台持有者以及旧窗口的销毁顺序。纯音频使用 `audioReady`。参见[状态与错误](EVENTS.md)。

### 直播无法拖动

通过 `state.can(Command.SEEK)` 控制入口。滚动窗口的流时间可能变化，不能直接拿 `getStreamPositionMs()` 定位。HLS 网址无法单凭后缀区分直播和点播，构造请求时明确标记 `live(true)`。

### 列表已经预加载，切换还是慢

分别记录候选准备、`warmSelection`、首帧事件和实际纹理到达。候选可能被网络策略、内存压力、方向变化或直播标志取消。检查设备是否允许第二路预备解码器。参见[竖滑策略](SHORT_VIDEO.md)。

### 离线播放失败

先检查 `supports`、`inspect`、请求头、来源和目录。仅允许完整且匹配的请求离线播放。缓存不存在时应保留错误，不能悄悄回源。详情见[缓存与下载](CACHE.md)。

### IJK 找不到原生库或网络失败

使用一套匹配的 FFmpeg、player、SDL 文件。检查 APK 目标 ABI、[构建方法](BUILD_SO.md)与[编解码清单](DECODERS.md)。直连 HTTPS 需要验证证书时使用 `withVerifiedHttps`。错误的 CA、证书主机名和过期证书都需要单独排查。

### 阿里云许可被拒绝

先在[官方 Demo](https://help.aliyun.com/zh/apsara-video-sdk/demo-for-mediabox-sdk)检查媒体，再核对实际应用的包名和签名。`isLicenseError()` 为真时记录数值错误码，无需复制完整请求或授权内容。参见[独立测试宿主](../tests/session-consumer/README.md)。

### 提交问题前

提供版本、模块组合、设备型号、API、ABI、页大小、内核、协议、编码、最短步骤和删敏后的状态序列。附上可公开复现的媒体或本地测试源名称，避免包含账号、授权头、签名参数和用户文件。
