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

### 接入与混淆

- **只有 Release 出错。** 对照[依赖组合](DEPENDENCIES.md)和[混淆消费端](../tests/r8-consumer/build.gradle)。检查运行时是否混入多版库，先还原异常堆栈，再检查自定义工厂、反射类和 JNI 入口。不要靠全包保留掩盖缺失的运行时依赖。
- **`UnsatisfiedLinkError`。** 先在实际安装的 APK 或 ABI 拆分包中找齐 `libijkffmpeg.so`、`libijkplayer.so`、`libijksdl.so`。IJK 支持 `arm64-v8a`、`armeabi-v7a`、`x86_64`，选择对应架构包或 `ex_so` 一种。`adb shell getprop ro.product.cpu.abilist` 查看设备支持列表，`adb shell getconf PAGE_SIZE` 查看页大小。只有装载成功后才排查编码格式。

### 全屏停止、旋转重播、封面黑屏

列表回收旧行时不要释放已经交给全屏窗口的会话。自管输出时按对象解绑旧 Surface。Activity 重建前记录条目、位置、静音和用户的暂停意图。参见[窗口交接](WINDOWS.md)、[方向处理](ORIENTATION.md)与[保留画面](KEEP_LAST_FRAME.md)。

### 如何设置 Cookie、请求头和起播位置

把业务允许发送给该源的头放在 `Map<String, String> requestHeaders` 中，包括确有需要的 `Cookie`。替换账号或签名后重新构造请求，日志中去掉凭据。

```java
PlaybackItem item = new PlaybackItem.Builder(mediaId, url)
    .headers(requestHeaders).live(isLive).cache(!isLive && useCache).build();
session.setMediaItem(item);
session.play();
```

标准控件对应 `GSYVideoOptionBuilder.setMapHeadData(requestHeaders)` 与 `setSeekOnStart(ms)`。会话中先检查 `state.can(Command.SEEK)` 再调用 `session.seekTo(ms)`。中文路径遇到 400 时检查每个路径段是否只编码了一次。403、404 要核对签名有效期、重定向和最终路径，避免改写已签名查询串。

### HLS 缓存

- **直播清单过期。** 旧版 16.0.0 控件对直播关闭 `setCacheWithPlay(false)`。17 为直播显式设置 `live(true)` 并禁用缓存。内置 [Media3 分流](../gsyVideoPlayer-media3/src/main/java/com/shuyu/gsyvideoplayer/media3/Media3DataSourceRouter.java)在线时让清单和 HLS 密钥回源，播放缓存可写入媒体和初始化分片。普通 HTTP 文件代理跳过 HLS。
- **本地 m3u8 或无后缀地址失败。** 逐项检查子清单、相对分片、密钥地址及访问权限。无后缀 HLS 要确认服务端返回 `application/vnd.apple.mpegurl`。仅有清单不能证明离线完整。
- **弱网起播慢、拖动回跳或反复缓冲。** 固定同一片源，分别关闭预加载和磁盘缓存，对比首帧、分片延迟与 Range 响应。长关键帧间隔会增加定位成本。等定位完成再比较实际画面，检查 `seekError`。17 的独立 IJK 已启用 `enable-accurate-seek`。

### 同一路 RTSP 在 IJK 能播，Media3 却没有首帧

出现 `missing sprop parameter` 时检查服务端 DESCRIBE 返回的 H.264 SDP。`a=fmtp` 中的 `sprop-parameter-sets` 应提供与码流一致的 SPS 和 PPS。TCP 和超时设置解决不了缺失的参数。参见 [Media3 RTSP 格式要求](https://developer.android.com/media/media3/exoplayer/rtsp)。

### 28、IJK 选项如何生效

独立 [IjkPlaybackEngine](../gsyVideoPlayer-ijk/src/main/java/com/shuyu/gsyvideoplayer/ijk/IjkPlaybackEngine.java) 自行设置起播、SoundTouch 和精确定位选项，不读取全局列表。下面仅针对仍通过 [IjkPlayerManager](../gsyVideoPlayer-java/src/main/java/com/shuyu/gsyvideoplayer/player/IjkPlayerManager.java) 播放的共享入口。准备前设置 [VideoOptionModel](../gsyVideoPlayer-base/src/main/java/com/shuyu/gsyvideoplayer/model/VideoOptionModel.java)，管理器会复制列表。以下为支持 TCP 的 RTSP 源保留其他选项并设 20 秒超时。

```java
GSYVideoManager manager = GSYVideoManager.instance();
int format = IjkMediaPlayer.OPT_CATEGORY_FORMAT;
List<VideoOptionModel> options = new ArrayList<>();
List<VideoOptionModel> current = manager.getOptionModelList();
if (current != null) {
    for (VideoOptionModel item : current) {
        if (item == null) continue;
        if (item.getCategory() == format && ("rtsp_transport".equals(item.getName())
                || "timeout".equals(item.getName()))) continue;
        options.add(item);
    }
}
options.add(new VideoOptionModel(format, "rtsp_transport", "tcp"));
options.add(new VideoOptionModel(format, "timeout", 20_000_000));
manager.setOptionModelList(options);
```

| 类别 | 选项 | 排查要点 |
| --- | --- | --- |
| FORMAT | `rtsp_transport`、`timeout` | RTSP 超时单位为微秒。`20_000` 只有 20 毫秒 |
| FORMAT | `probesize`、`analyzeduration` | 分别按字节和微秒设置。探测过短可能漏掉音轨或旋转信息 |
| PLAYER | `rtsp-live-max-buffer-ms` | 默认 0 关闭。500 至 60000 毫秒用于 1 倍速直播丢弃积压，断线重连需另行处理 |
| PLAYER | `soundtouch`、`framedrop` | 前者选择变速方式，后者控制迟到视频帧。核对倍速要实测媒体时间与实际时间 |
| CODEC | `skip_loop_filter` | 跳过环路滤波可能改变画质。先用同一片源检查软硬解、分辨率和帧率 |

[IJK 选项分类](../img/code/option1.jpg) · [配置到准备播放](../img/code/option2.jpg) · [原生选项表](DECODERS.md)

### IJK 断流、变速和选轨

- **HTTP 断流。** 直接 IJK 驱动的恢复回调每个实例最多放行一次重试，显式 `Range` 或 `If-Range` 会关闭这次重试。终止错误后由宿主决定是否调用 `play()` 创建新尝试。
- **起播时进度停住。** 分别记录首次画面、音频播放头和时间推进。17 修正了小米上切换 SoundTouch 时过早等待排空的问题，见[原生回归说明](IJK_FFMPEG6_NATIVE.md)。
- **有画面没声音、切轨无效。** 先看静音、焦点和当前源的可用轨道。按[选轨能力](ENGINES_17.md)读取 ID，换源后重新查询。默认 IJK 原生库未包含字幕解码器，MKV 可用[外挂字幕](SUBTITLE_CN.md)。

### 提交问题前

提供版本、模块组合、设备型号、API、ABI、页大小、内核、协议、编码、最短步骤和删敏后的状态序列。附上可公开复现的媒体或本地测试源名称，避免包含账号、授权头、签名参数和用户文件。
