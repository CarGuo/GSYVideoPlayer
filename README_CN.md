
**[Click to see the English version](README.md)**

![](./img/home_logo.png)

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
[![Build Status](https://app.travis-ci.com/CarGuo/GSYVideoPlayer.svg?branch=master)](https://app.travis-ci.com/CarGuo/GSYVideoPlayer)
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


#### [--- 版本更新说明 --- ](https://github.com/CarGuo/GSYVideoPlayer/blob/master/doc/UPDATE_VERSION.md)。

#### [--- 近期播放能力说明 --- ](https://github.com/CarGuo/GSYVideoPlayer/blob/master/doc/RECENT_FEATURES.md)。

**v15.0.0** 升级了 IJK 的三套原生库。Java 和 Compose 接口、默认内核选择保持不变。详见[升级注意事项](doc/UPDATE_VERSION.md#v1500-2026-12-16)和[原生库清单](doc/IJK_FFMPEG6_NATIVE.md)。

### v15.0.0 的 ABI 与依赖选择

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

implementation 'io.github.carguo:gsyvideoplayer:15.0.0'


//是否需要AliPlayer模式
implementation 'io.github.carguo:gsyvideoplayer-aliplay:15.0.0'

//是否需要 DLNA/UPnP 投屏（可选，minSdk 26）
implementation 'io.github.carguo:gsyvideoplayer-cast:15.0.0'
```

#### B、添加java和你想要的so支持：

```groovy
 implementation 'io.github.carguo:gsyvideoplayer-java:15.0.0'

 //是否需要ExoPlayer模式
 implementation 'io.github.carguo:gsyvideoplayer-exo2:15.0.0'

 //可选直接依赖；exo2 已经通过 api 传递 RTMP 模块
 implementation 'io.github.carguo:gsyvideoplayer-rtmp:15.0.0'

 //可选 DLNA/UPnP 投屏实现（minSdk 26）；默认播放器不包含 Jetty
 implementation 'io.github.carguo:gsyvideoplayer-cast:15.0.0'

 //是否需要AliPlayer模式
 implementation 'io.github.carguo:gsyvideoplayer-aliplay:15.0.0'

 //选择需要的 ABI；不要再同时添加 ex_so
 implementation 'io.github.carguo:gsyvideoplayer-arm64:15.0.0'
 implementation 'io.github.carguo:gsyvideoplayer-armv7a:15.0.0'
 implementation 'io.github.carguo:gsyvideoplayer-x64:15.0.0'
```

#### C、分模块引入三 ABI 原生库

`ex_so` 一次提供三种升级后的 ABI，与 B 中独立模块的编解码能力一致。若只需部分 ABI，选择 B 以减少包体积。

```groovy
 implementation 'io.github.carguo:gsyvideoplayer-java:15.0.0'

 //是否需要ExoPlayer模式
 implementation 'io.github.carguo:gsyvideoplayer-exo2:15.0.0'

 //是否需要AliPlayer模式
 implementation 'io.github.carguo:gsyvideoplayer-aliplay:15.0.0'

 //三 ABI 的 IJK 原生库
 implementation 'io.github.carguo:gsyvideoplayer-ex_so:15.0.0'

```

#### D、Jetpack Compose 支持（可选）

`gsyvideoplayer-compose` 模块从 v13.1.0 开始随主版本发布。你可以像其它模块一样从 Maven Central / GitHub Packages 引用，也可以在本仓库内开发时继续使用 `implementation project(":gsyVideoPlayer-compose")` 直接引用源码模块。
>
> 🛠 **工具链说明：** 该模块在 **CI 上用 JDK 21 验证**（`.github/workflows/*.yml` 中 `actions/setup-java` 的 `java-version: 21`），**本地用 JDK 17 验证**（模块自身在 [gsyVideoPlayer-compose/build.gradle](gsyVideoPlayer-compose/build.gradle) 把 `sourceCompatibility / targetCompatibility / jvmTarget` 钉在 17）。两者都可以，只要本机 JDK **≥ 17** 就能跑通 Kotlin 2.0.21 + AGP 8.9.1。

新增 `gsyvideoplayer-compose` 模块，在保留全部内核与 UI 能力的前提下，提供 Compose 接入：

- **Wrapper 模式**：一行 `GSYVideoPlayerView { ... }` 把 `StandardGSYVideoPlayer` 直接嵌入 Compose 屏，自动桥接 Lifecycle 与 release；新增可选 `setUpKey: Any?` 参数，仅当数据标识变化时才重跑 `setUp`（幂等）。
- **Native 模式**：`GSYComposeHostPlayer + GSYPlayerController` 暴露 `GSYPlayerSnapshot` 状态流，**外加** `events: SharedFlow<GSYPlayerEvent>` 一次性边沿事件（`Prepared` / `AutoComplete` / `Error`）。控制层可完全用 Compose 自绘，画面与多内核仍走原 GSY 渲染管线。旧的 `setOnError / setOnComplete / setOnPrepared` 仍可用，但已 `@Deprecated`，推荐迁移到 Flow。

```groovy
// Maven Central：
implementation 'io.github.carguo:gsyvideoplayer-compose:15.0.0'

// 本地源码开发：
implementation project(':gsyVideoPlayer-compose')
// compose-bom 由模块 api 透出，使用方仍按自身工程版本管理 androidx.compose.* 即可
```

详见 [doc/COMPOSE_USE.md](doc/COMPOSE_USE.md)，App 模块下 `Compose Demo` 入口提供 **25 个可运行的 Compose Activity** —— 覆盖 Wrapper 基础 / Native 详情·列表·多窗口·自动连播·切流·无缝切换 / P5 招牌差异化能力（滤镜、缓存下载、前贴片广告、字幕、自绘弹幕、EXO 多源、Wrapper 真并行多窗口）/ P5-2 现代 App 高频形态（竖屏短视频、悬浮窗、多类型列表、视频+WebView、纯音频、自定义 URL/本地文件、MediaCodec 硬解切换、主题化自绘 controls）及 v14 新增的折叠屏 BOOK/TABLETOP Demo。`DemoSamples.kt` 是共享的 `data object` 测试 URL 集合，不是可运行的 Activity。当前能力缺口与分轮推进路线图已归档到 [doc/COMPOSE_BACKLOG.md](doc/COMPOSE_BACKLOG.md)。

### 2、Github Package 依赖方式(推荐)

**由于 Jitpack 经常存在历史包随机丢失问题，所以新增 Github Package 依赖方式，使用方式如下**：

> 不过 github package 访问需要 token 去 access 比较麻烦，但是胜在稳定

```groovy
allprojects {
    repositories {
		//...
        maven {
            url 'https://maven.pkg.github.com/CarGuo/GSYVideoPlayer'

            // You can also use your own GitHub account and token
            // For convenience, I have provided a token for an infrequently used account here
            credentials {
                // your github name
                username = 'carsmallguo'
                // your github generate new token
                password = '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'
            }
        }
        maven {
            url "https://maven.aliyun.com/repository/public"
        }
        mavenCentral()

    }
}
```

- 生成自己 token
  的方式可见：https://docs.github.com/zh/authentication/keeping-your-account-and-data-secure/managing-your-personal-access-tokens

> 理论上就是右上角头像 - Settings - Developer Settings - Personal access tokens - tokens (classic) -
> Generate new token（classic）- read:packages
> 记得过期时间选择永久

> 小提示：仓库根目录 `build.gradle` 现已支持从 Gradle 属性或环境变量读取 GitHub Packages 凭据，无需把自己的 token 写进源码：
>
> ```properties
> # ~/.gradle/gradle.properties（推荐本地使用）
> githubReadUser=<你的-github-账号>
> githubReadToken=<你的-classic-token-含-read:packages>
> ```
>
> 或在 CI 上：
>
> ```bash
> export GITHUB_READ_USER=<你的-github-账号>
> export GITHUB_READ_TOKEN=<你的-classic-token-含-read:packages>
> ```
>
> 仓库里仍内置 `carsmallguo / ghp_...` 这一对兜底凭据，便于第一次 clone 即可构建；它随时可能被撤销，建议优先用你自己的 token。

**你可以选择下面三种的其中一种，在module下的build.gradle添加。**

#### A、直接引入

```groovy
 //完整版引入
 implementation 'com.shuyu:gsyvideoplayer:15.0.0'


 //是否需要AliPlayer模式
 implementation 'com.shuyu:gsyvideoplayer-aliplay:15.0.0'

 //是否需要 DLNA/UPnP 投屏（可选，minSdk 26）
 implementation 'com.shuyu:gsyvideoplayer-cast:15.0.0'
```

#### B、添加java和你想要的so支持：

```groovy
 implementation 'com.shuyu:gsyvideoplayer-java:15.0.0'

 //是否需要ExoPlayer模式
 implementation 'com.shuyu:gsyvideoplayer-exo2:15.0.0'

 //可选直接依赖；exo2 已经通过 api 传递 RTMP 模块
 implementation 'com.shuyu:gsyvideoplayer-rtmp:15.0.0'

 //可选 DLNA/UPnP 投屏实现（minSdk 26）；默认播放器不包含 Jetty
 implementation 'com.shuyu:gsyvideoplayer-cast:15.0.0'

 //是否需要AliPlayer模式
 implementation 'com.shuyu:gsyvideoplayer-aliplay:15.0.0'

 //选择需要的 ABI；不要再同时添加 ex_so
 implementation 'com.shuyu:gsyvideoplayer-armv7a:15.0.0'
 implementation 'com.shuyu:gsyvideoplayer-arm64:15.0.0'
 implementation 'com.shuyu:gsyvideoplayer-x64:15.0.0'
```

#### C、分模块引入三 ABI 原生库

`ex_so` 一次提供三种升级后的 ABI，与 B 中独立模块的编解码能力一致。若只需部分 ABI，选择 B 以减少包体积。

```groovy
 implementation 'com.shuyu:gsyvideoplayer-java:15.0.0'

 //是否需要ExoPlayer模式
 implementation 'com.shuyu:gsyvideoplayer-exo2:15.0.0'


 //是否需要AliPlayer模式
 implementation 'com.shuyu:gsyvideoplayer-aliplay:15.0.0'

 //三 ABI 的 IJK 原生库
 implementation 'com.shuyu:gsyvideoplayer-ex_so:15.0.0'

```

#### D、Jetpack Compose 支持（可选）

```groovy
 implementation 'com.shuyu:gsyvideoplayer-compose:15.0.0'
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

 implementation 'com.github.CarGuo.GSYVideoPlayer:gsyvideoplayer:v15.0.0'


 //是否需要AliPlayer模式
 implementation 'com.github.CarGuo.GSYVideoPlayer:gsyvideoplayer-aliplay:v15.0.0'

 //是否需要 DLNA/UPnP 投屏（可选，minSdk 26）
 implementation 'com.github.CarGuo.GSYVideoPlayer:gsyvideoplayer-cast:v15.0.0'
```

#### B、添加java和你想要的so支持：

```groovy
 implementation 'com.github.CarGuo.GSYVideoPlayer:gsyvideoplayer-java:v15.0.0'

 //是否需要ExoPlayer模式
 implementation 'com.github.CarGuo.GSYVideoPlayer:gsyvideoplayer-exo2:v15.0.0'

 //可选 DLNA/UPnP 投屏实现（minSdk 26）
 implementation 'com.github.CarGuo.GSYVideoPlayer:gsyvideoplayer-cast:v15.0.0'

 //是否需要AliPlayer模式
 implementation 'com.github.CarGuo.GSYVideoPlayer:gsyvideoplayer-aliplay:v15.0.0'

 //选择需要的 ABI；不要再同时添加 ex_so
 implementation 'com.github.CarGuo.GSYVideoPlayer:gsyvideoplayer-arm64:v15.0.0'
 implementation 'com.github.CarGuo.GSYVideoPlayer:gsyvideoplayer-armv7a:v15.0.0'
 implementation 'com.github.CarGuo.GSYVideoPlayer:gsyvideoplayer-x64:v15.0.0'
```

#### C、分模块引入三 ABI 原生库

`ex_so` 一次提供三种升级后的 ABI，与 B 中独立模块的编解码能力一致。若只需部分 ABI，选择 B 以减少包体积。

```groovy
 implementation 'com.github.CarGuo.GSYVideoPlayer:gsyvideoplayer-java:v15.0.0'

 //是否需要ExoPlayer模式
 implementation 'com.github.CarGuo.GSYVideoPlayer:gsyvideoplayer-exo2:v15.0.0'

 //是否需要AliPlayer模式
 implementation 'com.github.CarGuo.GSYVideoPlayer:gsyvideoplayer-aliplay:v15.0.0'

 //三 ABI 的 IJK 原生库
 implementation 'com.github.CarGuo.GSYVideoPlayer:gsyvideoplayer-ex_so:v15.0.0'

```

----------------------------------------------------------

#### 代码中的全局切换支持（更多请参看下方文档和demo）

```

//EXOPlayer内核，支持格式更多
PlayerFactory.setPlayManager(Exo2PlayerManager.class);
//系统内核模式
PlayerFactory.setPlayManager(SystemPlayerManager.class);
//ijk内核，默认模式
PlayerFactory.setPlayManager(IjkPlayerManager.class);
//aliplay 内核，默认模式
PlayerFactory.setPlayManager(AliPlayerManager.class);


//exo缓存模式，支持m3u8，只支持exo
//需要在 Exo 缓存创建前设置，默认 512 MB
ExoSourceManager.setCacheMaxSize(1024L * 1024L * 1024L);
CacheFactory.setCacheManager(ExoPlayerCacheManager.class);
//代理缓存模式，支持所有模式，不支持m3u8等，默认
CacheFactory.setCacheManager(ProxyCacheManager.class);



//切换渲染模式
GSYVideoType.setShowType(GSYVideoType.SCREEN_MATCH_FULL);
//默认显示比例
GSYVideoType.SCREEN_TYPE_DEFAULT = 0;
//16:9
GSYVideoType.SCREEN_TYPE_16_9 = 1;
//4:3
GSYVideoType.SCREEN_TYPE_4_3 = 2;
//全屏裁减显示，为了显示正常 CoverImageView 建议使用FrameLayout作为父布局
GSYVideoType.SCREEN_TYPE_FULL = 4;
//全屏拉伸显示，使用这个属性时，surface_container建议使用FrameLayout
GSYVideoType.SCREEN_MATCH_FULL = -4;
/***
 * SCREEN_TYPE_CUSTOM 下自定义显示比例
 * @param screenScaleRatio  高宽比，如 16：9
 */
public static void setScreenScaleRatio(float screenScaleRatio)


//切换绘制模式
GSYVideoType.setRenderType(GSYVideoType.SUFRACE);
GSYVideoType.setRenderType(GSYVideoType.GLSURFACE);
GSYVideoType.setRenderType(GSYVideoType.TEXTURE);


//ijk关闭log
IjkPlayerManager.setLogLevel(IjkMediaPlayer.IJK_LOG_SILENT);


//exoplayer自定义MediaSource
ExoSourceManager.setExoMediaSourceInterceptListener(new ExoMediaSourceInterceptListener() {
    @Override
    public MediaSource getMediaSource(String dataSource, boolean preview, boolean cacheEnable, boolean isLooping, File cacheDir) {
        //可自定义MediaSource
        return null;
    }
});

```

### [--- 更多依赖方式请点击 - ](https://github.com/CarGuo/GSYVideoPlayer/blob/master/doc/DEPENDENCIES.md)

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
 **使用说明**      | ***[--- 简单使用，快速上手文档](https://github.com/CarGuo/GSYVideoPlayer/blob/master/doc/USE.md)***
 **建议阅读**      | ***[--- 移动开发者必知的音视频基础知识1](https://juejin.cn/post/7057132141875822622)、[--- 移动开发者必知的音视频基础知识2](https://mp.weixin.qq.com/s/HjSdmAsHuvixCH_EWdvk3Q)***
 **项目解析说明**    | ***[--- 项目解析说明、包含项目架构和解析](https://github.com/CarGuo/GSYVideoPlayer/blob/master/doc/GSYVIDEO_PLAYER_PROJECT_INFO.md)***
 接口文档入口        | **[--- 使用说明、接口文档 - 入口](https://github.com/CarGuo/GSYVideoPlayer/wiki)**
 **问题集锦入口**    | ***[--- 问题集锦 - 入口（大部分你遇到的问题都在这里解决） ](https://github.com/CarGuo/GSYVideoPlayer/blob/master/doc/QUESTION.md)***
 编码格式          | **[--- IJK so文件配置格式说明](https://github.com/CarGuo/GSYVideoPlayer/blob/master/doc/DECODERS.md)**
 编译自定义SO       | **[--- IJKPlayer编译自定义SO - 入口](https://github.com/CarGuo/GSYVideoPlayer/blob/master/doc/BUILD_SO.md)**
 版本更新说明        | **[--- 版本更新说明 - 入口](https://github.com/CarGuo/GSYVideoPlayer/blob/master/doc/UPDATE_VERSION.md)**
 compileSdk 太高 | --- **[#3514](https://github.com/CarGuo/GSYVideoPlayer/issues/3514)**

![框架图](./img/StructureChart2.jpg)
![框架图2](./img/StructureChart3.jpg)
![框架图3](./img/p1.png)
![框架图4](./img/p4.png)
![框架图5](./img/p2.png)

> 更多可见：https://codewiki.google/github.com/carguo/gsyvideoplayer

## 四、运行效果

* ### 1、打开一个播放(旋转、镜像、填充)

<img src="./img/11.gif" width="240px" height="426px"/>

* ### 2、列表/详情模式(动画、旋转、小窗体)

<div>
<img src="./img/22.gif" width="240px" height="426px"/>
<img src="./img/33.gif" width="240px" height="426px"/>
<img src="./img/44.gif" width="240px" height="426px"/>
</div>

* ### 3、弹幕

<img src="./img/55.gif" width="240px" height="426px"/>

* ### 4、滤镜和GL动画

<img src="./img/09.gif"/>

* ### 6、背景铺满模糊播放

<img src="./img/99.png" width="426px" height="240px"/>

* ### 7、进度条小窗口预览

<img src="./img/07.gif" height="240px"/>

当前 demo 使用 WebVTT 缩略图轨道实现预览，不再对原视频做客户端批量抽帧。VTT 可以指向独立图片，也可以指向雪碧图坐标，例如：

```text
WEBVTT

00:00:00.000 --> 00:00:01.000
160p-00001.jpg#xywh=0,0,284,160
```

库层提供了 `GSYVideoPreviewVttParser`、`GSYVideoPreviewProvider`、`GSYVideoPreviewFrame`，业务层只需要把 VTT 解析成 provider，再按拖动进度取出对应图片和裁剪区域。demo 可参考 `PreViewGSYVideoPlayer#setPreviewVttUrl(String previewVttUrl)`。

## 五、近期版本

### v15.0.0 (2026-12-16)

- **IJK** 的 arm64-v8a、armeabi-v7a 和 x86_64 升级到 FFmpeg n6.1.7 与 OpenSSL 3.5.10。请成套更新 player、SDL 和 FFmpeg。
- 保留 RTSP 建连阶段的重定向处理，修复 AudioTrack 重开时因大缓冲导致的无声，以及小幅时间戳抖动引发的 SoundTouch 反复刷新。
- 无后缀 HLS 播放列表请返回 `application/vnd.apple.mpegurl`。带旋转信息的 MP4/MOV 请保持 `find_stream_info=1`。详见[迁移说明和验证范围](doc/UPDATE_VERSION.md#v1500-2026-12-16)及 [SoundTouch 已知问题 #4280](https://github.com/CarGuo/GSYVideoPlayer/issues/4280)。

### v14.1.0 (2026-11-11)

- **IJK 原生库**：ARM64 / ARMv7 / x86_64 成套更新，包含 H.264 输出格式事件的 crop/尺寸传播、可选 crop 重建，以及异步 MediaCodec EOS 输入/输出进展修复。
- **Crop 选项**：`mediacodec-h264-crop-workaround` 仍**默认关闭**，仅覆盖受限 H.264 输入。EOS 修复自动生效，关闭 crop 选项时的 AVC/HEVC 也适用；原有 `mediacodec-handle-resolution-change=1` 可保留。
- **Compose 倍速（#4267）**：`snapshot` 与 `stateFlow` 统一读取 Host 倍速配置，在新 `setUp` 或 Host 挂载后立即同步。
- **生命周期暂停/恢复（#4268）**：在 Java 公共核心修复重复、迟到缓冲通知覆盖暂停/恢复意图的问题；缓冲时即使后端暂时返回 `isPlaying=false`，也可正确暂停。
- **回归覆盖**：新增 8 条基于真实 Host 的回归用例；Java/cast/Compose 的 Debug、Release 单测共 **52 次执行**通过，**48 项会话回归**通过。
- **发布前检查**：Demo Debug/Release 构建、15 模块的 GitHub Packages / Maven Central 双渠道坐标本地发布及投屏依赖隔离均通过；Release APK 通过 16 KiB 原生库打包对齐检查。

保留 HTTPS/OpenSSL 支持。服务器身份验证需要显式设置 FORMAT `tls_verify=1` 和可信 `ca_file`，默认值仍为0。ARM64/x86_64 使用16 KiB ELF布局，ARMv7保持4 KiB；最终APK/AAB还需正确处理原生库打包对齐。功能选项、支持范围、ABI接入、源码对应关系和配套库哈希见[原生库说明](https://github.com/CarGuo/GSYVideoPlayer/blob/v14.1.0/doc/IJK_THREE_ABI_SO_UPDATE.md)。

完整变更和验证边界见 [v14.1.0 更新说明](doc/UPDATE_VERSION.md#v1410-2026-11-11)。

### v14.0.0 (2026-10-10)

- **IJK 升级**：`ex_so` 与 arm64/armv7a/x64 统一到 **FFmpeg n5.1.10 + OpenSSL 3.5.9**，配套 FFmpeg/player/SDL 成套重编；补齐 MJPEG、HEVC seek/replay 等兼容性修复。
- **TLS 修复**：已修复 ARMv7 HTTPS 证书加载崩溃，嵌套 HLS 请求保留显式 CA、主机校验与代理配置。
- **音频与 RTSP**：软件变速支持 0.25×–4×，修复音频排空、起播及 EOF/错误状态；新增 RTSP 初始化重定向、可选直播队列上限和会话回调/超时隔离。`timeout` 单位为微秒。
- **GL 管线与滤镜**：新增 FBO 多 pass、降采样金字塔、高斯模糊、Bloom、LUT 调色、保边美颜、Glitch、CRT 和老电视信号干扰；渲染器支持 `uTime` 和纹理资产生命周期。
- **折叠屏**：新增 XML / Compose 的 FLAT、BOOK、TABLETOP 分屏 Demo，处理铰链、旋转、全屏与姿态测试注入；Compose Demo 增至 **25** 个。
- **Compose**：修复 #4259 宿主卸载时的资源释放及 #4261 缓冲进度同步；新增动态显示比例 API，完善 IJK/EXO 缓存切换与缓冲展示 Demo。
- **R8 与工具链**：精简反射/JNI 保留规则，Gradle **8.12**、AGP **8.9.1**、R8 **9.4.14**；新增 **13 个接入 skills**，CI 纳入会话和 Compose 回归。
- **ABI 迁移**：默认整包/`ex_so` 为 `arm64-v8a` / `armeabi-v7a` / `x86_64`；旧 `armeabi` / `x86` 仅按需通过独立旧架构模块提供，未升级到 FFmpeg 5。

完整功能、迁移说明和验证范围见 [v14.0.0 更新说明](doc/UPDATE_VERSION.md#v1400-2026-10-10)；全部 **27 条提交**及源码/产物对应关系见 [发布核对记录](doc/V14_RELEASE_REVIEW.md)。

### v13.2.1 (2026-08-19)

- 将 `JupnpDlnaProvider`、`JupnpDlnaSession`、jUPnP 与 Jetty 迁入独立发布的可选 `gsyvideoplayer-cast` 模块。
- 协议无关投屏 SPI 保留在 `gsyvideoplayer-java`；默认播放器不再传递 jUPnP/Jetty，真实最低版本保持 API 23，只有投屏模块要求 API 26。
- 投屏 AAR 自动合并 jUPnP Service、网络/组播权限和 R8 consumer rules，并加入双发布渠道 POM 隔离检查。
- 修复 DLNA 起播阶段短暂 `STOPPED` 被误判结束的问题；主动断开先停止接收端，并且本地播放器只恢复一次。

### v13.2.0 (2026-08-19)

- 新增独立发布的 `gsyvideoplayer-rtmp` 模块，使用 NDK r22b 重建四 ABI 16 KB 兼容 so；`gsyvideoplayer-exo2` 会通过 `api` 自动传递该依赖。
- AliPlayer 升级至首个官方支持 16 KB Page Size 的 7.5.0。
- 新增 DLNA/UPnP 投屏能力，作为 `gsyVideoPlayer-java` 内核一等公民：`CastCapability` / `CastProvider` / `CastSession` / `CastListener` SPI 接口稳定对外，默认实现 `JupnpDlnaProvider` / `JupnpDlnaSession` 基于 jUPnP 3.0.3 走 DLNA `AVTransport:1` 标准协议。
- 投屏 `CastMediaInfo` 支持不可变 `startPositionMs` 字段，`SetAVTransportURI → Play → Seek` 链路保证"本地播到 40% → 投屏后从 40% 继续"，断开后本地在最近远端位置继续。
- `SampleCastControlVideo` 演示塌陷成远端遥控 overlay，投屏时释放本地 surface / audio，断开后无缝恢复本地播放；`CastDemoActivity` 提供 DLNA 设备选择 + Loopback 接收器开关。
- 内置 `DevReceiverService` (`:dlna` 独立进程) + `LoopbackAvTransportService` + `CastReceiverFloatingWindow` 组成单机 Loopback Receiver，便于在没有真电视时端到端自测；跨进程状态用 `sendBroadcast` + `setPackage` 私有广播回填。
- 文案全部走 `res/values{,-zh-rCN}/strings.xml`，Android 13+ 已适配 `RECEIVER_NOT_EXPORTED` / `POST_NOTIFICATIONS` 权限模型。

### v13.1.0 (2026-06-30)

- 发布 `gsyvideoplayer-compose` artifact，并补齐 Maven Central / GitHub Packages 依赖坐标说明。
- 新增 Compose 模块，支持 Wrapper / Native 两种接入模式，并提供 24 个可运行 Compose Demo Activity。
- 新增智能 MediaCodec 硬解失败自动降级软解 Demo。
- 优化列表自动播放 Demo 生命周期处理，以及 Exo cache 生命周期和最大缓存配置。
- 补充 Java / Compose 回归测试 playbook，并同步 v13.1.0 双渠道发布文档。

### v13.0.0 (2026-05-07)

- 新增 Exo HLS master / DASH MPD 自适应清晰度 Demo 和近期播放能力说明文档。
- 新增跨 IJK、System、Media3 的 SRT/WebVTT 通用外挂字幕支持。
- 新增 WebVTT 进度条预览、完成后保留最后一帧 Demo、播放器截图和 GL 效果增强。
- 优化多 URL 清晰度切换、播放器内核错误处理、Exo cache 生命周期和 GIF 清理流程。
- 修复字幕 detach/全屏/小窗切换时 loader 释放和恢复逻辑。
- Exo cache 目录被锁时播放回退到非缓存路径，并避免 hadCached 状态误报。
- 修复 SurfaceView 截图 bitmap 清理和预览 VTT 旧异步任务覆盖 provider 的问题。

### v12.1.0 (2026-04-01)

- update media3 1.10.0
- ex_so: fix ex_so (x86_64) https #4238

### v12.0.0 (2026-03-13)

- ex_so: update ffmpeg 4.3
- ex_so: x86_64 support 16k page size
- ex_so: armv7a update ffmpeg n4.3
- ex_so: #4224 add common-page-size for 64-bit linker flags for Stack Canary
- fix #4225 ff_hevc_sao_band_filter_neon_8+100)
- #4178 exo player rtmp fix 16k
- #4226 Fix NPE in Kotlin implementations of ExoMediaSourceInterceptListener
- #4228 Fix fullscreen player requiring two clicks to resume from paused state
- Update mediaVersion to 1.9.2
- fix #4218 support export exo cache
- Update minSdk to 23 and media version to 1.9

### v11.3.0 (2025-12-05)
- link #3019
- fix #4211


### v11.2.0 (2025-11-25)
- fix #4169
- fix #4174
- fix #4171
- add new function with clearVideoSurface [IjkExo2MediaPlayer]
- fix #4199
- fix #4204

### v11.1.0 (2025-08-04)

- update media3 1.8.0

### v11.0.0 (2025-07-10)

- 更新和迁移底层依赖
- fix #4140


### 更多版本请查阅：[版本更新说明](https://github.com/CarGuo/GSYVideoPlayer/blob/master/doc/UPDATE_VERSION.md)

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

v14.0.0 的规则按 JNI 与反射入口保留，不再对整个 GSY/Media3 包做 keep。自定义播放器全屏/小窗构造器及内核/缓存管理器无参构造器必须保留；完整说明见 [FAQ](doc/QUESTION.md) 和 [R8 报告](doc/R8_ANALYZER_REPORT.md)。

```proguard
# ijk JNI 层：native 侧会反射回调 Java 层，必须整包保留
-keep class tv.danmaku.ijk.media.player.** { *; }
-dontwarn tv.danmaku.ijk.media.player.**

# ---- GSYVideoPlayer 的三处关键反射点，务必保留 ----

# 1) 全屏 / 小窗：GSYBaseVideoPlayer 通过 getConstructor(Context[,Boolean]).newInstance() 复刻自身
-keep class * extends com.shuyu.gsyvideoplayer.video.base.GSYBaseVideoPlayer {
    public <init>(android.content.Context);
    public <init>(android.content.Context, java.lang.Boolean);
}

# 2) PlayerFactory：通过 Class.newInstance() 反射构造 IPlayerManager 实现
-keep class * implements com.shuyu.gsyvideoplayer.player.IPlayerManager {
    public <init>();
}
-keep interface com.shuyu.gsyvideoplayer.player.IPlayerManager { *; }

# 3) CacheFactory：通过 Class.newInstance() 反射构造 ICacheManager 实现
-keep class * implements com.shuyu.gsyvideoplayer.cache.ICacheManager {
    public <init>();
}
-keep interface com.shuyu.gsyvideoplayer.cache.ICacheManager { *; }

# Media3 官方 aar 已自带 consumer-rules，业务侧只需抑制警告
-dontwarn androidx.media3.**
-dontwarn com.google.android.exoplayer2.**
```

如果是阿里云播放器，可以参考它的文档（ https://help.aliyun.com/document_detail/124711.html?spm=a2c4g.124711.0.0.7fa0125dkwUPoU
），需要新增一些 keep 规则：

```
-keep class com.alivc.**{*;}
-keep class com.aliyun.**{*;}
-keep class com.cicada.**{*;}
-dontwarn com.alivc.**
-dontwarn com.aliyun.**
-dontwarn com.cicada.**
```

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

建议使用ndk过滤，详细参考 [参考第四条 ： 4、NDK的so支持](http://www.jianshu.com/p/86e4b336c17d)
![](https://ooo.0o0.ooo/2017/06/15/5941f343a39f5.png)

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

