**[English](README.md)** · [使用依赖](#dependencies) · [版本变更](#versions) · [迁移指南](doc/MIGRATION_17.md) · [运行效果](#player-gallery) · [架构图](#player-architecture) · [控件动图](#original-demos) · [中文 Wiki](https://github.com/CarGuo/GSYVideoPlayer/wiki) · [English Wiki](https://github.com/CarGuo/GSYVideoPlayer/wiki/Home-EN)

[![GSYVideoPlayer](./img/readme/logo.webp)](./img/home_logo.png)

## 支持 [IJKPlayer](https://github.com/CarGuo/ijkplayer)、 [Media3(EXOPlayer2)](https://github.com/androidx/media)、MediaPlayer、AliPlayer，实现了多功能的视频播放器。 (请仔细阅读下方各项说明，大多数问题可在下方找到解答)。

> **17.0.0 是破坏性更新，尚未发布。** 已用整包的项目保留仓库和依赖路径。发布后把 GSY 模块版本统一改为 `17.0.0`。目前已发布版本为 [16.0.0](https://github.com/CarGuo/GSYVideoPlayer/releases/tag/v16.0.0)。
>
> 已有 View、Builder 和 Compose 入口继续可用。使用投屏、旧 ABI、GIF 透明色或自定义播放器的项目，升级前请先读 [15 / 16 → 17 迁移指南](doc/MIGRATION_17.md)。

## * 鸿蒙版本[openharmony-tpc/GSYVideoPlayer](https://gitcode.com/openharmony-tpc/openharmony_tpc_samples/tree/master/GSYVideoPlayer)

> ## 如果克隆太慢或者图片看不到，可尝试从以下地址同步
> - **GitCode** https://gitcode.com/ZuoYueLiang/GSYVideoPlayer
> - **码云**：https://gitee.com/CarGuo/GSYVideoPlayer

 类型          | 功能
-------------|-------------------------------------------------------------------------------------------------------------------------------------------------
 **缓存** | **HTTP(S) 渐进式点播可用 [AndroidVideoCache](https://github.com/danikula/AndroidVideoCache) 代理，Media3 使用 SimpleCache。17 分开管理[播放缓存、相邻预加载和离线下载](doc/CACHE.md)。**
 **协议** | **支持 HTTP(S)、HLS、RTSP、RTMP、DASH 等点播和直播源，具体取决于[内核和设备](doc/ENGINES_17.md)。[IJK 编解码与协议清单](doc/DECODERS.md)包含 H.263、H.264、H.265 和 MPEG 等格式。**
 **滤镜**      | **基础滤镜、水印、多重播放，以及多 pass 高斯、金字塔模糊、Bloom、LUT 调色、美颜、Glitch、CRT、老电视信号干扰。[说明](doc/RECENT_FEATURES.md)。**
 **帧图**      | **视频第一帧、视频帧截图功能、播放器 UI 组合截图功能，视频生成gif功能。**
 **播放**      | **列表播放、列表连续播放、重力旋转与手动旋转、视频本身rotation旋转属性、快播和慢播、网络视频加载速度。**
 **画面**      | **调整显示比例:默认、16:9、4:3、填充；播放时旋转画面角度（0,90,180,270）；镜像旋转。**
 **短视频** | **[竖滑短视频 Demo](#short-video) 支持切换内核、相邻预加载、长按倍速与首帧统计。[接入步骤](doc/SHORT_VIDEO.md)**
 **播放控制** | **17 的 [PlaybackController](doc/USE.md) 管理播放队列、音频焦点和输出。可接 [View](doc/DEPENDENCIES.md)、[Compose](doc/COMPOSE_USE.md) 或现有控件。**
 **内核**      | **IJKPlayer、Media3(EXOPlayer)、MediaPlayer、AliPlayer切换、自定义内核**
 **布局**      | **全屏与非全屏两套布局切换、没有任何操作控件的纯播放支持、弹幕功能、继承自定义任何布局。**
 **播放**      | **单例播放、多个同时播放、视频列表滑动自动播放、列表切换详情页面无缝播放。**
 **窗口**      | **小窗口、多窗体下（包括桌面）的小窗口播放。**
 **广告**      | **片头广告、跳过广告支持、中间插入广告功能。**
 **字幕**      | **支持通用外挂字幕 Overlay，SRT/WebVTT 可跨 IJK、Media3(EXOPlayer)、MediaPlayer 等内核使用；Media3 内嵌字幕可桥接到同一套 UI。[说明](doc/SUBTITLE_CN.md)。**
 **dash** | **Media3 支持 DASH 和 HLS，选轨以当前媒体和内核提供的轨道为准。**
 **stream**  | **支持元数据播放**
 **适配 16k**  | **ex_so 与 arm64/x64 适配 16K Page Size**
 **openssl** | **目前 ex_so 与 arm64/armv7a/x64 均使用 OpenSSL 3.5.10**
 **FFmpeg**  | **目前 ex_so 与 arm64/armv7a/x64（arm64-v8a / armeabi-v7a / x86_64）均使用 FFmpeg n6.1.7**
 **FFmpeg**  | **目前 ex_so 与 arm64/armv7a/x64（arm64-v8a / armeabi-v7a / x86_64）均支持 G711a(pcm_alaw)**
 **投屏** | **可选 `gsyvideoplayer-cast` 提供 DLNA/UPnP，最低 API 26。17 通过 [CastRoute](doc/CAST_TEST_PLAYBOOK.md) 接入会话，单独引入投屏包不会带入标准控件。**
 **更多** | **多 URL 清晰度切换、HLS / DASH 自适应轨道、[保留最后一帧](doc/KEEP_LAST_FRAME.md)、[WebVTT 拖动预览](doc/RECENT_FEATURES.md)。**
 **自定义**     | **可自定义渲染层、自定义管理层、自定义播放层（控制层）、自定义缓存层。**
 **折叠屏** | **支持折叠屏与多窗口布局。[17 示例](doc/WINDOWS.md)包含选集、多实例、小窗、TV、折叠屏和 Web。**

[![Maven Central Version](https://img.shields.io/maven-central/v/io.github.carguo/gsyvideoplayer)](https://central.sonatype.com/artifact/io.github.carguo/gsyvideoplayer)
[![JitPack](https://jitpack.io/v/CarGuo/GSYVideoPlayer.svg)](https://jitpack.io/#CarGuo/GSYVideoPlayer)
[![Github Actions](https://github.com/CarGuo/GSYVideoPlayer/workflows/CI/badge.svg)](https://github.com/CarGuo/GSYVideoPlayer/actions)

[![GitHub stars](https://img.shields.io/github/stars/CarGuo/GSYVideoPlayer.svg)](https://github.com/CarGuo/GSYVideoPlayer/stargazers)
[![GitHub forks](https://img.shields.io/github/forks/CarGuo/GSYVideoPlayer.svg)](https://github.com/CarGuo/GSYVideoPlayer/network)
[![GitHub issues](https://img.shields.io/github/issues/CarGuo/GSYVideoPlayer.svg)](https://github.com/CarGuo/GSYVideoPlayer/issues)
[![GitHub License](https://img.shields.io/badge/License-Apache_2.0-blue.svg)](https://github.com/CarGuo/GSYVideoPlayer/blob/master/LICENSE)

[![Star](https://gitcode.com/ZuoYueLiang/GSYVideoPlayer/star/badge.svg)](https://gitcode.com/ZuoYueLiang/GSYVideoPlayer/overview)
![AndroidX Media](https://img.shields.io/github/v/release/androidx/media?label=media)

| 公众号     | 掘金                                                          | 知乎                                        | CSDN                                    | 简书
|---------|-------------------------------------------------------------|-------------------------------------------|-----------------------------------------|----------------------------------------------|
| GSYTech | [点我](https://juejin.im/user/582aca2ba22b9d006b59ae68/posts) | [点我](https://www.zhihu.com/people/carguo) | [点我](https://blog.csdn.net/ZuoYueLiang) | [点我](https://www.jianshu.com/u/6e613846e1ea)

![GSYTech](https://img.cdn.guoshuyu.cn/WeChat-Code)

### [--------------Demo APK 下载地址---------------](https://github.com/CarGuo/GSYVideoPlayer/releases)

<a id="dependencies"></a>

## 一、使用依赖

| 接入方式 | 17.0.0 发布后沿用的坐标 |
| --- | --- |
| [Maven Central](#maven-central) | `io.github.carguo:gsyvideoplayer:17.0.0` |
| [GitHub Packages](#github-packages) | `com.shuyu:gsyvideoplayer:17.0.0` |
| [JitPack](#jitpack) | `com.github.CarGuo.GSYVideoPlayer:gsyvideoplayer:v17.0.0` |

已有工程按原渠道选用下方 A、B、C 任一组。D 是可选的 Compose 控件。新页面也可以[单独选界面和内核](#install-17)。[全部 20 个模块](doc/DEPENDENCIES.md#artifacts) · [播放第一条视频](#player-17)

优先使用 Maven Central（11.0.0 起）。GitHub Packages 从 9.1.0 起提供，部分早期版本仍需 JitPack。每个应用只选一个来源，所有 GSY 播放器模块保持同一版本。

#### [--- 版本更新说明 --- ](doc/UPDATE_VERSION.md)。

#### [--- 近期播放能力说明 --- ](doc/RECENT_FEATURES.md)。

**v16.0.0** 引入播放会话、请求级缓存隔离和 Compose 输出移交，AAR 内置 R8 规则。升级前请核对 [IJK 初始化回调、请求头和 Google Cast 的迁移方式](doc/UPDATE_VERSION.md#v16)及[原生库清单](doc/IJK_FFMPEG6_NATIVE.md)。

**17.0.0** 的新页面可直接选择一个界面和一个内核。已有项目先检查[破坏性变更](doc/UPDATE_VERSION.md#v17)和[迁移指南](doc/MIGRATION_17.md)。

### v17.0.0 的 ABI 与依赖选择

`gsyvideoplayer` 整包已包含 Java、Exo2 和 `ex_so`。分模块接入 IJK 时，选择 `ex_so` 或所需的独立 ABI 模块；同一 ABI 不要同时引入两套 so。

| 原生模块 | ABI | 本版原生库 |
| --- | --- | --- |
| `gsyvideoplayer-ex_so` | `arm64-v8a` / `armeabi-v7a` / `x86_64` | FFmpeg n6.1.7 + OpenSSL 3.5.10 |
| `gsyvideoplayer-arm64` | `arm64-v8a` | 与 `ex_so` 对应 ABI 相同 |
| `gsyvideoplayer-armv7a` | `armeabi-v7a` | 与 `ex_so` 对应 ABI 相同 |
| `gsyvideoplayer-x64` | `x86_64` | 与 `ex_so` 对应 ABI 相同 |
| `gsyvideoplayer-armv5` / `gsyvideoplayer-x86` | 旧 `armeabi` / `x86` | 仅 16 及更早版本可选，17 已移除 |

新版独立 ABI 模块与 `ex_so` 的格式和协议配置一致。`compose`、`cast`、`aliplay` 仍按需添加；`cast` 要求 API 26，其余核心最低 API 23。编解码配置与构建见 [DECODERS.md](doc/DECODERS.md) 和 [BUILD_SO.md](doc/BUILD_SO.md)。

<a id="maven-central"></a>

### 1、Maven Central 引用（17.0.0，推荐）

在宿主 `settings.gradle` 的仓库列表中保留 `google()` 和 `mavenCentral()`。如需阿里云播放器，再加下方厂商仓库。

#### 在 settings.gradle 中配置仓库

```groovy
dependencyResolutionManagement {
    repositories {
        google()
        mavenCentral()
        // AliPlayer
        // maven { url "https://maven.aliyun.com/repository/public" }
    }
}
```

**在应用模块的 `build.gradle` 的 `dependencies` 中，从 A、B、C 选一组。注释中的可选模块按需启用。**

#### A、直接引入

```groovy
// 整包引入

implementation 'io.github.carguo:gsyvideoplayer:17.0.0'

// 可选 AliPlayer 模式
// implementation 'io.github.carguo:gsyvideoplayer-aliplay:17.0.0'

// DLNA/UPnP 投屏（可选，minSdk 26）
// implementation 'io.github.carguo:gsyvideoplayer-cast:17.0.0'
```

#### B、添加 Java 和需要的 SO

```groovy
implementation 'io.github.carguo:gsyvideoplayer-java:17.0.0'

// 可选 ExoPlayer 模式
// implementation 'io.github.carguo:gsyvideoplayer-exo2:17.0.0'

//可选直接依赖；exo2 已经通过 api 传递 RTMP 模块
// implementation 'io.github.carguo:gsyvideoplayer-rtmp:17.0.0'

//可选 DLNA/UPnP 投屏实现（minSdk 26）；默认播放器不包含 Jetty
// implementation 'io.github.carguo:gsyvideoplayer-cast:17.0.0'

// 可选 AliPlayer 模式
// implementation 'io.github.carguo:gsyvideoplayer-aliplay:17.0.0'

//选择需要的 ABI；不要再同时添加 ex_so
implementation 'io.github.carguo:gsyvideoplayer-arm64:17.0.0'
implementation 'io.github.carguo:gsyvideoplayer-armv7a:17.0.0'
implementation 'io.github.carguo:gsyvideoplayer-x64:17.0.0'
```

#### C、分模块引入三 ABI 原生库

`ex_so` 一次提供三种升级后的 ABI，与 B 中独立模块的编解码能力一致。若只需部分 ABI，选择 B 以减少包体积。

```groovy
implementation 'io.github.carguo:gsyvideoplayer-java:17.0.0'

// 可选 ExoPlayer 模式
// implementation 'io.github.carguo:gsyvideoplayer-exo2:17.0.0'

// 可选 AliPlayer 模式
// implementation 'io.github.carguo:gsyvideoplayer-aliplay:17.0.0'

//三 ABI 的 IJK 原生库
implementation 'io.github.carguo:gsyvideoplayer-ex_so:17.0.0'

```

#### D、Jetpack Compose 支持（可选）

已有 `GSYVideoPlayerView` 和 `rememberGSYPlayerController` 页面可继续使用，宿主需启用 Compose。模块自带 Compose BOM 约束。单独引入 Java 或 Compose 控件不再自动拉入 Media3 和 RTMP。

```groovy
implementation 'io.github.carguo:gsyvideoplayer-compose:17.0.0'
```

参见 [Compose 使用说明](doc/COMPOSE_USE.md)和[测试场景](doc/DEVELOPMENT.md)。在 17 上新建 Compose 页面，也可以直接使用 `ui-compose` 绑定播放会话。

<a id="github-packages"></a>

### 2、GitHub Packages（可选）

已有 15 或 16 的凭据配置可继续使用。首次配置时，在 [GitHub 的 Tokens (classic) 页面](https://github.com/settings/tokens) 选择 **Generate new token (classic)**，填写用途、设置有效期，勾选 `read:packages` 后生成。下载包无需写入权限。参见 [GitHub 令牌管理](https://docs.github.com/zh/authentication/keeping-your-account-and-data-secure/managing-your-personal-access-tokens) 和 [Gradle 仓库认证](https://docs.github.com/zh/packages/working-with-a-github-packages-registry/working-with-the-gradle-registry)。

将仓库配置加入 `settings.gradle` 的 `dependencyResolutionManagement.repositories`。按以下优先级任选一对用户名和令牌，避免把真实值写入项目文件、命令行或日志。

1. 个人 `~/.gradle/gradle.properties` 中的 `githubReadUser` 和 `githubReadToken`。
2. 环境变量 `GITHUB_READ_USER` 和 `GITHUB_READ_TOKEN`。
3. GitHub Actions 中的 `GITHUB_ACTOR` 和 `GITHUB_TOKEN`。工作流仓库需要有目标包的读取权限，并将令牌传给 Gradle 步骤的环境变量。

```groovy
maven {
    url = uri('https://maven.pkg.github.com/carguo/GSYVideoPlayer')
    content { includeGroup('com.shuyu') }
    credentials {
        username = providers.gradleProperty('githubReadUser')
            .orElse(providers.environmentVariable('GITHUB_READ_USER'))
            .orElse(providers.environmentVariable('GITHUB_ACTOR')).orNull
        password = providers.gradleProperty('githubReadToken')
            .orElse(providers.environmentVariable('GITHUB_READ_TOKEN'))
            .orElse(providers.environmentVariable('GITHUB_TOKEN')).orNull
    }
}
```

#### A、直接引入

```groovy
// 整包引入
implementation 'com.shuyu:gsyvideoplayer:17.0.0'

// 可选 AliPlayer 模式
// implementation 'com.shuyu:gsyvideoplayer-aliplay:17.0.0'

// DLNA/UPnP 投屏（可选，minSdk 26）
// implementation 'com.shuyu:gsyvideoplayer-cast:17.0.0'
```

#### B、添加 Java 和需要的 SO

```groovy
implementation 'com.shuyu:gsyvideoplayer-java:17.0.0'

// 可选 ExoPlayer 模式
// implementation 'com.shuyu:gsyvideoplayer-exo2:17.0.0'

//可选直接依赖；exo2 已经通过 api 传递 RTMP 模块
// implementation 'com.shuyu:gsyvideoplayer-rtmp:17.0.0'

//可选 DLNA/UPnP 投屏实现（minSdk 26）；默认播放器不包含 Jetty
// implementation 'com.shuyu:gsyvideoplayer-cast:17.0.0'

// 可选 AliPlayer 模式
// implementation 'com.shuyu:gsyvideoplayer-aliplay:17.0.0'

//选择需要的 ABI；不要再同时添加 ex_so
implementation 'com.shuyu:gsyvideoplayer-armv7a:17.0.0'
implementation 'com.shuyu:gsyvideoplayer-arm64:17.0.0'
implementation 'com.shuyu:gsyvideoplayer-x64:17.0.0'
```

#### C、分模块引入三 ABI 原生库

`ex_so` 一次提供三种升级后的 ABI，与 B 中独立模块的编解码能力一致。若只需部分 ABI，选择 B 以减少包体积。

```groovy
implementation 'com.shuyu:gsyvideoplayer-java:17.0.0'

// 可选 ExoPlayer 模式
// implementation 'com.shuyu:gsyvideoplayer-exo2:17.0.0'

// 可选 AliPlayer 模式
// implementation 'com.shuyu:gsyvideoplayer-aliplay:17.0.0'

//三 ABI 的 IJK 原生库
implementation 'com.shuyu:gsyvideoplayer-ex_so:17.0.0'

```

#### D、Jetpack Compose 支持（可选）

```groovy
implementation 'com.shuyu:gsyvideoplayer-compose:17.0.0'
```

<a id="jitpack"></a>

### 3、JitPack 引入方法（可选，按标签解析）

请先确认对应标签已构建成功，历史包可能不可用。参见 [#4144](https://github.com/CarGuo/GSYVideoPlayer/issues/4144)：

#### 在 settings.gradle 中配置仓库

```groovy
dependencyResolutionManagement {
    repositories {
        google()
        maven { url 'https://jitpack.io' }
        // AliPlayer
        // maven { url "https://maven.aliyun.com/repository/public" }
        mavenCentral()
    }
}
```

**在应用模块的 `build.gradle` 的 `dependencies` 中，从 A、B、C 选一组。注释中的可选模块按需启用。**

#### A、直接引入

```groovy
// 整包引入

implementation 'com.github.CarGuo.GSYVideoPlayer:gsyvideoplayer:v17.0.0'

// 可选 AliPlayer 模式
// implementation 'com.github.CarGuo.GSYVideoPlayer:gsyvideoplayer-aliplay:v17.0.0'

// DLNA/UPnP 投屏（可选，minSdk 26）
// implementation 'com.github.CarGuo.GSYVideoPlayer:gsyvideoplayer-cast:v17.0.0'
```

#### B、添加 Java 和需要的 SO

```groovy
implementation 'com.github.CarGuo.GSYVideoPlayer:gsyvideoplayer-java:v17.0.0'

// 可选 ExoPlayer 模式
// implementation 'com.github.CarGuo.GSYVideoPlayer:gsyvideoplayer-exo2:v17.0.0'

//可选 DLNA/UPnP 投屏实现（minSdk 26）
// implementation 'com.github.CarGuo.GSYVideoPlayer:gsyvideoplayer-cast:v17.0.0'

// 可选 AliPlayer 模式
// implementation 'com.github.CarGuo.GSYVideoPlayer:gsyvideoplayer-aliplay:v17.0.0'

//选择需要的 ABI；不要再同时添加 ex_so
implementation 'com.github.CarGuo.GSYVideoPlayer:gsyvideoplayer-arm64:v17.0.0'
implementation 'com.github.CarGuo.GSYVideoPlayer:gsyvideoplayer-armv7a:v17.0.0'
implementation 'com.github.CarGuo.GSYVideoPlayer:gsyvideoplayer-x64:v17.0.0'
```

#### C、分模块引入三 ABI 原生库

`ex_so` 一次提供三种升级后的 ABI，与 B 中独立模块的编解码能力一致。若只需部分 ABI，选择 B 以减少包体积。

```groovy
implementation 'com.github.CarGuo.GSYVideoPlayer:gsyvideoplayer-java:v17.0.0'

// 可选 ExoPlayer 模式
// implementation 'com.github.CarGuo.GSYVideoPlayer:gsyvideoplayer-exo2:v17.0.0'

// 可选 AliPlayer 模式
// implementation 'com.github.CarGuo.GSYVideoPlayer:gsyvideoplayer-aliplay:v17.0.0'

//三 ABI 的 IJK 原生库
implementation 'com.github.CarGuo.GSYVideoPlayer:gsyvideoplayer-ex_so:v17.0.0'

```

#### D、Jetpack Compose 支持（可选）

```groovy
implementation 'com.github.CarGuo.GSYVideoPlayer:gsyvideoplayer-compose:v17.0.0'
```

<a id="install-17"></a>

### 4、按需选择界面和内核

以下是新页面的可选组合，示例使用 Maven Central。原来的整包已包含标准控件、Exo2、Media3、系统播放器、IJK 和三种 ABI 的原生库，升级时无需拆包。

#### A、已有标准控件、Builder 或共享管理器

```groovy
dependencies {
    implementation 'io.github.carguo:gsyvideoplayer:17.0.0'
    // implementation 'io.github.carguo:gsyvideoplayer-compose:17.0.0'
    // implementation 'io.github.carguo:gsyvideoplayer-aliplay:17.0.0'
    // implementation 'io.github.carguo:gsyvideoplayer-cast:17.0.0'
}
```

[整包](./gsyVideoPlayer/build.gradle) 公开 Java 控件、Exo2 适配、Media3、系统和 IJK，运行时已带 `ex_so`。不要再添加独立 IJK ABI 包。使用阿里云、投屏和 Compose 时单独选择相应扩展。

#### B、只要 View 和一个内核

```groovy
dependencies {
    implementation 'androidx.activity:activity:1.10.1'
    implementation 'io.github.carguo:gsyvideoplayer-ui:17.0.0'
    implementation 'io.github.carguo:gsyvideoplayer-system:17.0.0'
}
```

下表给出替换最后一行的方案。使用相应工厂创建 `PlaybackController`。[四种内核与协议](doc/ENGINES_17.md) · [独立内核测试宿主](./tests/session-consumer/build.gradle)

| 内核 | 替换后的依赖 | 工厂与附加要求 |
| --- | --- | --- |
| 系统 | `io.github.carguo:gsyvideoplayer-system:17.0.0` | `SystemPlaybackEngine::new`，无需 IJK 原生库 |
| Media3 | `io.github.carguo:gsyvideoplayer-media3:17.0.0` | `Media3Engine::new`，传递引入 RTMP |
| IJK | `io.github.carguo:gsyvideoplayer-ijk:17.0.0` | `IjkPlaybackEngine::new`，另选下一节的原生库 |
| 阿里云 | `io.github.carguo:gsyvideoplayer-ali:17.0.0` | `AliPlaybackEngine::new`，配置厂商仓库与应用授权 |

阿里云使用 `AliyunPlayer:7.20.0-full`。按需在 `repositories` 中加入 `maven { url = uri('https://maven.aliyun.com/repository/public') }`。真实播放需要与包名和签名匹配的[授权](doc/ENGINES_17.md)。

#### C、IJK 只打包需要的 ABI

```groovy
dependencies {
    implementation 'io.github.carguo:gsyvideoplayer-ui:17.0.0'
    implementation 'io.github.carguo:gsyvideoplayer-ijk:17.0.0'
    runtimeOnly 'io.github.carguo:gsyvideoplayer-arm64:17.0.0'
    // runtimeOnly 'io.github.carguo:gsyvideoplayer-armv7a:17.0.0'
    // runtimeOnly 'io.github.carguo:gsyvideoplayer-x64:17.0.0'
}
```

需要三种 ABI 时，将以上所有 `runtimeOnly` 行换成 `runtimeOnly 'io.github.carguo:gsyvideoplayer-ex_so:17.0.0'`。使用 [StandardGSYVideoPlayer](doc/WIDGET.md) 和共享管理器时，可将上面两行 GSY `implementation` 换成 `implementation 'io.github.carguo:gsyvideoplayer-java:17.0.0'`。共享 `PlayerFactory` 未配置时默认选 IJK，`java` 本身不带 IJK 原生库。要直接引用内核类，显式添加对应内核或使用整包。

**17 移除了 `gsyvideoplayer-armv5` 和 `gsyvideoplayer-x86`。** 仍需支持 `armeabi` 或 32 位 `x86` 的项目请先评估替代内核或保留旧版本，不要混装旧 SO。独立包与 `ex_so` 的对应 ABI 相同，详见 [原生库清单](doc/IJK_FFMPEG6_NATIVE.md)。

#### D、原生 Compose 搭配 Media3

```groovy
dependencies {
    implementation 'io.github.carguo:gsyvideoplayer-ui-compose:17.0.0'
    implementation 'io.github.carguo:gsyvideoplayer-media3:17.0.0'
}
```

宿主需启用 Compose。`ui-compose` 提供 `Player`、`PlayerSurface` 和 `rememberPlaybackState`，同时引入 `ui`。使用已有 `GSYVideoPlayerView` 或 `rememberGSYPlayerController` 的页面可在整包上加 `gsyvideoplayer-compose`。[Compose 用法](doc/COMPOSE_USE.md)

<a id="player-17"></a>

#### 接入第一条视频

SDK 最低 API 23，集成可选投屏的 Demo 最低 API 26。下面用系统播放器和 AndroidX Activity。依赖按上面的 B 组配置。

使用 AndroidX Activity 宿主。以下布局保存为 `res/layout/activity_video.xml`，在 `res/raw/test.mp4` 放一段本地视频。

```xml
<com.shuyu.gsyvideoplayer.ui.PlayerView
    xmlns:android="http://schemas.android.com/apk/res/android"
    android:id="@+id/video"
    android:layout_width="match_parent"
    android:layout_height="220dp" />
```

```java
import android.os.Bundle;
import androidx.activity.ComponentActivity;
import com.shuyu.gsyvideoplayer.core.PlaybackController;
import com.shuyu.gsyvideoplayer.core.PlaybackItem;
import com.shuyu.gsyvideoplayer.system.SystemPlaybackEngine;
import com.shuyu.gsyvideoplayer.ui.PlayerView;

public final class VideoActivity extends ComponentActivity {
    private PlayerView view;
    private PlaybackController session;

    @Override protected void onCreate(Bundle savedState) {
        super.onCreate(savedState);
        setContentView(R.layout.activity_video);
        view = findViewById(R.id.video);
        session = new PlaybackController.Builder(this, SystemPlaybackEngine::new)
            .withAudioFocus().build();
        view.setController(session);
        String url = "android.resource://" + getPackageName() + "/" + R.raw.test;
        session.setMediaItem(new PlaybackItem("intro", url));
        session.play();
    }

    @Override protected void onDestroy() {
        view.setController(null);
        session.close();
        super.onDestroy();
    }
}
```

在应用清单声明 `android.permission.INTERNET` 后才能使用网络源。需要播放自己的视频时替换 `url`。让控件管理前后台切换，保留用户手动暂停的选择。

| 需求 | 模块与入口 |
| --- | --- |
| Compose 播放和自定义控件 | [`ui-compose` 的 Player、PlayerSurface 和 overlay](doc/COMPOSE_USE.md) |
| 标准播放器和内置全屏 | [`java` 的 StandardGSYVideoPlayer](doc/WIDGET.md) |
| 仅接入一个内核 | [`system`、`ijk`、`media3` 或 `ali`](doc/ENGINES_17.md) |
| 管理预加载与离线下载 | [FeedEngineFactory](doc/SHORT_VIDEO.md) · [OfflineMediaStore](doc/CACHE.md) |
| 迁移已有工程 | [模块与 ABI](doc/DEPENDENCIES.md) · [公开 API 迁移](doc/MIGRATION_17.md) |

### 5、已有控件的全局切换支持

独立创建的 `PlaybackController` 使用构造时传入的工厂。下面的全局设置适用于已有控件和共享管理器。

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

// 切换绘制模式，三选一
// GSYVideoType.setRenderType(GSYVideoType.SURFACE);
// GSYVideoType.setRenderType(GSYVideoType.GLSURFACE);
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
 **接口文档** | [Wiki 首页](https://github.com/CarGuo/GSYVideoPlayer/wiki) · [首次播放](https://github.com/CarGuo/GSYVideoPlayer/wiki/Start) · [从 15 / 16 升级](https://github.com/CarGuo/GSYVideoPlayer/wiki/Migration) · [示例与源码](https://github.com/CarGuo/GSYVideoPlayer/wiki/Examples)
 **问题集锦入口**    | ***[--- 问题集锦 - 入口（大部分你遇到的问题都在这里解决） ](doc/QUESTION.md)***
 编码格式          | **[--- IJK so文件配置格式说明](https://github.com/CarGuo/GSYVideoPlayer/blob/master/doc/DECODERS.md)**
 编译自定义SO       | **[--- IJKPlayer编译自定义SO - 入口](doc/BUILD_SO.md)**
 版本更新说明        | **[--- 版本更新说明 - 入口](doc/UPDATE_VERSION.md)**
 **17 迁移** | [破坏性变更与迁移步骤](doc/MIGRATION_17.md) · [20 个模块与坐标](doc/DEPENDENCIES.md#artifacts) · [按内核选协议](doc/ENGINES_17.md)
 **播放场景** | [短视频与预加载](doc/SHORT_VIDEO.md) · [全屏与多实例](doc/WINDOWS.md) · [字幕与预览](doc/RECENT_FEATURES.md) · [投屏](doc/CAST_TEST_PLAYBOOK.md)
 **回归与排障** | [Demo 索引](doc/DEMO_COVERAGE_17.md) · [回归项目](doc/REGRESSION_17.md) · [测试工程](doc/DEVELOPMENT.md)
 compileSdk 太高 | --- **[#3514](https://github.com/CarGuo/GSYVideoPlayer/issues/3514)**

<a id="player-architecture"></a>

### 播放架构与模块结构

[架构详解](doc/ARCHITECTURE.md) · [短视频列表接入](doc/SHORT_VIDEO.md) · [运行效果](#player-gallery) · [Code Wiki](https://codewiki.google/github.com/carguo/gsyvideoplayer)

#### 播放命令走哪条路径

控制器持有播放意图、当前媒体、状态与输出。内核工厂创建对应的实现。Media3 直接处理自己的媒体源，System、IJK 和 Ali 共用异步驱动接口。广告与投屏挂到当前会话，自定义输出和弹幕属于界面层。

**已有 View 和 Compose 调用**也经过同一个控制层。共享管理器将当前选定的播放器与缓存交给 `ManagerPlaybackEngine`。需要多路播放时，为每个会话显式提供工厂。[查看迁移步骤](doc/MIGRATION_17.md)

```mermaid
flowchart TD
    A[PlayerView] --> C[PlaybackController]
    B[Compose Player] --> C
    V[GSYVideoManager] --> C
    C --> D[PlaybackEngine]
    C --> E[AdSchedule]
    C --> F[CastRoute]
    D --> G[Media3Engine]
    D --> H[NativePlaybackEngine]
    H --> I[System]
    H --> J[IJK]
    H --> K[AliPlayer]
    D --> M[ManagerPlaybackEngine]
    M --> H
    M --> P[IPlayerManager]
```

#### 哪些模块需要一起引入

图中箭头表示主要依赖。直接接入时选择一个 UI 和一个内核。聚合包为已有公开 API 同时提供 `exo_player2` 适配模块，使用 `Media3Engine` 的新页面可以单独依赖 `media3`。

```mermaid
flowchart TD
    A[ui-compose] --> B[ui]
    B --> C[core]
    D[media3] --> C
    D --> E[rtmp]
    F[system] --> G[proxy_cache]
    H[ijk] --> G
    I[ali] --> G
    G --> C
    J[cast] --> C
```

#### 控件回调与播放会话

页面订阅时会立即收到当前状态。换源后，异步任务先核对 `selection`，避免把上一条视频的回调显示在新页面。解绑时只关闭自己的订阅。

```mermaid
sequenceDiagram
    participant UI as 页面
    participant C as PlaybackController
    participant E as PlaybackEngine
    UI->>C: addObserver(observer)
    C-->>UI: onStateChanged(state)
    UI->>C: setMediaItem(item)
    C->>E: select(item, index, playWhenReady)
    E-->>C: 播放事件
    C-->>UI: onStateChanged(state)
    UI->>C: subscription.close()
```

#### 换到全屏后，谁继续播放

新窗口交付自己的 Surface。旧窗口退出时只归还原来的 Surface，视频继续使用同一个控制器。

```mermaid
sequenceDiagram
    participant A as 原窗口
    participant C as PlaybackController
    participant B as 新窗口
    participant E as PlaybackEngine
    A->>C: setSurface(A)
    C->>E: setSurface(A)
    B->>C: setForeground(B, true)
    B->>C: setSurface(B)
    C->>E: setSurface(B)
    A->>C: detachSurface(A)
    A->>C: setForeground(A, false)
    Note over C,E: 继续使用 B
```

#### 切换内核后怎样预加载

`FeedEngineFactory` 先检查播放内核是否实现 `PreloadingEngine`。自定义内核也遵循这个约定。

```mermaid
flowchart TD
    A[FeedEngineFactory] --> B{PreloadingEngine}
    B -->|已实现| C["Media3Engine.forFeed"]
    B -->|未实现| D["System / IJK / Ali"]
    C --> E["内核管理媒体源和预加载缓冲"]
    D --> F["准备一个独立的静音实例"]
    F --> G["停稳后交付前台输出"]
```

#### 竖滑到下一条

`FeedEngineFactory` 允许四种内核共用一次选择和一条候选。Media3 使用内核预加载，其他内核用一个独立的静音候选暂停准备。内存紧张、直播、单条内容或网络策略不允许时关闭预加载。候选准备成功和新页实际出画需要分开验证。

```mermaid
flowchart TD
    A["当前视频已出首帧"] --> B{"允许预加载"}
    B -->|否| C["取消候选"]
    B -->|是| D["准备一条候选"]
    D --> E{"停稳页命中候选"}
    E -->|是| F["接管候选"]
    E -->|否| G["取消候选并打开目标"]
    F --> H["核对新页首帧和纹理"]
    G --> H
```

#### 缓存与严格离线

边播边存使用 `cache(true)`。需要断网播放时，先检查 `OfflineMediaStore.supports`，在工作线程下载并确认 `READY`，再以 `offlineOnly(true)` 打开同一个请求。账号或鉴权信息变化时应重新检查。

```mermaid
flowchart TD
    A[PlaybackItem] --> B{"直播"}
    B -->|是| C["直连媒体源"]
    B -->|否| D{"内核与请求类型"}
    D -->|Media3| E[Media3OfflineStore]
    D -->|System / IJK / Ali| F[ProxyOfflineStore]
    E --> G["检查缓存和下载索引"]
    F --> H["检查完整的渐进式文件"]
```

[架构图与分层](doc/ARCHITECTURE.md) · [扩展新内核](doc/EXTENSIONS.md) · [状态、首帧和异常](doc/EVENTS.md) · [缓存边界](doc/CACHE.md)

**仍使用 16.0.0 时**，直播清单可能过期，建议关闭该 HLS 直播源的播放缓存。

#### 控件继承与 Compose 宿主

已有控件按下面的继承关系扩展。新页面的 `PlayerView` 和 Compose `Player` 可以直接绑定控制器，无需继承标准控件。

```mermaid
flowchart TD
    A[FrameLayout] --> B[GSYTextureRenderView]
    B --> C[GSYVideoView]
    C --> D[GSYVideoControlView]
    D --> E[GSYBaseVideoPlayer]
    E --> F[GSYVideoPlayer]
    F --> G[StandardGSYVideoPlayer]
    G --> H[NormalGSYVideoPlayer]
    G --> I[GSYComposeHostPlayer]
```

#### Gradle 工程与发布产物

`app` 构建 Demo APK。下图是 17 整包直接引用的六个模块。虚线代表运行时依赖。

```mermaid
flowchart TD
    A[gsyvideoplayer] --> B[java]
    A --> C[exo2]
    A --> D[media3]
    A --> E[system]
    A --> F[ijk]
    A -.-> G[ex_so]
    G --> H["arm64-v8a / armeabi-v7a / x86_64"]
```

<a id="player-gallery"></a>

## 四、运行效果

<a id="short-video"></a>

### 17.0.0 · 竖滑短视频、标准 View 与 Compose

在 Demo 首页点 **竖滑短视频 · 预加载**。上下滑动换片，轻点暂停，长按 2 倍速。点右上角仪表查看首帧耗时与下一条的准备状态，在播放设置里切换 Media3、系统播放器、IJK 或已授权的阿里云播放器。

[短视频操作与接入](doc/SHORT_VIDEO.md) · [竖滑页面源码](app/src/main/java/com/example/gsyvideoplayer/compose/host/VerticalShortVideoComposeActivity.kt) · [预加载与切换](app/src/main/java/com/example/gsyvideoplayer/compose/host/ShortFeedPlayback.kt)

| 标准 View | Compose | 竖滑 |
| --- | --- | --- |
| [![标准 View 的本地播放](img/readme/v17-view.webp)](img/readme/v17-view.webp) | [![Compose 播放界面](img/readme/v17-compose.webp)](img/readme/v17-compose.webp) | [![竖滑播放页面](img/readme/v17-feed.webp)](img/readme/v17-feed.webp) |

标准 View 和 Compose 页面可以更换内核、切换媒体与音轨。竖滑页可以播放内置样片，也能加载自己的 HTTP(S) 列表。图中是本地样片，网络延迟和直播表现要单独测试。

[完整 Demo 索引](doc/DEMO_COVERAGE_17.md) · [广告、弹幕和滤镜](doc/EFFECTS.md) · [投屏](doc/CAST_TEST_PLAYBOOK.md) · [多实例与小窗](doc/WINDOWS.md)

**更多 17 示例**　[Compose 两种控件](app/src/main/java/com/example/gsyvideoplayer/session/ComposeWidgetsActivity.kt) · [滚动自动播放、详情与画中画](app/src/main/java/com/example/gsyvideoplayer/session/ListDetailActivity.kt) · [截图、GIF、预览、字幕和特效](app/src/main/java/com/example/gsyvideoplayer/session/ToolkitActivity.kt)

使用已安装的 Android 工具链，在工程根目录构建 Demo。

```sh
./gradlew -Pandroid.builder.sdkDownload=false :app:assembleDebug
```

### 播放控件与交互

下表把保留的真机动图按功能放在一起。点击缩略图可查看原图。录制时使用 16 的控件，17 的页面和操作以 [Demo 索引](doc/DEMO_COVERAGE_17.md) 为准。

| 画面比例与镜像 | 列表播放 | 全屏与详情 | 小窗与旋转 |
| --- | --- | --- | --- |
| <a href="./img/11.gif"><img src="./img/readme/v16-11.webp" alt="画面比例与镜像" width="194"></a> | <a href="./img/22.gif"><img src="./img/readme/v16-22.webp" alt="列表播放" width="194"></a> | <a href="./img/33.gif"><img src="./img/readme/v16-33.webp" alt="全屏与详情" width="194"></a> | <a href="./img/44.gif"><img src="./img/readme/v16-44.webp" alt="小窗与旋转" width="194"></a> |

| 弹幕 | GL 滤镜 | 模糊填充 | 拖动预览 |
| --- | --- | --- | --- |
| <a href="./img/55.gif"><img src="./img/readme/v16-55.webp" alt="弹幕" width="194"></a> | <a href="./img/09.gif"><img src="./img/readme/v16-09.webp" alt="GL 滤镜" width="194"></a> | <a href="./img/99.png"><img src="./img/readme/v16-99.webp" alt="模糊填充" width="194"></a> | <a href="./img/07.gif"><img src="./img/readme/v16-07.webp" alt="拖动预览" width="194"></a> |

#### 拖动进度条预览

[![拖动进度条查看对应时间的缩略图](./img/readme/v16-07.webp)](./img/07.gif)

16 版预览示例使用 WebVTT 缩略图轨道实现预览，不再对原视频做客户端批量抽帧。VTT 可以指向独立图片，也可以指向雪碧图坐标，例如：

```text
WEBVTT

00:00:00.000 --> 00:00:01.000
160p-00001.jpg#xywh=0,0,284,160
```

17 的「播放器扩展示例」页用 [ToolkitPreviews](app/src/main/java/com/example/gsyvideoplayer/session/ToolkitPlayer.kt) 读取 [test.vtt](app/src/main/assets/preview/test.vtt)。用 `GSYVideoPreviewVttParser` 将索引解析成 `GSYVideoPreviewProvider`，拖动时按毫秒查询 `GSYVideoPreviewFrame`，再按坐标裁剪缩略图。

维护 16 的项目仍可参考 [PreViewGSYVideoPlayer](https://github.com/CarGuo/GSYVideoPlayer/blob/v16.0.0/app/src/main/java/com/example/gsyvideoplayer/video/PreViewGSYVideoPlayer.java#L204) 的 `setPreviewVttUrl(String)` 方法。

<a id="original-demos"></a>

### 经典交互动图

保留早期版本的列表转场、横竖屏与特效动图，方便维护自定义控件时参考。

| 画面比例与镜像 | 列表播放 | 全屏与详情 | 小窗与旋转 |
| --- | --- | --- | --- |
| <a href="./img/readme/original-11.webp"><img src="./img/readme/original-11.webp" alt="画面比例与镜像" width="194"></a> | <a href="./img/readme/original-22.webp"><img src="./img/readme/original-22.webp" alt="列表播放" width="194"></a> | <a href="./img/readme/original-33.webp"><img src="./img/readme/original-33.webp" alt="全屏与详情" width="194"></a> | <a href="./img/readme/original-44.webp"><img src="./img/readme/original-44.webp" alt="小窗与旋转" width="194"></a> |

| 弹幕 | GL 滤镜 | 模糊填充 | 拖动预览 |
| --- | --- | --- | --- |
| <a href="./img/readme/original-55.webp"><img src="./img/readme/original-55.webp" alt="弹幕" width="194"></a> | <a href="./img/readme/original-09.webp"><img src="./img/readme/original-09.webp" alt="GL 滤镜" width="194"></a> | <a href="./img/readme/original-99.webp"><img src="./img/readme/original-99.webp" alt="模糊填充" width="194"></a> | <a href="./img/readme/original-07.webp"><img src="./img/readme/original-07.webp" alt="拖动预览" width="194"></a> |

<a id="versions"></a>

## 五、近期版本

### v17.0.0（待发布，破坏性更新）

**升级前先看 [15 / 16 → 17 迁移指南](doc/MIGRATION_17.md) 和 [完整变更](doc/UPDATE_VERSION.md#v17)。**

- **依赖**　只引入 `gsyvideoplayer-cast` 的项目如需标准控件，请显式加整包或 `gsyvideoplayer-java`。IJK 移除 `armv5`、`x86` 分包，整包运行时引入 `ex_so`。请核对目标 ABI，避免重复打包。
- **行为**　`AnimatedGifEncoder.setTransparent(-1)` 现在指定白色透明。需要关闭透明色时改用 `clearTransparent()`。从 15 升级还需检查 [16 的请求头和 IJK 初始化回调](doc/UPDATE_VERSION.md#v16)。
- **架构**　已有标准控件和管理器继续可用。新页面可以用 `PlaybackController` 统一处理播放队列、焦点、窗口移交与扩展，按页面选择内核。
- **短视频与缓存**　Media3 预加载媒体源，System、IJK 和 Ali 可准备一个静音候选。将预加载、边播边存和严格离线分别控制。
- **内核**　IJK 修复部分小米设备起播时切换 SoundTouch 可能卡住的问题。阿里云播放器升级到 `7.20.0-full`，需配置应用授权。

### v16.0.0 (2026-12-27)

- Compose 的 `setSeekOnStart` 只对一次起播生效。Builder 显式指定的参数覆盖控制器的对应设置，未指定的参数沿用控制器设置。
- 阿里云播放器的 `getNetSpeed()` 统一返回每秒字节数（B/s）。IJK 修复了读取已声明长度的 `content://` 管道时因无法定位而失败的问题。
- 成套更新 [IJK 三个原生库](doc/IJK_FFMPEG6_NATIVE.md)。沿用 FFmpeg n6.1.7 与 OpenSSL 3.5.10，修复循环等待过长、HTTP 断流误重播与 SoundTouch 整数溢出。
- 完成基于 `v15.0.0` 的会话级重构（`PlaybackSession`、`PlaybackSnapshot`、`setPlaybackFactories`、自定义 Looper `-193` 释放回执、相对音量与焦点衰减策略）。
- 隔离代理/播放/下载缓存目录（`gsy-proxy-v2`、`exo-v2`、`gsy-download-v2`），强化 ETag/Range/分块校验、严格离线 MP4 导出验证与 64 MiB GIF 暂存预算回滚。
- `gsyvideoplayer-exo2` 仅在运行时引入 `media3-cast`，保留原版 Cast Framework 22.1.0。直接调用 Google Cast API 的宿主要显式声明对应 SDK。详见[宿主编译矩阵](https://github.com/CarGuo/GSYVideoPlayer/blob/v16.0.0/doc/COMPOSE_USE.md#宿主编译矩阵)和[开发记录](doc/DEVELOPMENT.md)。

### v15.0.0 (2026-12-16)

- **IJK** 的 arm64-v8a、armeabi-v7a 和 x86_64 升级到 FFmpeg n6.1.7 与 OpenSSL 3.5.10。请成套更新 player、SDL 和 FFmpeg。
- 保留 RTSP 建连阶段的重定向处理，修复 AudioTrack 重开时因大缓冲导致的无声，以及小幅时间戳抖动引发的 SoundTouch 反复刷新。
- 无后缀 HLS 播放列表请返回 `application/vnd.apple.mpegurl`。带旋转信息的 MP4/MOV 请保持 `find_stream_info=1`。详见 [15.0.0 迁移说明](doc/UPDATE_VERSION.md#v15)。

[完整版本历史](doc/UPDATE_VERSION.md)

## 六、关于Issues

[问题反馈](https://github.com/CarGuo/GSYVideoPlayer/issues)

```
提问题前可先查阅上方文档和说明，请在Demo中复现问题。

问题说明：

1、说明那个Demo中哪个页面。
2、问题显现和重现步骤。
3、提供可公开复现的流地址或样片和截图，移除令牌、签名和个人信息。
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

下表按 17 构建出的 Release AAR 统计。最后一列是所有原生库解压后的总大小，实际安装体积取决于 ABI 拆分和压缩方式。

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

项目采用 [Apache License 2.0](LICENSE)。感谢 [IJKPlayer](https://github.com/CarGuo/ijkplayer)、[AndroidX Media](https://github.com/androidx/media)、[AndroidVideoCache](https://github.com/danikula/AndroidVideoCache) 和早期 Jiecao 播放器的工作。分发时请核对[第三方组件及原生库声明](doc/IJK_FFMPEG6_NATIVE.md)。

```
请参看IJKPlayer和AndroidVideoCache相关协议。
项目最开始是从jiecao过来的，改着改着直接重构了。
偶尔有一变量和方法名可能还有点jiaozi的影子，但是基本是一个新项目。
```
