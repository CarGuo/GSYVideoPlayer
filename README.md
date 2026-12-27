[![GSYVideoPlayer](https://cdn.jsdelivr.net/gh/CarGuo/GSYVideoPlayer@f57edbbcead70d3c62a51e6ef48a9368a4bba272/img/readme/logo.webp)](./img/home_logo.png)

**[中文文档](README_CN.md)** · [Demos](#player-gallery) · [Architecture](#player-architecture) · [Original demos](#original-demos) · [English Wiki](https://github.com/CarGuo/GSYVideoPlayer/wiki/Home-EN) · [中文 Wiki](https://github.com/CarGuo/GSYVideoPlayer/wiki)

## Supports [IJKPlayer](https://github.com/CarGuo/ijkplayer), [Media3(EXOPlayer2)](https://github.com/androidx/media), MediaPlayer, AliPlayer, implementing a multi-functional video player. (Please read the following instructions carefully, most questions can be answered below).

## * HarmonyOS version [openharmony-tpc/GSYVideoPlayer](https://gitcode.com/openharmony-tpc/openharmony_tpc_samples/tree/master/GSYVideoPlayer)

> ## If cloning is too slow or images are not visible, you can try to synchronize from the following addresses
> - **GitCode** https://gitcode.com/ZuoYueLiang/GSYVideoPlayer
> - **Gitee**：https://gitee.com/CarGuo/GSYVideoPlayer

 Type          | Function
-------------|-------------------------------------------------------------------------------------------------------------------------------------------------
 **Cache**      | **Play while caching, using [AndroidVideoCache](https://github.com/danikula/AndroidVideoCache); Media3(ExoPlayer) uses SimpleCache.**
 **Protocols**      | **h263\4\5, Https, concat, rtsp, hls, rtmp, crypto, mpeg, etc. [ (ijk mode format support) ](https://github.com/CarGuo/GSYVideoPlayer/blob/master/doc/DECODERS_EN.md)**
 **Filters**      | **Basic filters, watermarks, multi-screen playback, multi-pass Gaussian/pyramid blur, Bloom, LUT grading, beauty, Glitch, CRT and analog-TV interference. [Details](doc/RECENT_FEATURES_EN.md).**
 **Frame images**      | **Video first frame, video frame screenshots, composed player screenshots including UI, and video to gif function.**
 **Playback**      | **List playback, continuous list playback, gravity rotation and manual rotation, video's own rotation attribute, fast and slow playback, network video loading speed.**
 **Screen**      | **Adjust display ratio: default, 16:9, 4:3, fill; rotate screen angle during playback (0,90,180,270); mirror rotation.**
 **Kernel**      | **IJKPlayer, Media3(EXOPlayer), MediaPlayer, AliPlayer switching, custom kernel**
 **Layout**      | **Full screen and non-full screen two sets of layout switching, pure playback support without any operation controls, barrage function, inherited custom any layout.**
 **Playback**      | **Singleton playback, multiple simultaneous playback, video list sliding automatic playback, seamless playback of list switching detail pages.**
 **Window**      | **Small window, small window playback in multiple windows (including desktop).**
 **Ads**      | **Opening ads, skip ad support, interstitial ad function.**
 **Subtitles**      | **Unified external subtitle overlay supports SRT/WebVTT across IJK, Media3(EXOPlayer), and MediaPlayer; Media3 embedded cues can bridge to the same UI.**
 **Dash**    | **Media3(exo2) mode supports dash; the demo supports HLS master / DASH MPD adaptive quality track switching.**
 **Stream**  | **Supports metadata playback**
 **Adapt 16k**  | **ex_so and arm64/x64 adapt to 16K Page Size**
 **openssl** | **Currently ex_so and arm64/armv7a/x64 all use OpenSSL 3.5.10**
 **FFmpeg**  | **Currently ex_so and arm64/armv7a/x64 (arm64-v8a / armeabi-v7a / x86_64) all use FFmpeg n6.1.7**
 **FFmpeg**  | **Currently ex_so and arm64/armv7a/x64 (arm64-v8a / armeabi-v7a / x86_64) all support G711a(pcm_alaw)**
 **Cast**      | **Optional `gsyvideoplayer-cast` DLNA/UPnP module built on jUPnP 3.0.3; the core keeps only the protocol-neutral `CastCapability` / `CastProvider` / `CastSession` SPI and does not pull Jetty. [Details](doc/CAST_FEATURE_PLAN.md).**
 **More**      | **No black screen when pausing front and back switching; multi-URL quality switching; Exo HLS/DASH adaptive quality; seamless switching support; keep-last-frame demo; WebVTT progress bar preview.**
 **Customization**     | **Customizable rendering layer, custom management layer, custom playback layer (control layer), custom cache layer.**
 **Foldables** | **XML / Compose FLAT, BOOK and TABLETOP split/fullscreen demos using FoldingFeature hinge information.**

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

| Official Account | Juejin                                                          | Zhihu                                        | CSDN                                    | Jianshu
|---------|-------------------------------------------------------------|-------------------------------------------|-----------------------------------------|----------------------------------------------|
| GSYTech | [Click me](https://juejin.im/user/582aca2ba22b9d006b59ae68/posts) | [Click me](https://www.zhihu.com/people/carguo) | [Click me](https://blog.csdn.net/ZuoYueLiang) | [Click me](https://www.jianshu.com/u/6e613846e1ea)

![](http://img.cdn.guoshuyu.cn/WeChat-Code)

### [--------------Demo APK Download Address---------------](https://github.com/CarGuo/GSYVideoPlayer/releases)

## I. Using Dependencies

There are currently three hosting methods:

- MavenCentral: Available after version 11.0.0, all base class packages are published and hosted here.
- Github Package: Available from version 9.1.0, but before version 11.0.0, the basic dependencies of GSYIjkJava are still hosted on jitpack.
- Jitpack IO: Will continue to be released, but there is a random loss of packages on the hosting platform.


#### [--- Version Update Instructions --- ](doc/UPDATE_VERSION_EN.md).

#### [--- Recent Playback Features --- ](https://github.com/CarGuo/GSYVideoPlayer/blob/master/doc/RECENT_FEATURES_EN.md).

**v16.0.0** introduces playback sessions, request-scoped caches, Compose output handoff and bundled R8 rules. Review the [IJK callback, headers and Google Cast migration guide](doc/UPDATE_VERSION_EN.md#v1600-2026-12-27) and [native manifest](doc/IJK_FFMPEG6_NATIVE.md) before upgrading.

**Building from the current source?** See the [short video feed guide](doc/SHORT_VIDEO_EN.md) for the queue controller and Media3 preloading added after v16.0.0.

### ABI and dependency selection in v16.0.0

The `gsyvideoplayer` aggregate already includes Java, Exo2 and `ex_so`. For modular IJK setup, choose `ex_so` or the required standalone ABI modules; do not include two native sets for the same ABI.

| Native artifact | ABI | Native libraries in this release |
| --- | --- | --- |
| `gsyvideoplayer-ex_so` | `arm64-v8a` / `armeabi-v7a` / `x86_64` | FFmpeg n6.1.7 + OpenSSL 3.5.10 |
| `gsyvideoplayer-arm64` | `arm64-v8a` | Identical to the matching `ex_so` tuple |
| `gsyvideoplayer-armv7a` | `armeabi-v7a` | Identical to the matching `ex_so` tuple |
| `gsyvideoplayer-x64` | `x86_64` | Identical to the matching `ex_so` tuple |
| `gsyvideoplayer-armv5` / `gsyvideoplayer-x86` | Legacy `armeabi` / `x86` | Historical libraries, not upgraded to FFmpeg 6; explicit legacy use only |

Migrated standalone modules and `ex_so` share codec/protocol configuration. Choose by ABI and package size, rather than the former standard/extended MPEG distinction. Add `compose`, `cast` and `aliplay` only as needed; `cast` requires API 26, while the core requires API 23. See [DECODERS_EN.md](doc/DECODERS_EN.md) and [BUILD_SO_EN.md](doc/BUILD_SO_EN.md).

### 1. MavenCentral Reference (Recommended)

Since jitpack keeps losing packages, it has been migrated to MavenCentral. The usage is as follows:

#### First Add

```groovy
allprojects {
    repositories {
        ///...
        mavenCentral()
        maven { url "https://maven.aliyun.com/repository/public" }
    }
}
```

**You can choose one of the following three and add it to the build.gradle under the module.**

#### A. Direct Introduction

```groovy
 //Complete version introduction

implementation 'io.github.carguo:gsyvideoplayer:16.0.0'


//Whether AliPlayer mode is needed
implementation 'io.github.carguo:gsyvideoplayer-aliplay:16.0.0'

//Whether DLNA/UPnP casting is needed (optional, minSdk 26)
implementation 'io.github.carguo:gsyvideoplayer-cast:16.0.0'
```

#### B. Add java and the so support you want:

```groovy
 implementation 'io.github.carguo:gsyvideoplayer-java:16.0.0'

 //Whether ExoPlayer mode is needed
 implementation 'io.github.carguo:gsyvideoplayer-exo2:16.0.0'

 //Optional direct RTMP module; exo2 already exposes it transitively
 implementation 'io.github.carguo:gsyvideoplayer-rtmp:16.0.0'

 //Optional DLNA/UPnP cast implementation (minSdk 26); the default player does not include Jetty
 implementation 'io.github.carguo:gsyvideoplayer-cast:16.0.0'

 //Whether AliPlayer mode is needed
 implementation 'io.github.carguo:gsyvideoplayer-aliplay:16.0.0'

 //Select required ABIs; do not also add ex_so
 implementation 'io.github.carguo:gsyvideoplayer-arm64:16.0.0'
 implementation 'io.github.carguo:gsyvideoplayer-armv7a:16.0.0'
 implementation 'io.github.carguo:gsyvideoplayer-x64:16.0.0'
```

#### C. Modular setup with all three migrated ABIs

`ex_so` bundles all three migrated ABIs with the same codec configuration as the standalone modules in B. Select B when only a subset of ABIs is needed.

```groovy
 implementation 'io.github.carguo:gsyvideoplayer-java:16.0.0'

 //Whether ExoPlayer mode is needed
 implementation 'io.github.carguo:gsyvideoplayer-exo2:16.0.0'

 //Whether AliPlayer mode is needed
 implementation 'io.github.carguo:gsyvideoplayer-aliplay:16.0.0'

 //IJK native libraries for the three migrated ABIs
 implementation 'io.github.carguo:gsyvideoplayer-ex_so:16.0.0'

```

#### D. Jetpack Compose Support (Optional)

The `gsyvideoplayer-compose` module is published with v13.1.0. It can be consumed from Maven Central / GitHub Packages like the other modules, or by depending on the source module directly with `implementation project(":gsyVideoPlayer-compose")` when working inside this repository.
>
> [Build and R8](doc/R8_ANALYZER_REPORT.md) · [Changes and verification](doc/DEVELOPMENT_EN.md)

The new `gsyvideoplayer-compose` module exposes Compose entries on top of the existing kernels and UI without touching any legacy code:

- **Wrapper mode**: a single Composable `GSYVideoPlayerView(setUp = { builder.build(it) })` embeds `StandardGSYVideoPlayer` into a Compose screen, with automatic Lifecycle bridge and `release` on dispose. An optional `setUpKey: Any?` parameter lets you trigger `setUp` again only when the data identity changes (idempotent).
- **Native mode**: `GSYComposeHostPlayer + GSYPlayerController` exposes a `GSYPlayerSnapshot` state stream **plus** an `events: SharedFlow<GSYPlayerEvent>` of one-shot edge events (`Prepared` / `AutoComplete` / `Error`), so the control UI can be drawn entirely in Compose while the rendering pipeline still uses the GSY multi-kernel core. The legacy `setOnError / setOnComplete / setOnPrepared` setters are still supported but `@Deprecated` in favour of the Flow API.

```groovy
// Maven Central:
implementation 'io.github.carguo:gsyvideoplayer-compose:16.0.0'

// Source dependency for local development:
implementation project(':gsyVideoPlayer-compose')
// Declare your own Compose BOM in the host application.
```

See the [Compose guide](doc/COMPOSE_USE.md) and [test scenarios](doc/COMPOSE_TEST_PLAYBOOK.md).

### 2. GitHub Packages (optional)

Use the Maven Central coordinates above for public builds. If you need GitHub Packages, scope access to the com.shuyu group and provide read-only credentials from the environment. Keep credentials out of source and logs.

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

#### A. Direct Introduction

```groovy
 //Complete version introduction
 implementation 'com.shuyu:gsyvideoplayer:16.0.0'


 //Whether AliPlayer mode is needed
 implementation 'com.shuyu:gsyvideoplayer-aliplay:16.0.0'

 //Whether DLNA/UPnP casting is needed (optional, minSdk 26)
 implementation 'com.shuyu:gsyvideoplayer-cast:16.0.0'
```

#### B. Add java and the so support you want:

```groovy
 implementation 'com.shuyu:gsyvideoplayer-java:16.0.0'

 //Whether ExoPlayer mode is needed
 implementation 'com.shuyu:gsyvideoplayer-exo2:16.0.0'

 //Optional direct RTMP module; exo2 already exposes it transitively
 implementation 'com.shuyu:gsyvideoplayer-rtmp:16.0.0'

 //Optional DLNA/UPnP cast implementation (minSdk 26); the default player does not include Jetty
 implementation 'com.shuyu:gsyvideoplayer-cast:16.0.0'

 //Whether AliPlayer mode is needed
 implementation 'com.shuyu:gsyvideoplayer-aliplay:16.0.0'

 //Select required ABIs; do not also add ex_so
 implementation 'com.shuyu:gsyvideoplayer-armv7a:16.0.0'
 implementation 'com.shuyu:gsyvideoplayer-arm64:16.0.0'
 implementation 'com.shuyu:gsyvideoplayer-x64:16.0.0'
```

#### C. Modular setup with all three migrated ABIs

`ex_so` bundles all three migrated ABIs with the same codec configuration as the standalone modules in B. Select B when only a subset of ABIs is needed.

```groovy
 implementation 'com.shuyu:gsyvideoplayer-java:16.0.0'

 //Whether ExoPlayer mode is needed
 implementation 'com.shuyu:gsyvideoplayer-exo2:16.0.0'


 //Whether AliPlayer mode is needed
 implementation 'com.shuyu:gsyvideoplayer-aliplay:16.0.0'

 //IJK native libraries for the three migrated ABIs
 implementation 'com.shuyu:gsyvideoplayer-ex_so:16.0.0'

```

#### D. Jetpack Compose Support (Optional)

```groovy
 implementation 'com.shuyu:gsyvideoplayer-compose:16.0.0'
```

### 3. Jitpack Introduction Method (will continue to be released, but not highly recommended)

Historical packages may have random packet loss, and it is not easy to supplement, see [#4144](https://github.com/CarGuo/GSYVideoPlayer/issues/4144):

#### First, add in the build.gradle under the project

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

**You can choose one of the following three and add it to the build.gradle under the module.**

#### A. Direct Introduction

```groovy
 //Complete version introduction

 implementation 'com.github.CarGuo.GSYVideoPlayer:gsyvideoplayer:v16.0.0'


 //Whether AliPlayer mode is needed
 implementation 'com.github.CarGuo.GSYVideoPlayer:gsyvideoplayer-aliplay:v16.0.0'

 //Whether DLNA/UPnP casting is needed (optional, minSdk 26)
 implementation 'com.github.CarGuo.GSYVideoPlayer:gsyvideoplayer-cast:v16.0.0'
```

#### B. Add java and the so support you want:

```groovy
 implementation 'com.github.CarGuo.GSYVideoPlayer:gsyvideoplayer-java:v16.0.0'

 //Whether ExoPlayer mode is needed
 implementation 'com.github.CarGuo.GSYVideoPlayer:gsyvideoplayer-exo2:v16.0.0'

 //Optional DLNA/UPnP cast implementation (minSdk 26)
 implementation 'com.github.CarGuo.GSYVideoPlayer:gsyvideoplayer-cast:v16.0.0'

 //Whether AliPlayer mode is needed
 implementation 'com.github.CarGuo.GSYVideoPlayer:gsyvideoplayer-aliplay:v16.0.0'

 //Select required ABIs; do not also add ex_so
 implementation 'com.github.CarGuo.GSYVideoPlayer:gsyvideoplayer-arm64:v16.0.0'
 implementation 'com.github.CarGuo.GSYVideoPlayer:gsyvideoplayer-armv7a:v16.0.0'
 implementation 'com.github.CarGuo.GSYVideoPlayer:gsyvideoplayer-x64:v16.0.0'
```

#### C. Modular setup with all three migrated ABIs

`ex_so` bundles all three migrated ABIs with the same codec configuration as the standalone modules in B. Select B when only a subset of ABIs is needed.

```groovy
 implementation 'com.github.CarGuo.GSYVideoPlayer:gsyvideoplayer-java:v16.0.0'

 //Whether ExoPlayer mode is needed
 implementation 'com.github.CarGuo.GSYVideoPlayer:gsyvideoplayer-exo2:v16.0.0'

 //Whether AliPlayer mode is needed
 implementation 'com.github.CarGuo.GSYVideoPlayer:gsyvideoplayer-aliplay:v16.0.0'

 //IJK native libraries for the three migrated ABIs
 implementation 'com.github.CarGuo.GSYVideoPlayer:gsyvideoplayer-ex_so:v16.0.0'

```

----------------------------------------------------------

#### Global switching support in code (for more, please refer to the documentation and demo below)

The View and Compose Host use these defaults when preparing playback. This example selects Media3. Enable `setCacheWithPlay(true)` for each item you want to cache. See the [integration guide](doc/USE_EN.md) for per-manager settings and live HLS.

```java
// Media3 VOD. Set an optional playback cache limit before opening any cache. Default 512 MiB.
// ExoSourceManager.setCacheMaxSize(1024L * 1024L * 1024L);
PlayerFactory.setPlayManager(Exo2PlayerManager.class);
CacheFactory.setCacheManager(ExoPlayerCacheManager.class);

// To replace the two lines above, choose one player below and the default HTTP(S) proxy for progressive files.
// PlayerFactory.setPlayManager(IjkPlayerManager.class); // Default
// PlayerFactory.setPlayManager(SystemPlayerManager.class);
// PlayerFactory.setPlayManager(AliPlayerManager.class); // Optional module
// CacheFactory.setCacheManager(ProxyCacheManager.class);

// Choose one aspect ratio. Use a FrameLayout for surface_container when cropping or stretching.
GSYVideoType.setShowType(GSYVideoType.SCREEN_TYPE_DEFAULT);
// GSYVideoType.setShowType(GSYVideoType.SCREEN_TYPE_16_9);
// GSYVideoType.setShowType(GSYVideoType.SCREEN_TYPE_4_3);
// GSYVideoType.setShowType(GSYVideoType.SCREEN_TYPE_FULL);  // Crop
// GSYVideoType.setShowType(GSYVideoType.SCREEN_MATCH_FULL); // Stretch

// For a custom ratio, set both the width-to-height ratio and the display mode.
// GSYVideoType.setScreenScaleRatio(16f / 9f);
// GSYVideoType.setShowType(GSYVideoType.SCREEN_TYPE_CUSTOM);


//Switch drawing mode
GSYVideoType.setRenderType(GSYVideoType.SURFACE);
GSYVideoType.setRenderType(GSYVideoType.GLSURFACE);
GSYVideoType.setRenderType(GSYVideoType.TEXTURE);


//ijk close log
IjkPlayerManager.setLogLevel(IjkMediaPlayer.IJK_LOG_SILENT);


//exoplayer custom MediaSource
ExoSourceManager.setExoMediaSourceInterceptListener(new ExoMediaSourceInterceptListener() {
    @Override
    public MediaSource getMediaSource(String dataSource, boolean preview, boolean cacheEnable,
                                      boolean isLooping, File cacheDir) {
        // A custom MediaSource handles its own caching. Return null for built-in routing.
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

### [--- More dependency methods, please click - ](doc/DEPENDENCIES_EN.md)

## II. Other Recommendations

###     * My technical community: [Juejin](https://juejin.cn/user/817692379985752/posts)

###     * QQ group, welcome if interested (usually a lot of chitchat and complaints, because the number of people is saturated, it's just daily nonsense, no one solves problems): ~~

174815284~~ , New group: 992451658 .

###     * [Flutter Github Client](https://github.com/CarGuo/gsy_github_app_flutter) , [Compose Github Client](https://github.com/CarGuo/GSYGithubAppCompose) , [React Native Github Client](https://github.com/CarGuo/GSYGithubAPP) , [Weex Github Client](https://github.com/CarGuo/GSYGithubAPPWeex) , [Native Kotlin Github Client](https://github.com/CarGuo/GSYGithubAPPKotlin)

###     * [RxFFmpeg Android audio and video editing tool](https://github.com/microshow/RxFFmpeg)

###     * [oarplayer Rtmp player, based on MediaCodec and srs-librtmp, does not rely on ffmpeg](https://github.com/qingkouwei/oarplayer)

###     * HarmonyOS version [openharmony-tpc/GSYVideoPlayer](https://gitcode.com/openharmony-tpc/openharmony_tpc_samples/tree/master/GSYVideoPlayer)

## III. Documentation Wiki

 Document            | Portal
---------------|----------------------------------------------------------------------------------------------------------------------------------------------------
 **Usage Instructions**      | ***[--- Simple usage, quick start documentation](doc/USE_EN.md)***
 **Recommended Reading**      | ***[--- Basic audio and video knowledge that mobile developers must know 1](https://juejin.cn/post/7057132141875822622), [--- Basic audio and video knowledge that mobile developers must know 2](https://mp.weixin.qq.com/s/HjSdmAsHuvixCH_EWdvk3Q)***
 **Playback architecture** | [Architecture and extension points](doc/GSYVIDEO_PLAYER_PROJECT_INFO_EN.md)
 **API documentation** | [Wiki home](https://github.com/CarGuo/GSYVideoPlayer/wiki/Home-EN) · [First playback](https://github.com/CarGuo/GSYVideoPlayer/wiki/Start-EN) · [Upgrade from v15](https://github.com/CarGuo/GSYVideoPlayer/wiki/Migration-EN) · [Examples](https://github.com/CarGuo/GSYVideoPlayer/wiki/Examples-EN)
 **FAQ Entrance**    | ***[--- FAQ - Entrance (most of the problems you encounter are solved here) ](doc/QUESTION_EN.md)***
 Encoding Format          | **[--- IJK so file configuration format description](https://github.com/CarGuo/GSYVideoPlayer/blob/master/doc/DECODERS_EN.md)**
 Compile Custom SO       | **[--- IJKPlayer Compile Custom SO - Entrance](doc/BUILD_SO_EN.md)**
 Version Update Instructions        | **[--- Version Update Instructions - Entrance](doc/UPDATE_VERSION_EN.md)**
 compileSdk too high | --- **[#3514](https://github.com/CarGuo/GSYVideoPlayer/issues/3514)**

<a id="player-architecture"></a>

### Playback architecture and module structure

[Architecture guide](doc/GSYVIDEO_PLAYER_PROJECT_INFO_EN.md) · [Short video feeds](doc/SHORT_VIDEO_EN.md) · [Demos](#player-gallery) · [Code Wiki](https://codewiki.google/github.com/carguo/gsyvideoplayer)

**Development source after v16.0.0.** The published `16.0.0` artifacts include playback sessions. The queue controller, native Media3 feed backend and cache routing changes below are available when building the current source.

#### Two ways to control playback

Existing View and Compose screens keep their player controls and manager. A feed can instead give `PlaybackController` a queue of `PlaybackItem` objects and one `PlaybackEngine`. The controller coordinates selection, foreground state, audio focus and video output.

[![PlaybackController can use the existing player managers or the native Media3 feed backend. Existing views retain the manager path.](./img/readme/StructureChart2.svg)](./img/readme/StructureChart2.svg)

#### Engine adapters and native Media3 playback

`ManagerPlaybackEngine` owns a separate manager for IJK, platform MediaPlayer, Exo2 or AliPlayer. `Media3FeedBackend` implements `PreloadingEngine` and uses ExoPlayer directly. Use `supportsPreload()` to check the selected engine.

[![PlaybackEngine connects to four IPlayerManager implementations through ManagerPlaybackEngine. Media3FeedBackend implements PreloadingEngine directly.](./img/readme/p2.svg)](./img/readme/p2.svg)

#### From the first frame of A to playback of B

For video on demand, enable preloading with `setPreloadDurationMs()`. Once A is ready and has rendered a frame, Media3 can prepare one adjacent item. Selecting that same item lets the player reuse its media source. Keep preloading off for live streams.

[![After A renders its first frame, Media3 preloads B. Selecting B passes its media source to the same ExoPlayer.](./img/readme/session.svg)](./img/readme/session.svg)

#### Playback cache and offline downloads

`cacheWithPlay` caches the current stream. During online HLS playback, the built-in Media3 route fetches playlists and keys from the upstream source and can cache media segments. An incomplete download cannot override the playback cache.

[![The HTTP proxy has its own store. Media3 routes online playlists and keys upstream, caches media separately and reads complete downloads offline.](./img/readme/p4.svg)](./img/readme/p4.svg)

**For apps using the published v16.0.0 SDK**, disable Media3 playback caching for live HLS sources to avoid reading a stale playlist.

#### View callbacks and playback sessions

Each accepted `prepare()` on the manager starts a `PlaybackSession`. `PlaybackSnapshot` distinguishes decoder retries, output changes, seeks and replays. The current source uses `LegacyPlayerBinding` to initialize the existing player plug-ins and connect their callbacks.

[![GSYVideoView sends commands through GSYVideoViewBridge. GSYVideoBaseManager owns the session and returns events to the current listener.](./img/readme/classes.svg)](./img/readme/classes.svg)

#### Fullscreen output handoff

In this example the fullscreen view binds a new Surface. `sessionId` and `attemptId` stay the same while `outputId` advances.

[![The fullscreen view takes over callbacks and binds a new Surface while retaining the player and playback session.](./img/readme/StructureChart3.svg)](./img/readme/StructureChart3.svg)

#### View hierarchy and Compose host

[![The View hierarchy starts at FrameLayout. NormalGSYVideoPlayer and GSYComposeHostPlayer both extend StandardGSYVideoPlayer.](./img/readme/views.svg)](./img/readme/views.svg)

#### Gradle projects and release artifacts

[![The demo app builds an APK. Java provides the manager adapter and Exo2 provides the native Media3 backend.](./img/readme/project.svg)](./img/readme/project.svg)

#### Maven dependencies and ABI choices

[![The aggregate library depends on Java, Exo2 and the native bundle. Java and Exo2 share the base playback interfaces.](./img/readme/p1.svg)](./img/readme/p1.svg)

<a id="player-gallery"></a>

## IV. Running Effect

Recorded on an Android device with v16.0.0 controls, a re-encoded project sample clip, local comments and thumbnails. Select a preview to open the GIF or full screenshot.

### 1. Mirroring, rotation and aspect ratio

[![Mirror, rotate and change the aspect ratio during playback](https://cdn.jsdelivr.net/gh/CarGuo/GSYVideoPlayer@f57edbbcead70d3c62a51e6ef48a9368a4bba272/img/readme/v16-11.webp)](./img/11.gif)

### 2. List playback, fullscreen and floating windows

[Switch videos](./img/22.gif) · [Toggle fullscreen](./img/33.gif) · [Use a floating window](./img/44.gif)

<p>
<a href="./img/22.gif"><img src="https://cdn.jsdelivr.net/gh/CarGuo/GSYVideoPlayer@f57edbbcead70d3c62a51e6ef48a9368a4bba272/img/readme/v16-22.webp" alt="Scroll the list and play the next video" width="242"></a>
<a href="./img/33.gif"><img src="https://cdn.jsdelivr.net/gh/CarGuo/GSYVideoPlayer@0c52877d6df1e77fca0eb32f8d65213d390cf7ee/img/readme/v16-33.webp" alt="Enter fullscreen and return to the list" width="242"></a>
<a href="./img/44.gif"><img src="https://cdn.jsdelivr.net/gh/CarGuo/GSYVideoPlayer@0c52877d6df1e77fca0eb32f8d65213d390cf7ee/img/readme/v16-44.webp" alt="Use a floating window while scrolling and return to the list" width="242"></a>
</p>

### 3. Scrolling comments

[![Scrolling comments](https://cdn.jsdelivr.net/gh/CarGuo/GSYVideoPlayer@0c52877d6df1e77fca0eb32f8d65213d390cf7ee/img/readme/v16-55.webp)](./img/55.gif)

### 4. GL filters

[![Switch between the original image, grayscale, sepia and duotone](https://cdn.jsdelivr.net/gh/CarGuo/GSYVideoPlayer@0c52877d6df1e77fca0eb32f8d65213d390cf7ee/img/readme/v16-09.webp)](./img/09.gif)

### 5. Blurred background

<a href="./img/99.png"><img src="https://cdn.jsdelivr.net/gh/CarGuo/GSYVideoPlayer@f57edbbcead70d3c62a51e6ef48a9368a4bba272/img/readme/v16-99.webp" alt="Portrait video with blurred side panels" width="480"></a>

### 6. Seek previews

[![Preview WebVTT thumbnails while seeking](https://cdn.jsdelivr.net/gh/CarGuo/GSYVideoPlayer@0c52877d6df1e77fca0eb32f8d65213d390cf7ee/img/readme/v16-07.webp)](./img/07.gif)

The demo now uses a WebVTT thumbnail track for seek preview instead of extracting many frames from the original video on the client. The VTT can point to separate images or sprite coordinates:

```text
WEBVTT

00:00:00.000 --> 00:00:01.000
160p-00001.jpg#xywh=0,0,284,160
```

Library APIs include `GSYVideoPreviewVttParser`, `GSYVideoPreviewProvider`, and `GSYVideoPreviewFrame`. The app layer loads the frame image and crops the sprite area if needed. See `setPreviewVttUrl(String)` in [PreViewGSYVideoPlayer](./app/src/main/java/com/example/gsyvideoplayer/video/PreViewGSYVideoPlayer.java#L204).

<a id="original-demos"></a>

### Original demos

These recordings show the original demo UI and animations. Select a preview for the original recording or screenshot.

**Mirroring · Floating player · List to detail · Rotation · Scrolling comments**

<p>
<a href="https://github.com/CarGuo/GSYVideoPlayer/blob/v16.0.0/img/11.gif"><img src="https://cdn.jsdelivr.net/gh/CarGuo/GSYVideoPlayer@f57edbbcead70d3c62a51e6ef48a9368a4bba272/img/readme/original-11.webp" alt="Original player and mirroring" width="144"></a>
<a href="https://github.com/CarGuo/GSYVideoPlayer/blob/v16.0.0/img/22.gif"><img src="https://cdn.jsdelivr.net/gh/CarGuo/GSYVideoPlayer@f57edbbcead70d3c62a51e6ef48a9368a4bba272/img/readme/original-22.webp" alt="Original list and floating player" width="144"></a>
<a href="https://github.com/CarGuo/GSYVideoPlayer/blob/v16.0.0/img/33.gif"><img src="https://cdn.jsdelivr.net/gh/CarGuo/GSYVideoPlayer@f57edbbcead70d3c62a51e6ef48a9368a4bba272/img/readme/original-33.webp" alt="Original list-to-detail transition" width="144"></a>
<a href="https://github.com/CarGuo/GSYVideoPlayer/blob/v16.0.0/img/44.gif"><img src="https://cdn.jsdelivr.net/gh/CarGuo/GSYVideoPlayer@f57edbbcead70d3c62a51e6ef48a9368a4bba272/img/readme/original-44.webp" alt="Original screen rotation" width="144"></a>
<a href="https://github.com/CarGuo/GSYVideoPlayer/blob/v16.0.0/img/55.gif"><img src="https://cdn.jsdelivr.net/gh/CarGuo/GSYVideoPlayer@f57edbbcead70d3c62a51e6ef48a9368a4bba272/img/readme/original-55.webp" alt="Original scrolling comments" width="144"></a>
</p>

**GL effects · Blurred background · Seek preview**

<p>
<a href="https://github.com/CarGuo/GSYVideoPlayer/blob/v16.0.0/img/09.gif"><img src="https://cdn.jsdelivr.net/gh/CarGuo/GSYVideoPlayer@f57edbbcead70d3c62a51e6ef48a9368a4bba272/img/readme/original-09.webp" alt="Original GL effects" width="242"></a>
<a href="https://github.com/CarGuo/GSYVideoPlayer/blob/v16.0.0/img/99.png"><img src="https://cdn.jsdelivr.net/gh/CarGuo/GSYVideoPlayer@f57edbbcead70d3c62a51e6ef48a9368a4bba272/img/readme/original-99.webp" alt="Original blurred background" width="242"></a>
<a href="https://github.com/CarGuo/GSYVideoPlayer/blob/v16.0.0/img/07.gif"><img src="https://cdn.jsdelivr.net/gh/CarGuo/GSYVideoPlayer@f57edbbcead70d3c62a51e6ef48a9368a4bba272/img/readme/original-07.webp" alt="Original seek preview" width="242"></a>
</p>

## V. Recent Versions

### v16.0.0 (2026-12-27)

- Compose applies `setSeekOnStart` once per request. Explicit Builder options override the corresponding controller settings while unspecified options keep their values.
- AliPlayer now reports `getNetSpeed()` in bytes per second (B/s). IJK can read `content://` pipes with a declared length without seeking.
- Update all three [IJK libraries](doc/IJK_FFMPEG6_NATIVE.md) together. The build retains FFmpeg n6.1.7 and OpenSSL 3.5.10 and fixes excessive loop delays, truncated HTTP reads and SoundTouch integer overflow.
- Completes the post-`v15.0.0` session refactoring (`PlaybackSession`, `PlaybackSnapshot`, `setPlaybackFactories`, custom-Looper `-193` release receipts, relative volume & audio-ducking policy).
- Isolates proxy, streaming, and retained download cache directories (`gsy-proxy-v2`, `exo-v2`, `gsy-download-v2`) with strong ETag/Range/chunked validation, strict offline MP4 export verification, and 64 MiB GIF staging rollback.
- `gsyvideoplayer-exo2` brings in `media3-cast` at runtime with Cast Framework 22.1.0. Apps importing Google Cast APIs must declare their own SDK dependency. See the [consumer checks](doc/DEVELOPMENT_EN.md).

### v15.0.0 (2026-12-16)

- **IJK** now uses FFmpeg n6.1.7 and OpenSSL 3.5.10 on arm64-v8a, armeabi-v7a and x86_64. Update the player, SDL and FFmpeg libraries together.
- The update retains redirects during RTSP setup, handles large AudioTrack buffers on reopen and avoids repeated SoundTouch flushes on small timestamp changes.
- For extensionless HLS playlists, serve `application/vnd.apple.mpegurl`. Keep `find_stream_info=1` for MP4/MOV rotation metadata. See the [15.0.0 migration notes](doc/UPDATE_VERSION_EN.md#v1500-2026-12-16).

[Release history](doc/UPDATE_VERSION_EN.md)

## VI. About Issues

```
Before asking questions, please refer to the documents and instructions above, and reproduce the problem in the Demo.

Problem description:

1. Which page in which Demo.
2. Problem manifestation and reproduction steps.
3. Supplementary video stream url and screenshots of the problem.
4. Supplementary model and Android version of the problem.
```

## VII. Obfuscation

[Full mode, reflection and JNI](doc/R8_ANALYZER_REPORT.md) · [Architecture](doc/ARCHITECTURE.md)

## Warm Reminder

#### [If cloning is too slow, you can try downloading from Gitee](https://gitee.com/CarGuo/GSYVideoPlayer)

```
Regarding customization and problems, please refer to the FAQ, demo, and issues first.

Learn more about basic audio and video common sense, and understand containers, audio and video encoding, ffmpeg, and the differences in mediacodec.
Try to avoid asking why others can play.

The player is highly customizable. For customization, please refer to the demo and read the source code. There are many functions now, and the demo is constantly being updated.

Some new functions and project structures are also constantly being adjusted.

Welcome to ask questions, thank you.

```

## Dependency Size Reference

Measured from the `16.0.0` native artifacts on Maven Central. AAR is the download size. The `.so` column totals all uncompressed native libraries in each artifact. ABI filters, splits and compression affect the final app size.

| Module | ABI | AAR (MiB) | Uncompressed `.so` (MiB) |
| --- | --- | ---: | ---: |
| `gsyvideoplayer-arm64` | arm64-v8a | 5.98 | 14.77 |
| `gsyvideoplayer-armv7a` | armeabi-v7a | 5.12 | 11.14 |
| `gsyvideoplayer-x64` | x86_64 | 6.22 | 17.90 |
| `gsyvideoplayer-ex_so` | arm64-v8a, armeabi-v7a, x86_64 | 17.31 | 43.80 |

## Star History Chart

[![Star History Chart](https://api.star-history.com/svg?repos=CarGuo/GSYVideoPlayer&type=Date)](https://star-history.com/#CarGuo/GSYVideoPlayer&Date)

## Warm Reminder

Open source projects mainly provide communication and learning, do not provide technical support, and do not accept business cooperation, purely public interest open source

## License

```
Please refer to the IJKPlayer and AndroidVideoCache related agreements.
The project started from jiecao, and was refactored after some changes.
Occasionally, some variable and method names may still have a shadow of jiaozi, but it is basically a new project.
```

