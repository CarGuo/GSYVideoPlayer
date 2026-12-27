## GSYVideoPlayer 问题集锦

**[Click to see the English version](QUESTION_EN.md)**

### v16.0.0 原生播放接入

- 默认 IJK 三 ABI 为 `arm64-v8a` / `armeabi-v7a` / `x86_64`；FFmpeg n6.1.7，OpenSSL 3.5.10。`ex_so` 不含旧版 `armeabi` / `x86` IJK 库。整包通过 Media3 引入的 RTMP 库还提供 `x86`，建议宿主[显式过滤到上述三种 ABI](UPDATE_VERSION.md#v1600-2026-12-27)。
- ARMv7 HTTPS 证书加载崩溃已修复，不需要删掉 ARMv7 或关闭证书校验。显式 `tls_verify` / `ca_file` 等配置会继承至 HLS 子资源；本版验证范围见[原生库清单](IJK_FFMPEG6_NATIVE.md)。
- `soundtouch=1` 为 0.25×–4× 软件倍速；`soundtouch=0` 为设备相关平台倍速。切换引擎需要排空旧音频；超出范围或平台拒绝不能视为已经应用请求值。
- RTSP FORMAT `timeout` 单位为微秒；PLAYER `rtsp-live-max-buffer-ms` 默认 `0`，仅接受 `0` 或 `500..60000` 毫秒。它用于 1× 直播队列恢复，会丢弃旧媒体，不是自动重连开关。
- RTSP 重定向覆盖初始 OPTIONS/DESCRIBE/SETUP/PLAY，不覆盖播放中 REDIRECT 或任意跨端口多控制连接。终止错误后应 reset 或重新建播放器再 seek/start/pause。
- Codec2 的补充选择只考虑 API 29+ 平台报告的普通硬件解码器，不把 `c2.android.*` 软件解码器宣传成硬件加速。
- 无后缀 HLS 播放列表请返回 `application/vnd.apple.mpegurl`。带旋转信息的 MP4/MOV 请保持 `find_stream_info=1`。详见 [16.0.0 迁移说明](UPDATE_VERSION.md#v1600-2026-12-27)和[循环、断流与 SoundTouch 整数溢出修复](IJK_FFMPEG6_NATIVE.md)。


参见[第 28 项的 IJK 选项对照表](#28ijk-选项如何生效)和[本版编解码配置](DECODERS.md)。

> 在线分析：https://gpac.github.io/mp4box.js/test/filereader.html

**ijkplayer问题第三方总结 https://juejin.im/entry/5bc7e7d6e51d450e4f392088**



#### 接入与混淆

优先使用 Maven Central，源码工程使用 Gradle Wrapper。参见[依赖选择](DEPENDENCIES.md)与 [R8 full mode](R8_ANALYZER_REPORT.md)。

#### 3、找不到对应的so或者链接so错误。

  可以配置ndk abiFilters，确保使用到的so文件夹下都有对用的so文件，用Analyze Apk查看so是否应打包到各个文件夹。

  参考[#issue23](https://github.com/CarGuo/GSYVideoPlayer/issues/23)

  参考[#issue24](https://github.com/CarGuo/GSYVideoPlayer/issues/24)

  参考[ndk 过滤选择介绍](https://www.diycode.cc/topics/691)

  是否已经添加下方的代码到gradle
```
android {


        ···

    defaultConfig {
        ···
        ndk {

            //APP的build.gradle设置支持的SO库架构

            abiFilters 'arm64-v8a', 'armeabi-v7a', 'x86_64'
        }

    }
}
```

```
sourceSets {
    main {
        jniLibs.srcDirs = ['libs']
    }
}
```

#### 3、全屏的时候自动停止了

　是否监听了列表滑动了，在监听里更新了列表之类的。

#### 4、播放格式与原生模块选择

v16.0.0 的 arm64/armv7a/x64 与 ex_so 使用相同 FFmpeg 6 配置，不再按普通/扩展版的 MPEG 差异选择。先检查媒体容器、编解码器及设备能力，详见 [DECODERS.md](DECODERS.md)。

如果拍摄的视频播放不了，可以尝试用使用系统录制的项目：[VideoRecord](https://github.com/CarGuo/VideoRecord)
或者使用JAVACV录制的项目：[FFmpegRecorder](https://github.com/CrazyOrr/FFmpegRecorder )，测试视频是否可以播放。

黑屏相关issues：
https://github.com/Bilibili/ijkplayer/issues/2541
https://github.com/Bilibili/ijkplayer/pull/1875


#### 5、HLS 缓存

普通 HTTP 代理不适用于 HLS。传统控件需要缓存点播分片时，请配对使用 `Exo2PlayerManager` 和 `ExoPlayerCacheManager`。

- **已发布的 16.0.0** 可能复用过期清单。播放 HLS 直播时，请对该源设置 `setCacheWithPlay(false)`。
- **16.0.0 之后的开发中源码**使用内置 Media3 数据源在线播放时，清单和 AES 密钥直接回源，只缓存媒体和初始化分片。完整的离线下载可单独读取，残缺下载不会拼入在线流。详见[缓存结构图](GSYVIDEO_PLAYER_PROJECT_INFO.md#media3-从哪里读取数据)。

清单命中不代表可以离线播放。在后台线程调用 `CacheHelper.inspect(context, dir, headers, contentId, url)`，传入下载时的目录、请求头、内容 ID 和地址，即可检查下载数据的完整性。DRM 许可证需另行检查。

#### 6、为什么拖动视屏会弹回来，因为ijk的FFMPEG对关键帧问题。
可以尝试以下设置
```
VideoOptionModel videoOptionModel = new VideoOptionModel(IjkMediaPlayer.OPT_CATEGORY_PLAYER, "enable-accurate-seek", 1);
List<VideoOptionModel> list = new ArrayList<>();
list.add(videoOptionModel);
GSYVideoManager.instance().setOptionModelList(list);
```

#### 7、视频旋转后重新开始，配置AndroidManifest.xml。
```
<activity
    android:name=".PlayActivity"
    android:configChanges="keyboard|keyboardHidden|orientation|screenSize|screenLayout|smallestScreenSize|uiMode"
    android:screenOrientation="portrait" />
```

#### 8、弱网络加载速度太慢。
若网络环境不好，可以尝试关闭缓存来播放，因为proxy方式的边播边缓存对于网络的要求有点高。

#### 9、如何设置cookie。
在setUp的时候，设置带有 Map<String, String> mapHeadData 参数的方法，在Ijk内部其实就是转为setOption方法。
可参考ijkPlayer的[issues-1150](https://github.com/Bilibili/ijkplayer/issues/1150)

#### 10、多个分片播放的功能，请查阅:
[issue64](https://github.com/CarGuo/GSYVideoPlayer/issues/64)
[issue490](https://github.com/Bilibili/ijkplayer/issues/490)
[分片播放资料](http://www.jianshu.com/p/ea794a357b48)

#### 11、有画面没声音，有声音没画面。
1、这种情况一般都是so里没有打包支持的格式，如果需要支持你想要的格式，可以自己重新编译so，在module配置文件加上需要额外支持的格式。github首页有编译教程。

[2、某些时候，TextureView需要开启硬件加速](https://github.com/CarGuo/GSYVideoPlayer/issues/266) 如application标签中的 `android:hardwareAccelerated="true"`

#### 12、视频声音画面不同步。

模拟器的不接！

1、是否关闭了硬解码！

2、Activity的config是否配置了！

3、视频的分辨率和帧数是多少，机器是否支持的了

解码跟不上时，可以评估丢弃迟到的视频帧。示例中的 `framedrop` 不改变播放倍速。

```
VideoOptionModel videoOptionModel =
        new VideoOptionModel(IjkMediaPlayer.OPT_CATEGORY_PLAYER, "framedrop", 50);
List<VideoOptionModel> list = new ArrayList<>();
list.add(videoOptionModel);
GSYVideoManager.instance().setOptionModelList(list);
```

#### 13、url视频文件中文名。

对于如http://xxxxxxx.中文.mp4的url，如果出现 http 400 error的情况，请自行转换中文url到url编码；
如 http://tool.oschina.net/encode?type=4 这里转化。


#### 14、为什么同一路 RTSP 在 IJK 能播，Media3 却没有首帧？

如果日志里有 `missing sprop parameter`，请检查 RTSP 服务端对 `DESCRIBE` 的响应。H.264 视频轨的 SDP `a=fmtp` 行需要用 `sprop-parameter-sets` 提供与码流一致的 SPS 和 PPS。只在视频包里发送这两个参数，Media3 可能在请求播放前就报错。请在源站或转发服务补齐参数。切换 TCP 或加长超时无法补齐它们。详见 [Media3 的 RTSP 格式要求](https://developer.android.com/media/media3/exoplayer/rtsp)。

https://github.com/CarGuo/GSYVideoPlayer/issues/232

https://github.com/CarGuo/GSYVideoPlayer/issues/207


#### 15、m3u8拖动seek之后，加载很长时间

https://github.com/Bilibili/ijkplayer/issues/2874

https://github.com/CarGuo/GSYVideoPlayer/issues/252

#### 16、播放本地m3u8有问题

```
VideoOptionModel videoOptionModel =
        new VideoOptionModel(IjkMediaPlayer.OPT_CATEGORY_FORMAT, "protocol_whitelist", crypto,file,http,https,tcp,tls,udp);
VideoOptionModel videoOptionModel2 =
        new VideoOptionModel(IjkMediaPlayer.OPT_CATEGORY_FORMAT, "allowed_extensions", ALL);
List<VideoOptionModel> list = new ArrayList<>();
list.add(videoOptionModel);
list.add(videoOptionModel2);
GSYVideoManager.instance().setOptionModelList(list);
```

#### 17、如何为 RTSP 指定 TCP 和超时

如果服务器支持 TCP，可以在准备播放前指定 `rtsp_transport=tcp`。下面使用默认管理器，并保留已有的其他选项。示例将 [RTSP 套接字超时](https://github.com/CarGuo/FFmpeg/blob/7b4aad19e204f16200e23756e6a3fa9d1b3097d4/libavformat/rtsp.c#L101)设为 20 秒。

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

| 目标 | 选项 | 16.0.0 注意事项 |
| --- | --- | --- |
| 设置连接后的读写超时 | FORMAT `timeout` | 单位为微秒。旧配置中的 `20_000` 只有 20 毫秒，升级时请核对。 |
| 减少直播积压 | PLAYER `rtsp-live-max-buffer-ms` | 默认 `0` 关闭，启用范围为 `500..60000` 毫秒。1× 直播恢复时会丢弃旧媒体。无需关闭 `packet-buffering`。 |
| 调整探测 | FORMAT `probesize`、`analyzeduration` | 分别用字节和微秒。过小可能导致轨道信息不全。 |
| 调整预读 | PLAYER `min-frames`、`max-buffer-size` | [原生默认值](https://github.com/CarGuo/ijkplayer/blob/4af4d9f9712efac867eef7de28372c7676335388/ijkmedia/ijkplayer/ff_ffplay_def.h#L92-L100)分别为 `50000` 和 15 MiB。`2` 是 `min-frames` 下限。 |
| 调整解码 | CODEC `skip_loop_filter` | [FFmpeg 默认值](https://github.com/CarGuo/FFmpeg/blob/7b4aad19e204f16200e23756e6a3fa9d1b3097d4/libavcodec/options_table.h#L257-L266)为 `0`。`48` 请求跳过所有帧的环路滤波，可能影响画质。 |

#### 18、url切换400/404（http与https域名共用等）

```
        VideoOptionModel videoOptionModel =
                new VideoOptionModel(IjkMediaPlayer.OPT_CATEGORY_FORMAT, "dns_cache_clear", 1);
        List<VideoOptionModel> list = new ArrayList<>();
        list.add(videoOptionModel);
        VideoOptionModel videoOptionModel2 = new VideoOptionModel(IjkMediaPlayer.OPT_CATEGORY_FORMAT, "dns_cache_timeout", -1);
        list.add(videoOptionModel2);
        GSYVideoManager.instance().setOptionModelList(list);

```

#### 19、全屏与非全屏的同步问题

有一些自定义操作，需要全屏与非全屏切换之间做同步处理，具体操作是重载下面两个方法，实现自己的自定义操作，详细可参考demo。
外部获取当前播放器，推荐使用`play.getCurPlay().xxxxxx`
```
/**
 * 全屏时将对应处理参数逻辑赋给全屏播放器
 *
 * @param context
 * @param actionBar
 * @param statusBar
 * @return
 */
@Override
public GSYBaseVideoPlayer startWindowFullscreen(Context context, boolean actionBar, boolean statusBar) {
    SmartPickVideo sampleVideo = (SmartPickVideo) super.startWindowFullscreen(context, actionBar, statusBar);
    sampleVideo.mSourcePosition = mSourcePosition;
    sampleVideo.mType = mType;
    sampleVideo.mUrlList = mUrlList;
    sampleVideo.mTypeText = mTypeText;
    sampleVideo.mSwitchSize.setText(mTypeText);
    return sampleVideo;
}

/**
 * 推出全屏时将对应处理参数逻辑返回给非播放器
 *
 * @param oldF
 * @param vp
 * @param gsyVideoPlayer
 */
@Override
protected void resolveNormalVideoShow(View oldF, ViewGroup vp, GSYVideoPlayer gsyVideoPlayer) {
    super.resolveNormalVideoShow(oldF, vp, gsyVideoPlayer);
    if (gsyVideoPlayer != null) {
        SmartPickVideo sampleVideo = (SmartPickVideo) gsyVideoPlayer;
        mSourcePosition = sampleVideo.mSourcePosition;
        mType = sampleVideo.mType;
        mTypeText = sampleVideo.mTypeText;
        mSwitchSize.setText(mTypeText);
        setUp(mUrlList, mCache, mCachePath, mTitle);
    }
}
```

#### 20、如何指定起播位置

`startPosition` 以毫秒为单位，实际定位精度取决于媒体和数据源。使用默认管理器时，请在后续播放无需定位时移除此项。

```java
int startPosition = 6_000;
VideoOptionModel start = new VideoOptionModel(
        IjkMediaPlayer.OPT_CATEGORY_PLAYER, "seek-at-start", startPosition);
```

将 `start` 加入当前选项列表的副本，替换原有的 PLAYER `seek-at-start` 项，再调用 `manager.setOptionModelList(options)`。起播定位也适用于可定位的本地文件。

#### 21、AudioManager泄漏

https://stackoverflow.com/questions/6445052/android-context-memory-leak-listview-due-to-audiomanager

#### 22、IJK 的 HTTP 断流与重连

普通 HTTP 直连默认不重连，响应提前截断时可能报读取错误。FFmpeg 的 [`reconnect`](https://github.com/CarGuo/FFmpeg/blob/7b4aad19e204f16200e23756e6a3fa9d1b3097d4/libavformat/http.c#L174) 是 FORMAT 类别的布尔选项，不能用 PLAYER 类别的数值设置重试次数。

16.0.0 的 IJK 管理器允许支持 Range、返回强 ETag 且内容稳定的渐进式 MP4 显式使用 `ijkhttphook:` 前缀。满足[重试条件](../gsyVideoPlayer-java/src/main/java/com/shuyu/gsyvideoplayer/player/IjkPlayerManager.java)时，每个播放器实例的默认回调最多放行一次重试。续传时会核对最终地址、强 ETag、总长度和起始偏移。动态内容、带自定义 Range 或已有重连策略的请求应由接入方自行控制。初次建连和读中断的重试选项相互独立。普通直连显式开启 `reconnect=1` 时，若原文件没有强 ETag，仍不能保证前后是同一文件。宿主还需要配置超时。详情见[弱网测试](../tests/r8-consumer/DEVICE.md)。

#### 22、IJK 能显示 MKV 内嵌字幕吗

`matroska` 解复用器可以识别容器中的字幕轨。16.0.0 默认三种 ABI 的 [FFmpeg 配置](DECODERS.md)未启用字幕解码器，仅设置 PLAYER `subtitle=1` 或选择轨道仍无法解码字幕。自定义构建时请先核对字幕格式和对应的解码器。

#### 23、封面到播放过程的黑屏问题

https://github.com/CarGuo/GSYVideoPlayer/issues/3941#issuecomment-1972409662

### 24、其他问题

https://github.com/CarGuo/GSYVideoPlayer/issues/2997#issuecomment-711480841


### 25、seek 后花屏、死循环 buffer 问题

```
invalid dts/pts combination 740157300
```

- dts没有值时，返回回去后，解码状态全部进行了reset，则送入的第一帧信息应该为关键帧，否则该帧需要参考其他帧，产生花屏。
- dts时间戳有误，将出现dts转化为微秒后永远小于seek传入时间问题，则永远无法返回packet，导致seek僵死。
- 判断packet是否为关键帧，忽略了该packet是否为视频，如果该packet为音频并且flag & AV_PKT_FLAG_KEY的结果为真，则将返回该packet并清空seek标准。后续读到的视频也有非关键帧的可能，从而导致花屏。

### 26、增加 ijk 代理支持
```java
VideoOptionModel videoOptionModel2 = new VideoOptionModel(IjkMediaPlayer.OPT_CATEGORY_FORMAT, "http_proxy", "http://192.168.0.116:8888 ");
List<VideoOptionModel> list = new ArrayList<>();
list.add(videoOptionModel2);
GSYVideoManager.instance().setOptionModelList(list);
```

### 27、ijk 出现切换音轨失败问题 [#3790](https://github.com/CarGuo/GSYVideoPlayer/issues/3790)

```java
        VideoOptionModel videoOptionModel2 = new VideoOptionModel(IjkMediaPlayer.OPT_CATEGORY_PLAYER, "min-frames", 25);
        List<VideoOptionModel> list = new ArrayList<>();
        list.add(videoOptionModel2);
        GSYVideoManager.instance().setOptionModelList(list);
```

```java
       binding.change.setOnClickListener(new View.OnClickListener() {
            int index = 0;

            @Override
            public void onClick(View view) {
                IjkMediaPlayer player =  ((IjkMediaPlayer)((IjkPlayerManager)binding.detailPlayer.getGSYVideoManager().getPlayer() ).getMediaPlayer());
                player.selectTrack(1);
            }
        });
```

### 28、IJK 选项如何生效

在发起播放前，把 [VideoOptionModel](../gsyVideoPlayer-base/src/main/java/com/shuyu/gsyvideoplayer/model/VideoOptionModel.java) 列表交给本次播放使用的管理器。每项传入类别、名称和一个 `int` 或 `String` 值。`setOptionModelList` 会替换整个列表。第 17 项演示了如何保留已有配置。

```mermaid
flowchart TD
    option["VideoOptionModel"] --> manager["setOptionModelList"]
    manager -->|准备播放| session["PlaybackSession 复制选项"]
    session -->|IjkPlayerManager 逐项传入| apply["IjkMediaPlayer.setOption"]
    apply --> ready["prepareAsync"]
```

[播放会话](../gsyVideoPlayer-java/src/main/java/com/shuyu/gsyvideoplayer/PlaybackSession.java)在收到准备请求时保存选项副本。之后更新列表只影响下一次准备。[IjkPlayerManager](../gsyVideoPlayer-java/src/main/java/com/shuyu/gsyvideoplayer/player/IjkPlayerManager.java) 按类别下发选项。`FORMAT` 管理协议与解复用，`CODEC` 管理解码器，`PLAYER` 控制播放器。`SWS` 对应缩放和像素转换，本版关闭了读取该组选项的视频滤镜。完整常量见[选项分类](DECODERS.md#配置-ijk-选项)。

**速查图**　[IJK 选项分类](../img/code/option1.jpg) · [从设置到准备播放](../img/code/option2.jpg)

#### 输入、显示和定位

左列是旧版桌面 `ffplay` 命令行参数。Android 端请使用右列的接口或选项名。表内默认值取自 [IJK 原生选项表](https://github.com/CarGuo/ijkplayer/blob/4af4d9f9712efac867eef7de28372c7676335388/ijkmedia/ijkplayer/ff_ffplay_options.h)，应用和 GSY 的显式设置可以覆盖它们。

| 旧命令行参数 | 需求 | GSY 16.0.0 的 Android IJK 实现 |
| --- | --- | --- |
| `-x` `-y` `-s` `-fs` `-window_title` | 窗口大小、全屏和标题 | 在 Android 布局和播放器视图中设置。进入全屏用 `startWindowFullscreen(...)`。 |
| `-an` `-vn` `-nodisp` | 禁用音频、视频或画面显示 | PLAYER 的 `an`、`vn`、`nodisp` 默认都为 `0`。按需把对应项设为 `1`。只需静音时，使用管理器的 `setNeedMute(true)` 保留音轨。 |
| `-sn` | 禁用字幕 | PLAYER `subtitle` 默认 `0`，设为 `1` 请求解码。默认三种 ABI 未启用字幕解码器。 |
| `-ss` `-t` `-bytes` | 起播位置、播放时长、按字节定位 | PLAYER `seek-at-start` 默认 `0`，单位为毫秒。播放中调用 `seekTo(ms)`。应用负责按时停止，IJK 未提供同名的字节定位开关。 |
| `-f` `-codec` | 指定输入格式或解码器 | PLAYER `iformat` 可指定已启用的解复用器，如 `mov`。默认自动探测。`codec` 不能直接作为 PLAYER 键，解码器参数归入 CODEC。 |
| `-af` `-autorotate` | 音频滤镜、视频旋转 | 此版 [IJK 配置](https://github.com/CarGuo/ijkplayer/blob/4af4d9f9712efac867eef7de28372c7676335388/ijkmedia/ijkplayer/config.h#L32-L37) 关闭滤镜路径。GSY 启用硬解时会设置 PLAYER `mediacodec-auto-rotate=1`。保留 `find_stream_info=1` 读取旋转信息。 |

#### 选轨、同步和缓存

| 旧命令行参数 | 需求 | GSY 16.0.0 的 Android IJK 实现 |
| --- | --- | --- |
| `-ast` `-vst` `-sst` | 选音轨、视频轨或字幕轨 | 准备完成后用 `getTrackInfo()` 查询轨道，再对支持的轨道调用 `selectTrack(index)`。索引由当前媒体决定。 |
| `-stats` `-sync` | 观察帧率、控制同步 | 在 `IjkMediaPlayer` 实例上调用 `getVideoOutputFramesPerSecond()` 读取输出帧率。PLAYER `sync-av-start` 默认 `1`，只控制起播同步，无法用它选择主时钟。 |
| `-fast` `-framedrop` | 解码优化、丢弃迟到帧 | PLAYER `fast` 和 `framedrop` 默认都为 `0`。`fast=1` 允许偏离规范的优化。`framedrop` 可设为 `-1..120`，数值不代表播放倍速。 |
| `-infbuf` | 放开输入缓冲限制 | PLAYER `infbuf` 默认 `0`，设为 `1` 可放开常规预读限制，可能增加内存占用。限制实时 RTSP 队列时请看第 17 项。 |
| `-loop` | 循环播放 | 优先使用 `setLooping(true)`。IJK 的 PLAYER `loop=1` 表示播放一次，`loop=0` 表示持续循环。 |
| `-autoexit` `-exitonkeydown` `-exitonmousedown` | 播放结束、按键或点击后退出 | 在完成回调、按键和触摸事件中处理退出，按页面生命周期释放播放器。 |
