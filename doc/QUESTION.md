## GSYVideoPlayer 问题集锦

**[Click to see the English version](QUESTION_EN.md)**

### v16.0.0 原生播放接入

- 默认 IJK 三 ABI 为 `arm64-v8a` / `armeabi-v7a` / `x86_64`；FFmpeg n6.1.7，OpenSSL 3.5.10。`ex_so` 不含旧版 `armeabi` / `x86` IJK 库。整包通过 Media3 引入的 RTMP 库还提供 `x86`，建议宿主[显式过滤到上述三种 ABI](UPDATE_VERSION.md#v1600-2026-12-26)。
- ARMv7 HTTPS 证书加载崩溃已修复，不需要删掉 ARMv7 或关闭证书校验。显式 `tls_verify` / `ca_file` 等配置会继承至 HLS 子资源；本版验证范围见[原生库清单](IJK_FFMPEG6_NATIVE.md)。
- `soundtouch=1` 为 0.25×–4× 软件倍速；`soundtouch=0` 为设备相关平台倍速。切换引擎需要排空旧音频；超出范围或平台拒绝不能视为已经应用请求值。
- RTSP FORMAT `timeout` 单位为微秒；PLAYER `rtsp-live-max-buffer-ms` 默认 `0`，仅接受 `0` 或 `500..60000` 毫秒。它用于 1× 直播队列恢复，会丢弃旧媒体，不是自动重连开关。
- RTSP 重定向覆盖初始 OPTIONS/DESCRIBE/SETUP/PLAY，不覆盖播放中 REDIRECT 或任意跨端口多控制连接。终止错误后应 reset 或重新建播放器再 seek/start/pause。
- Codec2 的补充选择只考虑 API 29+ 平台报告的普通硬件解码器，不把 `c2.android.*` 软件解码器宣传成硬件加速。
- 无后缀 HLS 播放列表请返回 `application/vnd.apple.mpegurl`。带旋转信息的 MP4/MOV 请保持 `find_stream_info=1`。详见 [16.0.0 迁移说明](UPDATE_VERSION.md#v1600-2026-12-26)和[循环、断流与 SoundTouch 整数溢出修复](IJK_FFMPEG6_NATIVE.md)。


#### ijkplayer模式的，你可能会需要的option大全 : [ff_ffplay_options.h](https://github.com/CarGuo/ijkplayer/blob/4af4d9f9712efac867eef7de28372c7676335388/ijkmedia/ijkplayer/ff_ffplay_options.h)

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

播放 HLS 时关闭普通 HTTP 代理缓存。分片缓存使用 Media3 和 ExoPlayerCacheManager。清单命中不代表全部分片可离线播放。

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

第3步可以通过尝试降低倍数：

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


#### 14、rtsp播放失败问题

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
#### 17、rtsp连接有问题

```
VideoOptionModel videoOptionModel = new VideoOptionModel(IjkMediaPlayer.OPT_CATEGORY_FORMAT, "rtsp_transport", "tcp");
List<VideoOptionModel> list = new ArrayList<>();
list.add(videoOptionModel);
GSYVideoManager.instance().setOptionModelList(list);
```

更多优化（一个setOption对应gsy中VideoOptionModel）
```
//硬解码：1、打开，0、关闭
//mMediaPlayer.setOption(IjkMediaPlayer.OPT_CATEGORY_PLAYER, "mediacodec", 1);
//软解码：1、打开，0、关闭
//mMediaPlayer.setOption(IjkMediaPlayer.OPT_CATEGORY_PLAYER, "videotoolbox", 0);

//rtsp设置 https://ffmpeg.org/ffmpeg-protocols.html#rtsp
mMediaPlayer.setOption(IjkMediaPlayer.OPT_CATEGORY_FORMAT, "rtsp_transport", "tcp");
mMediaPlayer.setOption(IjkMediaPlayer.OPT_CATEGORY_FORMAT, "rtsp_flags", "prefer_tcp");

mMediaPlayer.setOption(IjkMediaPlayer.OPT_CATEGORY_FORMAT, "allowed_media_types", "video"); //根据媒体类型来配置
// 16.0.0：FFmpeg 6 的 RTSP timeout 单位是微秒：20_000_000 = 20 秒；20_000 只有 20 毫秒。
// 新版会保留此选项，不再把 RTSP timeout 当作 RTMP 参数删除。请检查旧配置，勿自动换算。
mMediaPlayer.setOption(IjkMediaPlayer.OPT_CATEGORY_FORMAT, "timeout", 20_000_000L);
mMediaPlayer.setOption(IjkMediaPlayer.OPT_CATEGORY_FORMAT, "buffer_size", 1316);
mMediaPlayer.setOption(IjkMediaPlayer.OPT_CATEGORY_FORMAT, "infbuf", 1);  // 无限读
mMediaPlayer.setOption(IjkMediaPlayer.OPT_CATEGORY_FORMAT, "analyzemaxduration", 100L);
mMediaPlayer.setOption(IjkMediaPlayer.OPT_CATEGORY_FORMAT, "probesize", 10240L);
mMediaPlayer.setOption(IjkMediaPlayer.OPT_CATEGORY_FORMAT, "flush_packets", 1L);
// 可按业务需要关闭 packet-buffering；这不是 rtsp-live-max-buffer-ms 的必需条件。
mMediaPlayer.setOption(IjkMediaPlayer.OPT_CATEGORY_PLAYER, "packet-buffering", 0L);
mMediaPlayer.setOption(IjkMediaPlayer.OPT_CATEGORY_PLAYER, "framedrop", 1L);
```
对应
```
List<VideoOptionModel> list = new ArrayList<>();
VideoOptionModel videoOptionMode01 = new VideoOptionModel(IjkMediaPlayer.OPT_CATEGORY_PLAYER, "fast", 1);//不额外优化
list.add(videoOptionMode01);
VideoOptionModel videoOptionMode02 = new VideoOptionModel(IjkMediaPlayer.OPT_CATEGORY_FORMAT, "probesize", 200);//10240
list.add(videoOptionMode02);
VideoOptionModel videoOptionMode03 = new VideoOptionModel(IjkMediaPlayer.OPT_CATEGORY_FORMAT, "flush_packets", 1);
list.add(videoOptionMode03);
//pause output until enough packets have been read after stalling
VideoOptionModel videoOptionMode04 = new VideoOptionModel(IjkMediaPlayer.OPT_CATEGORY_PLAYER, "packet-buffering", 0);//是否开启缓冲
list.add(videoOptionMode04);
//drop frames when cpu is too slow：0-120
VideoOptionModel videoOptionMode05 = new VideoOptionModel(IjkMediaPlayer.OPT_CATEGORY_PLAYER, "framedrop", 1);//丢帧,太卡可以尝试丢帧
list.add(videoOptionMode05);
//automatically start playing on prepared
VideoOptionModel videoOptionMode06 = new VideoOptionModel(IjkMediaPlayer.OPT_CATEGORY_PLAYER, "start-on-prepared", 1);
list.add(videoOptionMode06);
VideoOptionModel videoOptionMode07 = new VideoOptionModel(IjkMediaPlayer.OPT_CATEGORY_CODEC, "skip_loop_filter", 48);//默认值48
list.add(videoOptionMode07);
//max buffer size should be pre-read：默认为15*1024*1024
VideoOptionModel videoOptionMode11 = new VideoOptionModel(IjkMediaPlayer.OPT_CATEGORY_PLAYER, "max-buffer-size", 0);//最大缓存数
list.add(videoOptionMode11);
VideoOptionModel videoOptionMode12 = new VideoOptionModel(IjkMediaPlayer.OPT_CATEGORY_PLAYER, "min-frames", 2);//默认最小帧数2
list.add(videoOptionMode12);
VideoOptionModel videoOptionMode13 = new VideoOptionModel(IjkMediaPlayer.OPT_CATEGORY_PLAYER, "max_cached_duration", 30);//最大缓存时长
list.add(videoOptionMode13);
//input buffer:don't limit the input buffer size (useful with realtime streams)
VideoOptionModel videoOptionMode14 = new VideoOptionModel(IjkMediaPlayer.OPT_CATEGORY_PLAYER, "infbuf", 1);//是否限制输入缓存数
list.add(videoOptionMode14);
VideoOptionModel videoOptionMode15 = new VideoOptionModel(IjkMediaPlayer.OPT_CATEGORY_FORMAT, "fflags", "nobuffer");
list.add(videoOptionMode15);
VideoOptionModel videoOptionMode16 = new VideoOptionModel(IjkMediaPlayer.OPT_CATEGORY_FORMAT, "rtsp_transport", "tcp");//tcp传输数据
list.add(videoOptionMode16);
VideoOptionModel videoOptionMode17 = new VideoOptionModel(IjkMediaPlayer.OPT_CATEGORY_FORMAT, "analyzemaxduration", 100);//分析码流时长:默认1024*1000
list.add(videoOptionMode17);

GSYVideoManager.instance().setOptionModelList(list);
```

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

#### 20、精准的某个时间开始播放

注意，这个是全局地设置，设置之后如果不需要需要清除这个item。
```
VideoOptionModel videoOptionModel =
                new VideoOptionModel(IjkMediaPlayer.OPT_CATEGORY_PLAYER, "seek-at-start", startPosition);
        List<VideoOptionModel> list = new ArrayList<>();
        list.add(videoOptionModel);
        GSYVideoManager.instance().setOptionModelList(list);
```

#### 21、AudioManager泄漏

https://stackoverflow.com/questions/6445052/android-context-memory-leak-listview-due-to-audiomanager

#### 22、IJK 的 HTTP 断流与重连

普通 HTTP 直连默认不重连，响应提前截断时可能报读取错误。FFmpeg 的 [`reconnect`](https://github.com/CarGuo/FFmpeg/blob/7b4aad19e204f16200e23756e6a3fa9d1b3097d4/libavformat/http.c#L174) 是 FORMAT 类别的布尔选项，不能用 PLAYER 类别的数值设置重试次数。

16.0.0 的 IJK 管理器允许支持 Range、返回强 ETag 且内容稳定的渐进式 MP4 显式使用 `ijkhttphook:` 前缀。满足[重试条件](../gsyVideoPlayer-java/src/main/java/com/shuyu/gsyvideoplayer/player/IjkPlayerManager.java)时，每个播放器实例的默认回调最多放行一次重试。续传时会核对最终地址、强 ETag、总长度和起始偏移。动态内容、带自定义 Range 或已有重连策略的请求应由接入方自行控制。初次建连和读中断的重试选项相互独立。普通直连显式开启 `reconnect=1` 时，若原文件没有强 ETag，仍不能保证前后是同一文件。宿主还需要配置超时。详情见[弱网测试](../tests/r8-consumer/DEVICE.md)。

#### 22、ijk 模式的 mkv 字幕

出了选择 track 之外，还可以配置

```
VideoOptionModel videoOptionModel =
 new VideoOptionModel(IjkMediaPlayer.OPT_CATEGORY_PLAYER, "subtitle", 1);
List<VideoOptionModel> list = new ArrayList<>();
list.add(videoOptionModel);
GSYVideoManager.instance().setOptionModelList(list);
```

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

## 28、




#### 更多配置

更多配置可通过下方链接和图片参考配置


##### [ff_ffplay_options](https://github.com/CarGuo/ijkplayer/blob/4af4d9f9712efac867eef7de28372c7676335388/ijkmedia/ijkplayer/ff_ffplay_options.h)

![](https://raw.githubusercontent.com/CarGuo/GSYVideoPlayer/master/img/code/option1.jpg)
![](https://raw.githubusercontent.com/CarGuo/GSYVideoPlayer/master/img/code/option2.jpg)
