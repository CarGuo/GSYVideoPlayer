
**[English](README.md)** · [运行效果](#player-gallery) · [架构图](#player-architecture) · [原版演示](#original-demos) · [中文 Wiki](https://github.com/CarGuo/GSYVideoPlayer/wiki) · [English Wiki](https://github.com/CarGuo/GSYVideoPlayer/wiki/Home-EN)

[![GSYVideoPlayer](https://cdn.jsdelivr.net/gh/CarGuo/GSYVideoPlayer@f57edbbcead70d3c62a51e6ef48a9368a4bba272/img/readme/logo.webp)](./img/home_logo.png)

## 支持 [IJKPlayer](https://github.com/CarGuo/ijkplayer)、 [Media3(EXOPlayer2)](https://github.com/androidx/media)、MediaPlayer、AliPlayer，实现了多功能的视频播放器。 (请仔细阅读下方各项说明，大多数问题可在下方找到解答)。

## * 鸿蒙版本[openharmony-tpc/GSYVideoPlayer](https://gitcode.com/openharmony-tpc/openharmony_tpc_samples/tree/master/GSYVideoPlayer)

> ## 如果克隆太慢或者图片看不到，可尝试从以下地址同步
> - **GitCode** https://gitcode.com/ZuoYueLiang/GSYVideoPlayer
> - **码云**：https://gitee.com/CarGuo/GSYVideoPlayer

 类型          | 功能
-------------|-------------------------------------------------------------------------------------------------------------------------------------------------
 **缓存**      | **边播边缓存，使用了[AndroidVideoCache](https://github.com/danikula/AndroidVideoCache)；Media3(ExoPlayer)使用SimpleCache。**
 **协议**      | **h263\4\5、Https、concat、rtsp、hls、rtmp、crypto、mpeg等等。[（ijk模式格式支持）](https://github.com/CarGuo/GSYVideoPlayer/blob/master/doc/DECODERS.md)**
 **滤镜**      | **基础滤镜、水印、多重播放，以及多 pass 高斯、金字塔模糊、Bloom、LUT 调色、美颜、Glitch、CRT、老电视信号干扰。[说明](doc/RECENT_FEATURES.md)。**
 **帧图**      | **视频第一帧、视频帧截图功能、播放器 UI 组合截图功能，视频生成gif功能。**
 **播放**      | **列表播放、列表连续播放、重力旋转与手动旋转、视频本身rotation旋转属性、快播和慢播、网络视频加载速度。**
 **画面**      | **调整显示比例:默认、16:9、4:3、填充；播放时旋转画面角度（0,90,180,270）；镜像旋转。**
 **内核**      | **IJKPlayer、Media3(EXOPlayer)、MediaPlayer、AliPlayer切换、自定义内核**
 **布局**      | **全屏与非全屏两套布局切换、没有任何操作控件的纯播放支持、弹幕功能、继承自定义任何布局。**
 **播放**      | **单例播放、多个同时播放、视频列表滑动自动播放、列表切换详情页面无缝播放。**
 **窗口**      | **小窗口、多窗体下（包括桌面）的小窗口播放。**
 **广告**      | **片头广告、跳过广告支持、中间插入广告功能。**
 **字幕**      | **支持通用外挂字幕 Overlay，SRT/WebVTT 可跨 IJK、Media3(EXOPlayer)、MediaPlayer 等内核使用；Media3 内嵌字幕可桥接到同一套 UI。[说明](doc/SUBTITLE_CN.md)。**
 **dash**    | **media3(exo2) 模式支持dash；Demo 支持 HLS master / DASH MPD 自适应清晰度轨道切换。**
 **stream**  | **支持元数据播放**
 **适配 16k**  | **ex_so 与 arm64/x64 适配 16K Page Size**
 **openssl** | **目前 ex_so 与 arm64/armv7a/x64 均使用 OpenSSL 3.5.10**
 **FFmpeg**  | **目前 ex_so 与 arm64/armv7a/x64（arm64-v8a / armeabi-v7a / x86_64）均使用 FFmpeg n6.1.7**
 **FFmpeg**  | **目前 ex_so 与 arm64/armv7a/x64（arm64-v8a / armeabi-v7a / x86_64）均支持 G711a(pcm_alaw)**
 **投屏**      | **可选 `gsyvideoplayer-cast` DLNA/UPnP 模块，基于 jUPnP 3.0.3；核心只保留协议无关的 `CastCapability` / `CastProvider` / `CastSession` SPI，不再默认引入 Jetty。[说明](doc/CAST_FEATURE_PLAN.md)。**
 **更多**      | **暂停前后台切换不黑屏；多 URL 清晰度切换；Exo HLS/DASH 自适应清晰度；无缝切换支持；完成后保留最后一帧 Demo；进度条 WebVTT 小窗口预览。**
 **自定义**     | **可自定义渲染层、自定义管理层、自定义播放层（控制层）、自定义缓存层。**
 **折叠屏** | **XML / Compose 的 FLAT、BOOK、TABLETOP 分屏与全屏 Demo，按 FoldingFeature 铰链信息布局。**

[![Maven Central Version](https://img.shields.io/maven-central/v/io.github.carguo/gsyvideoplayer)](https://central.sonatype.com/artifact/io.github.carguo/gsyvideoplayer)
[![](https://jitpack.io/v/CarGuo/GSYVideoPlayer.svg)](https://jitpack.io/#CarGuo/GSYVideoPlayer)
[![Github Actions](https://github.com/CarGuo/GSYVideoPlayer/workflows/CI/badge.svg)](https://github.com/CarGuo/GSYVideoPlayer/actions)

[]()
[![GitHub stars](https://img.shields.io/github/stars/CarGuo/GSYVideoPlayer.svg)](https://github.com/CarGuo/GSYVideoPlayer/stargazers)
[![GitHub forks](https://img.shields.io/github/forks/CarGuo/GSYVideoPlayer.svg)](https://github.com/CarGuo/GSYVideoPlayer/network)
[![GitHub issues](https://img.shields.io/github/issues/CarGuo/GSYVideoPlayer.svg)](https://github.com/CarGuo/GSYVideoPlayer/issues)
[![GitHub License](https://img.shields.io/badge/License-Apache_2.0-blue.svg)](https://github.com/CarGuo/GSYVideoPlayer/blob/master/LICENSE)

[]()
[![Star](https://gitcode.com/ZuoYueLiang/GSYVideoPlayer/star/badge.svg)](https://gitcode.com/ZuoYueLiang/GSYVideoPlayer/overview)
![](https://img.shields.io/github/v/release/androidx/media?label=media)

| 公众号     | 掘金                                                          | 知乎                                        | CSDN                                    | 简书
|---------|-------------------------------------------------------------|-------------------------------------------|-----------------------------------------|----------------------------------------------|
| GSYTech | [点我](https://juejin.im/user/582aca2ba22b9d006b59ae68/posts) | [点我](https://www.zhihu.com/people/carguo) | [点我](https://blog.csdn.net/ZuoYueLiang) | [点我](https://www.jianshu.com/u/6e613846e1ea)

![](http://img.cdn.guoshuyu.cn/WeChat-Code)

### [--------------Demo APK 下载地址---------------](https://github.com/CarGuo/GSYVideoPlayer/releases)

## 一、使用依赖

目前有三种托管方式：

- MavenCentral : 11.0.0 版本以后才有，所有基类包都发布托管在这里
- Github Package ： 9.1.0 版本开始才有， 但是 11.0.0 之前， GSYIjkJava 的基础依赖还是在托管在 jitpack
- Jitpack IO ：依然会发布，但是存在托管平台随机丢包


#### [--- 版本更新说明 --- ](doc/UPDATE_VERSION.md)。

#### [--- 近期播放能力说明 --- ](https://github.com/CarGuo/GSYVideoPlayer/blob/master/doc/RECENT_FEATURES.md)。

**v16.0.0** 引入播放会话、请求级缓存隔离和 Compose 输出移交，AAR 内置 R8 规则。升级前请核对 [IJK 初始化回调、请求头和 Google Cast 的迁移方式](doc/UPDATE_VERSION.md#v1600-2026-12-27)及[原生库清单](doc/IJK_FFMPEG6_NATIVE.md)。

**使用当前源码构建时**，可参考[短视频列表接入](doc/SHORT_VIDEO.md)，了解 v16.0.0 之后新增的队列控制器和 Media3 预加载。

### v16.0.0 的 ABI 与依赖选择

`gsyvideoplayer` 整包已包含 Java、Exo2 和 `ex_so`。分模块接入 IJK 时，选择 `ex_so` 或所需的独立 ABI 模块；同一 ABI 不要同时引入两套 so。

| 原生模块 | ABI | 本版原生库 |
| --- | --- | --- |
| `gsyvideoplayer-ex_so` | `arm64-v8a` / `armeabi-v7a` / `x86_64` | FFmpeg n6.1.7 + OpenSSL 3.5.10 |
| `gsyvideoplayer-arm64` | `arm64-v8a` | 与 `ex_so` 对应 ABI 相同 |
| `gsyvideoplayer-armv7a` | `armeabi-v7a` | 与 `ex_so` 对应 ABI 相同 |
| `gsyvideoplayer-x64` | `x86_64` | 与 `ex_so` 对应 ABI 相同 |
| `gsyvideoplayer-armv5` / `gsyvideoplayer-x86` | 旧 `armeabi` / `x86` | 历史库，未升级到 FFmpeg 6，仅旧架构项目按需使用 |

新版独立 ABI 模块与 `ex_so` 的格式/协议配置一致，不再按“普通版不支持 MPEG，扩展版才支持”选择。`compose`、`cast`、`aliplay` 仍按需添加；`cast` 要求 API 26，其余核心最低 API 23。编解码配置与构建见 [DECODERS.md](doc/DECODERS.md) 和 [BUILD_SO.md](doc/BUILD_SO.md)。

### 1、mavenCentral 引用(推荐)

由于 jitpack 不断丢包，目前已迁移至 MavenCentral，使用方式如下：

#### First 添加

```groovy
allprojects {
    repositories {
        ///...
        mavenCentral()
        maven { url "https://maven.aliyun.com/repository/public" }
    }
}
```

**你可以选择下面三种的其中一种，在module下的build.gradle添加。**

#### A、直接引入

```groovy
 //完整版引入

implementation 'io.github.carguo:gsyvideoplayer:16.0.0'


//是否需要AliPlayer模式
implementation 'io.github.carguo:gsyvideoplayer-aliplay:16.0.0'

//是否需要 DLNA/UPnP 投屏（可选，minSdk 26）
implementation 'io.github.carguo:gsyvideoplayer-cast:16.0.0'
```

#### B、添加java和你想要的so支持：

```groovy
 implementation 'io.github.carguo:gsyvideoplayer-java:16.0.0'

 //是否需要ExoPlayer模式
 implementation 'io.github.carguo:gsyvideoplayer-exo2:16.0.0'

 //可选直接依赖；exo2 已经通过 api 传递 RTMP 模块
 implementation 'io.github.carguo:gsyvideoplayer-rtmp:16.0.0'

 //可选 DLNA/UPnP 投屏实现（minSdk 26）；默认播放器不包含 Jetty
 implementation 'io.github.carguo:gsyvideoplayer-cast:16.0.0'

 //是否需要AliPlayer模式
 implementation 'io.github.carguo:gsyvideoplayer-aliplay:16.0.0'

 //选择需要的 ABI；不要再同时添加 ex_so
 implementation 'io.github.carguo:gsyvideoplayer-arm64:16.0.0'
 implementation 'io.github.carguo:gsyvideoplayer-armv7a:16.0.0'
 implementation 'io.github.carguo:gsyvideoplayer-x64:16.0.0'
```

#### C、分模块引入三 ABI 原生库

`ex_so` 一次提供三种升级后的 ABI，与 B 中独立模块的编解码能力一致。若只需部分 ABI，选择 B 以减少包体积。

```groovy
 implementation 'io.github.carguo:gsyvideoplayer-java:16.0.0'

 //是否需要ExoPlayer模式
 implementation 'io.github.carguo:gsyvideoplayer-exo2:16.0.0'

 //是否需要AliPlayer模式
 implementation 'io.github.carguo:gsyvideoplayer-aliplay:16.0.0'

 //三 ABI 的 IJK 原生库
 implementation 'io.github.carguo:gsyvideoplayer-ex_so:16.0.0'

```

#### D、Jetpack Compose 支持（可选）

`gsyvideoplayer-compose` 模块从 v13.1.0 开始随主版本发布。你可以像其它模块一样从 Maven Central / GitHub Packages 引用，也可以在本仓库内开发时继续使用 `implementation project(":gsyVideoPlayer-compose")` 直接引用源码模块。
>
> [源码构建与 R8](doc/R8_ANALYZER_REPORT.md) · [版本变更与验证](doc/DEVELOPMENT.md)

新增 `gsyvideoplayer-compose` 模块，在保留全部内核与 UI 能力的前提下，提供 Compose 接入：

- **Wrapper 模式**：一行 `GSYVideoPlayerView(setUp = { builder.build(it) })` 把 `StandardGSYVideoPlayer` 直接嵌入 Compose 屏，自动桥接 Lifecycle 与 release；新增可选 `setUpKey: Any?` 参数，仅当数据标识变化时才重跑 `setUp`（幂等）。
- **Native 模式**：`GSYComposeHostPlayer + GSYPlayerController` 暴露 `GSYPlayerSnapshot` 状态流，**外加** `events: SharedFlow<GSYPlayerEvent>` 一次性边沿事件（`Prepared` / `AutoComplete` / `Error`）。控制层可完全用 Compose 自绘，画面与多内核仍走原 GSY 渲染管线。旧的 `setOnError / setOnComplete / setOnPrepared` 仍可用，但已 `@Deprecated`，推荐迁移到 Flow。

```groovy
// Maven Central：
implementation 'io.github.carguo:gsyvideoplayer-compose:16.0.0'

// 本地源码开发：
implementation project(':gsyVideoPlayer-compose')
// 应用自行声明 Compose BOM，库以 implementation 引入。
```

参见 [Compose 使用说明](doc/COMPOSE_USE.md)和[测试场景](doc/COMPOSE_TEST_PLAYBOOK.md)。

### 2、GitHub Packages（可选）

公开版本优先使用上方 Maven Central 坐标。需要 GitHub Packages 时，只对该仓库的 com.shuyu 组配置读取权限。凭据由宿主环境提供，请勿写入源码或日志。

```groovy
repositories {
    maven {
        url = uri("https://maven.pkg.github.com/CarGuo/GSYVideoPlayer")
        content { includeGroup("com.shuyu") }
        credentials {
            username = providers.environmentVariable("GITHUB_ACTOR").get()
            password = providers.environmentVariable("GITHUB_TOKEN").get()
        }
    }
}
```

#### A、直接引入

```groovy
 //完整版引入
 implementation 'com.shuyu:gsyvideoplayer:16.0.0'


 //是否需要AliPlayer模式
 implementation 'com.shuyu:gsyvideoplayer-aliplay:16.0.0'

 //是否需要 DLNA/UPnP 投屏（可选，minSdk 26）
 implementation 'com.shuyu:gsyvideoplayer-cast:16.0.0'
```

#### B、添加java和你想要的so支持：

```groovy
 implementation 'com.shuyu:gsyvideoplayer-java:16.0.0'

 //是否需要ExoPlayer模式
 implementation 'com.shuyu:gsyvideoplayer-exo2:16.0.0'

 //可选直接依赖；exo2 已经通过 api 传递 RTMP 模块
 implementation 'com.shuyu:gsyvideoplayer-rtmp:16.0.0'

 //可选 DLNA/UPnP 投屏实现（minSdk 26）；默认播放器不包含 Jetty
 implementation 'com.shuyu:gsyvideoplayer-cast:16.0.0'

 //是否需要AliPlayer模式
 implementation 'com.shuyu:gsyvideoplayer-aliplay:16.0.0'

 //选择需要的 ABI；不要再同时添加 ex_so
 implementation 'com.shuyu:gsyvideoplayer-armv7a:16.0.0'
 implementation 'com.shuyu:gsyvideoplayer-arm64:16.0.0'
 implementation 'com.shuyu:gsyvideoplayer-x64:16.0.0'
```

#### C、分模块引入三 ABI 原生库

`ex_so` 一次提供三种升级后的 ABI，与 B 中独立模块的编解码能力一致。若只需部分 ABI，选择 B 以减少包体积。

```groovy
 implementation 'com.shuyu:gsyvideoplayer-java:16.0.0'

 //是否需要ExoPlayer模式
 implementation 'com.shuyu:gsyvideoplayer-exo2:16.0.0'


 //是否需要AliPlayer模式
 implementation 'com.shuyu:gsyvideoplayer-aliplay:16.0.0'

 //三 ABI 的 IJK 原生库
 implementation 'com.shuyu:gsyvideoplayer-ex_so:16.0.0'

```

#### D、Jetpack Compose 支持（可选）

```groovy
 implementation 'com.shuyu:gsyvideoplayer-compose:16.0.0'
```

### 3、Jitpack 引入方法（会继续发布，但不是很推荐）

历史包可能会出现随机丢包，而且还不好补充，可见 [#4144](https://github.com/CarGuo/GSYVideoPlayer/issues/4144)：

#### First、在project下的build.gradle添加

```groovy
allprojects {
    repositories {
		//...
        maven { url 'https://jitpack.io' }
        maven { url "https://maven.aliyun.com/repository/public" }
        mavenCentral()
    }
}
```

**你可以选择下面三种的其中一种，在module下的build.gradle添加。**

#### A、直接引入

```groovy
 //完整版引入

 implementation 'com.github.CarGuo.GSYVideoPlayer:gsyvideoplayer:v16.0.0'


 //是否需要AliPlayer模式
 implementation 'com.github.CarGuo.GSYVideoPlayer:gsyvideoplayer-aliplay:v16.0.0'

 //是否需要 DLNA/UPnP 投屏（可选，minSdk 26）
 implementation 'com.github.CarGuo.GSYVideoPlayer:gsyvideoplayer-cast:v16.0.0'
```

#### B、添加java和你想要的so支持：

```groovy
 implementation 'com.github.CarGuo.GSYVideoPlayer:gsyvideoplayer-java:v16.0.0'

 //是否需要ExoPlayer模式
 implementation 'com.github.CarGuo.GSYVideoPlayer:gsyvideoplayer-exo2:v16.0.0'

 //可选 DLNA/UPnP 投屏实现（minSdk 26）
 implementation 'com.github.CarGuo.GSYVideoPlayer:gsyvideoplayer-cast:v16.0.0'

 //是否需要AliPlayer模式
 implementation 'com.github.CarGuo.GSYVideoPlayer:gsyvideoplayer-aliplay:v16.0.0'

 //选择需要的 ABI；不要再同时添加 ex_so
 implementation 'com.github.CarGuo.GSYVideoPlayer:gsyvideoplayer-arm64:v16.0.0'
 implementation 'com.github.CarGuo.GSYVideoPlayer:gsyvideoplayer-armv7a:v16.0.0'
 implementation 'com.github.CarGuo.GSYVideoPlayer:gsyvideoplayer-x64:v16.0.0'
```

#### C、分模块引入三 ABI 原生库

`ex_so` 一次提供三种升级后的 ABI，与 B 中独立模块的编解码能力一致。若只需部分 ABI，选择 B 以减少包体积。

```groovy
 implementation 'com.github.CarGuo.GSYVideoPlayer:gsyvideoplayer-java:v16.0.0'

 //是否需要ExoPlayer模式
 implementation 'com.github.CarGuo.GSYVideoPlayer:gsyvideoplayer-exo2:v16.0.0'

 //是否需要AliPlayer模式
 implementation 'com.github.CarGuo.GSYVideoPlayer:gsyvideoplayer-aliplay:v16.0.0'

 //三 ABI 的 IJK 原生库
 implementation 'com.github.CarGuo.GSYVideoPlayer:gsyvideoplayer-ex_so:v16.0.0'

```

----------------------------------------------------------

#### 代码中的全局切换支持（更多请参看下方文档和demo）

传统 View 和 Compose Host 在准备播放时读取默认内核和缓存配置。下面选用 Media3。需要边播边存时，再为对应媒体开启 `setCacheWithPlay(true)`。单独设置某个管理器和 HLS 直播的注意事项见[接入指南](doc/USE.md)。

```java
// Media3 点播。若要调整播放缓存上限，在首次打开缓存前设置，默认 512 MiB。
// ExoSourceManager.setCacheMaxSize(1024L * 1024L * 1024L);
PlayerFactory.setPlayManager(Exo2PlayerManager.class);
CacheFactory.setCacheManager(ExoPlayerCacheManager.class);

// 改用下列任一内核时，替换上面两行。默认代理缓存适用于 HTTP(S) 渐进式文件。
// PlayerFactory.setPlayManager(IjkPlayerManager.class); // 默认
// PlayerFactory.setPlayManager(SystemPlayerManager.class);
// PlayerFactory.setPlayManager(AliPlayerManager.class); // 可选模块
// CacheFactory.setCacheManager(ProxyCacheManager.class);

// 显示比例任选一种。全屏裁剪或拉伸时，建议用 FrameLayout 作为 surface_container。
GSYVideoType.setShowType(GSYVideoType.SCREEN_TYPE_DEFAULT);
// GSYVideoType.setShowType(GSYVideoType.SCREEN_TYPE_16_9);
// GSYVideoType.setShowType(GSYVideoType.SCREEN_TYPE_4_3);
// GSYVideoType.setShowType(GSYVideoType.SCREEN_TYPE_FULL);  // 裁剪
// GSYVideoType.setShowType(GSYVideoType.SCREEN_MATCH_FULL); // 拉伸

// 自定义比例时同时设置宽高比和显示模式。
// GSYVideoType.setScreenScaleRatio(16f / 9f);
// GSYVideoType.setShowType(GSYVideoType.SCREEN_TYPE_CUSTOM);


//切换绘制模式
GSYVideoType.setRenderType(GSYVideoType.SURFACE);
GSYVideoType.setRenderType(GSYVideoType.GLSURFACE);
GSYVideoType.setRenderType(GSYVideoType.TEXTURE);


//ijk关闭log
IjkPlayerManager.setLogLevel(IjkMediaPlayer.IJK_LOG_SILENT);


//exoplayer自定义MediaSource
ExoSourceManager.setExoMediaSourceInterceptListener(new ExoMediaSourceInterceptListener() {
    @Override
    public MediaSource getMediaSource(String dataSource, boolean preview, boolean cacheEnable,
                                      boolean isLooping, File cacheDir) {
        // 返回自定义 MediaSource 时需自行处理缓存。返回 null 使用内置路由。
        return null;
    }

    @Override
    public DataSource.Factory getHttpDataSourceFactory(String userAgent, TransferListener listener,
            int connectTimeoutMillis, int readTimeoutMillis, Map<String, String> headers,
            boolean allowCrossProtocolRedirects) {
        return null;
    }

    @Override
    public DataSink.Factory cacheWriteDataSinkFactory(String cachePath, String url) {
        return null;
    }
});

```

### [--- 更多依赖方式请点击 - ](doc/DEPENDENCIES.md)

## 二、其他推荐

###     * 我所在的技术社区：[掘金](https://juejin.cn/user/817692379985752/posts)

###     * QQ群，有兴趣的欢迎（平时吹水吐槽多，因为人数饱和，就是日常瞎扯，没人解决问题的）：~~

174815284~~ ，新群：992451658 。

###     * [Flutter Github客户端](https://github.com/CarGuo/gsy_github_app_flutter) 、[Compose  Github客户端](https://github.com/CarGuo/GSYGithubAppCompose) 、[React Native Github客户端](https://github.com/CarGuo/GSYGithubAPP) 、 [Weex Github客户端](https://github.com/CarGuo/GSYGithubAPPWeex) 、 [原生 Kotlin Github客户端](https://github.com/CarGuo/GSYGithubAPPKotlin)

###     * [RxFFmpeg Android 的音视频编辑工具](https://github.com/microshow/RxFFmpeg)

###     * [oarplayer Rtmp播放器,基于MediaCodec与srs-librtmp,不依赖ffmpeg](https://github.com/qingkouwei/oarplayer)

###     * 鸿蒙版本[openharmony-tpc/GSYVideoPlayer](https://gitcode.com/openharmony-tpc/openharmony_tpc_samples/tree/master/GSYVideoPlayer)

## 三、文档Wiki

 文档            | 传送门
---------------|----------------------------------------------------------------------------------------------------------------------------------------------------
 **使用说明**      | ***[--- 简单使用，快速上手文档](doc/USE.md)***
 **建议阅读**      | ***[--- 移动开发者必知的音视频基础知识1](https://juejin.cn/post/7057132141875822622)、[--- 移动开发者必知的音视频基础知识2](https://mp.weixin.qq.com/s/HjSdmAsHuvixCH_EWdvk3Q)***
 **播放架构** | [架构与扩展点](doc/GSYVIDEO_PLAYER_PROJECT_INFO.md)
 **接口文档** | [Wiki 首页](https://github.com/CarGuo/GSYVideoPlayer/wiki) · [首次播放](https://github.com/CarGuo/GSYVideoPlayer/wiki/Start) · [从 v15 升级](https://github.com/CarGuo/GSYVideoPlayer/wiki/Migration) · [示例与源码](https://github.com/CarGuo/GSYVideoPlayer/wiki/Examples)
 **问题集锦入口**    | ***[--- 问题集锦 - 入口（大部分你遇到的问题都在这里解决） ](doc/QUESTION.md)***
 编码格式          | **[--- IJK so文件配置格式说明](https://github.com/CarGuo/GSYVideoPlayer/blob/master/doc/DECODERS.md)**
 编译自定义SO       | **[--- IJKPlayer编译自定义SO - 入口](doc/BUILD_SO.md)**
 版本更新说明        | **[--- 版本更新说明 - 入口](doc/UPDATE_VERSION.md)**
 compileSdk 太高 | --- **[#3514](https://github.com/CarGuo/GSYVideoPlayer/issues/3514)**

<a id="player-architecture"></a>

### 播放架构与模块结构

[架构详解](doc/GSYVIDEO_PLAYER_PROJECT_INFO.md) · [短视频列表接入](doc/SHORT_VIDEO.md) · [运行效果](#player-gallery) · [Code Wiki](https://codewiki.google/github.com/carguo/gsyvideoplayer)

**以下是 v16.0.0 之后仍在开发的源码。** 已发布的 `16.0.0` 支持播放会话。下文的队列控制器、Media3 原生短视频引擎和缓存分流改动需要使用当前源码构建。

#### 两种播放入口

现有 View 和 Compose 页面继续使用原来的控件和管理器。短视频页面可以把 `PlaybackItem` 列表和一个 `PlaybackEngine` 交给 `PlaybackController`，由它协调当前播放项、前后台状态、音频焦点和画面输出。

[![PlaybackController 可接入原有播放管理器或 Media3 原生短视频引擎，现有控件仍走管理器路径](./img/readme/StructureChart2-zh.svg)](./img/readme/StructureChart2-zh.svg)

#### 复用原有内核或直接接入 Media3

`ManagerPlaybackEngine` 持有独立管理器，可接入 IJK、系统 MediaPlayer、Exo2 或阿里云播放器。`Media3FeedBackend` 直接使用 ExoPlayer，并实现 `PreloadingEngine`。调用 `supportsPreload()` 可判断当前引擎是否支持预加载。

[![ManagerPlaybackEngine 适配四种 IPlayerManager 实现，Media3FeedBackend 直接实现 PreloadingEngine](./img/readme/p2-zh.svg)](./img/readme/p2-zh.svg)

#### 从 A 显示首帧到 B 开始播放

点播列表通过 `setPreloadDurationMs()` 开启预加载。视频 A 就绪并显示首帧后，Media3 可以预加载一条相邻视频。滑到同一个候选项 B 时，播放器可以复用已准备的媒体源。直播请保持预加载关闭。

[![A 显示首帧后，Media3 预加载 B，选中 B 时同一个 ExoPlayer 接管候选媒体源](./img/readme/session-zh.svg)](./img/readme/session-zh.svg)

#### 播放缓存与离线下载

`cacheWithPlay` 用于边播边存。内置 Media3 数据源在线播放 HLS 时，清单和密钥直接回源，媒体分片可以进入播放缓存。未完成的下载不会覆盖播放缓存中的数据。

[![HTTP 代理独立存储，Media3 在线清单和密钥直接回源，媒体分片走播放缓存，完整下载可离线读取](./img/readme/p4-zh.svg)](./img/readme/p4-zh.svg)

**已发布的 v16.0.0** 仍可能读到过期清单。使用该版本的 Media3 播放 HLS 直播时，建议关闭该源的播放缓存。

#### 控件回调与播放会话

管理器每接受一次 `prepare()`，就创建一个 `PlaybackSession`。通过 `PlaybackSnapshot` 可区分解码重试、画面输出变化、定位与重播。当前源码由 `LegacyPlayerBinding` 初始化原有播放器插件并绑定回调。

[![GSYVideoView 经桥接接口发出命令，GSYVideoBaseManager 持有播放会话并向当前监听器分发事件](./img/readme/classes-zh.svg)](./img/readme/classes-zh.svg)

#### 全屏切换与画面移交

图中全屏控件绑定新的 Surface，`sessionId` 与 `attemptId` 保持不变，`outputId` 更新。

[![全屏控件接管回调并绑定新 Surface，沿用原播放器和播放会话](./img/readme/StructureChart3-zh.svg)](./img/readme/StructureChart3-zh.svg)

#### 控件继承与 Compose 宿主

[![从 FrameLayout 到标准控件，NormalGSYVideoPlayer 与 GSYComposeHostPlayer 均继承 StandardGSYVideoPlayer](./img/readme/views-zh.svg)](./img/readme/views-zh.svg)

#### Gradle 工程与发布产物

[![演示工程生成 APK，Java 模块提供管理器适配器，Exo2 模块提供 Media3 原生引擎](./img/readme/project-zh.svg)](./img/readme/project-zh.svg)

#### Maven 模块依赖与 ABI 选择

[![整包依赖 Java、Exo2 和原生库，Java 与 Exo2 共享基础模块的播放接口](./img/readme/p1-zh.svg)](./img/readme/p1-zh.svg)

<a id="player-gallery"></a>

## 四、运行效果

以下动图使用 v16.0.0 控件在 Android 真机上录制。演示页使用转码后的项目样片、本地弹幕和缩略图。点击可查看 GIF 或原图。

### 1. 镜像、旋转与画面比例

[![播放中切换镜像、旋转和显示比例](https://cdn.jsdelivr.net/gh/CarGuo/GSYVideoPlayer@f57edbbcead70d3c62a51e6ef48a9368a4bba272/img/readme/v16-11.webp)](./img/11.gif)

### 2. 列表切换、全屏与小窗

[列表切换](./img/22.gif) · [全屏切换](./img/33.gif) · [小窗播放](./img/44.gif)

<p>
<a href="./img/22.gif"><img src="https://cdn.jsdelivr.net/gh/CarGuo/GSYVideoPlayer@f57edbbcead70d3c62a51e6ef48a9368a4bba272/img/readme/v16-22.webp" alt="滚动列表并切换视频" width="242"></a>
<a href="./img/33.gif"><img src="https://cdn.jsdelivr.net/gh/CarGuo/GSYVideoPlayer@0c52877d6df1e77fca0eb32f8d65213d390cf7ee/img/readme/v16-33.webp" alt="进入全屏再回到原列表" width="242"></a>
<a href="./img/44.gif"><img src="https://cdn.jsdelivr.net/gh/CarGuo/GSYVideoPlayer@0c52877d6df1e77fca0eb32f8d65213d390cf7ee/img/readme/v16-44.webp" alt="滚动时切入小窗并返回原位置" width="242"></a>
</p>

### 3. 弹幕

[![滚动弹幕](https://cdn.jsdelivr.net/gh/CarGuo/GSYVideoPlayer@0c52877d6df1e77fca0eb32f8d65213d390cf7ee/img/readme/v16-55.webp)](./img/55.gif)

### 4. GL 滤镜

[![在原色、黑白、棕褐色和双色滤镜之间切换](https://cdn.jsdelivr.net/gh/CarGuo/GSYVideoPlayer@0c52877d6df1e77fca0eb32f8d65213d390cf7ee/img/readme/v16-09.webp)](./img/09.gif)

### 5. 模糊背景填充

<a href="./img/99.png"><img src="https://cdn.jsdelivr.net/gh/CarGuo/GSYVideoPlayer@f57edbbcead70d3c62a51e6ef48a9368a4bba272/img/readme/v16-99.webp" alt="竖屏视频居中，两侧填充模糊背景" width="480"></a>

### 6. 拖动进度条预览

[![拖动进度条查看对应时间的缩略图](https://cdn.jsdelivr.net/gh/CarGuo/GSYVideoPlayer@0c52877d6df1e77fca0eb32f8d65213d390cf7ee/img/readme/v16-07.webp)](./img/07.gif)

当前 demo 使用 WebVTT 缩略图轨道实现预览，不再对原视频做客户端批量抽帧。VTT 可以指向独立图片，也可以指向雪碧图坐标，例如：

```text
WEBVTT

00:00:00.000 --> 00:00:01.000
160p-00001.jpg#xywh=0,0,284,160
```

库层提供了 `GSYVideoPreviewVttParser`、`GSYVideoPreviewProvider`、`GSYVideoPreviewFrame`，业务层只需要把 VTT 解析成 provider，再按拖动进度取出对应图片和裁剪区域。可参考 [PreViewGSYVideoPlayer](./app/src/main/java/com/example/gsyvideoplayer/video/PreViewGSYVideoPlayer.java#L204) 的 `setPreviewVttUrl(String)` 方法。

<a id="original-demos"></a>

### 原版演示

保留早期 Demo 的界面与动画。点击预览可查看原始录屏或截图。

**镜像播放 · 列表小窗 · 列表转详情 · 横竖屏切换 · 弹幕**

<p>
<a href="https://github.com/CarGuo/GSYVideoPlayer/blob/v16.0.0/img/11.gif"><img src="https://cdn.jsdelivr.net/gh/CarGuo/GSYVideoPlayer@f57edbbcead70d3c62a51e6ef48a9368a4bba272/img/readme/original-11.webp" alt="原版播放与镜像" width="144"></a>
<a href="https://github.com/CarGuo/GSYVideoPlayer/blob/v16.0.0/img/22.gif"><img src="https://cdn.jsdelivr.net/gh/CarGuo/GSYVideoPlayer@f57edbbcead70d3c62a51e6ef48a9368a4bba272/img/readme/original-22.webp" alt="原版列表与小窗播放" width="144"></a>
<a href="https://github.com/CarGuo/GSYVideoPlayer/blob/v16.0.0/img/33.gif"><img src="https://cdn.jsdelivr.net/gh/CarGuo/GSYVideoPlayer@f57edbbcead70d3c62a51e6ef48a9368a4bba272/img/readme/original-33.webp" alt="原版列表转详情动画" width="144"></a>
<a href="https://github.com/CarGuo/GSYVideoPlayer/blob/v16.0.0/img/44.gif"><img src="https://cdn.jsdelivr.net/gh/CarGuo/GSYVideoPlayer@f57edbbcead70d3c62a51e6ef48a9368a4bba272/img/readme/original-44.webp" alt="原版横竖屏切换" width="144"></a>
<a href="https://github.com/CarGuo/GSYVideoPlayer/blob/v16.0.0/img/55.gif"><img src="https://cdn.jsdelivr.net/gh/CarGuo/GSYVideoPlayer@f57edbbcead70d3c62a51e6ef48a9368a4bba272/img/readme/original-55.webp" alt="原版弹幕" width="144"></a>
</p>

**GL 特效 · 模糊背景 · 进度预览**

<p>
<a href="https://github.com/CarGuo/GSYVideoPlayer/blob/v16.0.0/img/09.gif"><img src="https://cdn.jsdelivr.net/gh/CarGuo/GSYVideoPlayer@f57edbbcead70d3c62a51e6ef48a9368a4bba272/img/readme/original-09.webp" alt="原版 GL 特效" width="242"></a>
<a href="https://github.com/CarGuo/GSYVideoPlayer/blob/v16.0.0/img/99.png"><img src="https://cdn.jsdelivr.net/gh/CarGuo/GSYVideoPlayer@f57edbbcead70d3c62a51e6ef48a9368a4bba272/img/readme/original-99.webp" alt="原版模糊背景" width="242"></a>
<a href="https://github.com/CarGuo/GSYVideoPlayer/blob/v16.0.0/img/07.gif"><img src="https://cdn.jsdelivr.net/gh/CarGuo/GSYVideoPlayer@f57edbbcead70d3c62a51e6ef48a9368a4bba272/img/readme/original-07.webp" alt="原版进度预览" width="242"></a>
</p>

## 五、近期版本

### v16.0.0 (2026-12-27)

- Compose 的 `setSeekOnStart` 只对一次起播生效。Builder 显式指定的参数覆盖控制器的对应设置，未指定的参数沿用控制器设置。
- 阿里云播放器的 `getNetSpeed()` 统一返回每秒字节数（B/s）。IJK 修复了读取已声明长度的 `content://` 管道时因无法定位而失败的问题。
- 成套更新 [IJK 三个原生库](doc/IJK_FFMPEG6_NATIVE.md)。沿用 FFmpeg n6.1.7 与 OpenSSL 3.5.10，修复循环等待过长、HTTP 断流误重播与 SoundTouch 整数溢出。
- 完成基于 `v15.0.0` 的会话级重构（`PlaybackSession`、`PlaybackSnapshot`、`setPlaybackFactories`、自定义 Looper `-193` 释放回执、相对音量与焦点衰减策略）。
- 隔离代理/播放/下载缓存目录（`gsy-proxy-v2`、`exo-v2`、`gsy-download-v2`），强化 ETag/Range/分块校验、严格离线 MP4 导出验证与 64 MiB GIF 暂存预算回滚。
- `gsyvideoplayer-exo2` 仅在运行时引入 `media3-cast`，保留原版 Cast Framework 22.1.0。直接调用 Google Cast API 的宿主要显式声明对应 SDK。详见[宿主编译矩阵](doc/COMPOSE_USE.md#宿主编译矩阵)和[开发记录](doc/DEVELOPMENT.md)。

### v15.0.0 (2026-12-16)

- **IJK** 的 arm64-v8a、armeabi-v7a 和 x86_64 升级到 FFmpeg n6.1.7 与 OpenSSL 3.5.10。请成套更新 player、SDL 和 FFmpeg。
- 保留 RTSP 建连阶段的重定向处理，修复 AudioTrack 重开时因大缓冲导致的无声，以及小幅时间戳抖动引发的 SoundTouch 反复刷新。
- 无后缀 HLS 播放列表请返回 `application/vnd.apple.mpegurl`。带旋转信息的 MP4/MOV 请保持 `find_stream_info=1`。详见 [15.0.0 迁移说明](doc/UPDATE_VERSION.md#v1500-2026-12-16)。

[完整版本历史](doc/UPDATE_VERSION.md)

## 六、关于Issues

```
提问题前可先查阅上方文档和说明，请在Demo中复现问题。

问题说明：

1、说明那个Demo中哪个页面。
2、问题显现和重现步骤。
3、补充问题的视频流url，截图。
4、补充问题的机型，android版本。
```

## 七、混淆

[R8 full mode、反射与 JNI](doc/R8_ANALYZER_REPORT.md) · [架构与维护入口](doc/ARCHITECTURE.md)

## 温馨提示

#### [如果克隆太慢，可尝试从码云地址下载](https://gitee.com/CarGuo/GSYVideoPlayer)

```
关于自定义和出现问题的请先看问题集锦、demo、issue。

多了解一些音视频的基础常识，对容器，音视频编码，ffmpeg先做一些了解，以及mediacodec等的不同。
尽量少出现为什么别的能播的问题哟。

播放器的可自定义还是挺高的，定制请参考demo，多看源码。现在的功能有些多，demo也在不断的更新。

一些新功能和项目结构也在不断的调整。

欢迎提出问题，谢谢。

```

## 依赖大小参考

以下数据来自 Maven Central 发布的 `16.0.0` 原生库。AAR 列为下载文件大小，`.so` 列为包内所有原生库解压后的大小之和。最终安装包大小还取决于 ABI 筛选、拆包和压缩方式。

| 模块 | ABI | AAR (MiB) | 解压后 `.so` (MiB) |
| --- | --- | ---: | ---: |
| `gsyvideoplayer-arm64` | arm64-v8a | 5.98 | 14.77 |
| `gsyvideoplayer-armv7a` | armeabi-v7a | 5.12 | 11.14 |
| `gsyvideoplayer-x64` | x86_64 | 6.22 | 17.90 |
| `gsyvideoplayer-ex_so` | arm64-v8a, armeabi-v7a, x86_64 | 17.31 | 43.80 |

## Star History Chart

[![Star History Chart](https://api.star-history.com/svg?repos=CarGuo/GSYVideoPlayer&type=Date)](https://star-history.com/#CarGuo/GSYVideoPlayer&Date)

## 温馨提示

开源项目主要提供交流学习，并不提供技术支持，也不接商务合作，纯公益兴趣开源

## License

```
请参看IJKPlayer和AndroidVideoCache相关协议。
项目最开始是从jiecao过来的，改着改着直接重构了。
偶尔有一变量和方法名可能还有点jiaozi的影子，但是基本是一个新项目。
```

