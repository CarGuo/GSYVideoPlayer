[![GSYVideoPlayer](./img/readme/logo.webp)](./img/home_logo.png)

**[中文文档](README_CN.md)** · [Dependencies](#dependencies) · [Changelog](#versions) · [Migration](doc/MIGRATION_17_EN.md) · [Demos](#player-gallery) · [Architecture](#player-architecture) · [Widget gallery](#original-demos) · [English Wiki](https://github.com/CarGuo/GSYVideoPlayer/wiki/Home-EN) · [中文 Wiki](https://github.com/CarGuo/GSYVideoPlayer/wiki)

## Supports [IJKPlayer](https://github.com/CarGuo/ijkplayer), [Media3(EXOPlayer2)](https://github.com/androidx/media), MediaPlayer, AliPlayer, implementing a multi-functional video player. (Please read the following instructions carefully, most questions can be answered below).

> **17.0.0 contains breaking changes and has not been published yet.** Keep your repository and dependency coordinates. Once released, update all GSY modules to `17.0.0`. The current release is [16.0.0](https://github.com/CarGuo/GSYVideoPlayer/releases/tag/v16.0.0).
>
> View, builder and Compose entry points remain available. Review the [15 / 16 → 17 migration guide](doc/MIGRATION_17_EN.md) for casting, retired ABIs, GIF transparency and custom engines.

## * HarmonyOS version [openharmony-tpc/GSYVideoPlayer](https://gitcode.com/openharmony-tpc/openharmony_tpc_samples/tree/master/GSYVideoPlayer)

> ## If cloning is too slow or images are not visible, you can try to synchronize from the following addresses
> - **GitCode** https://gitcode.com/ZuoYueLiang/GSYVideoPlayer
> - **Gitee**：https://gitee.com/CarGuo/GSYVideoPlayer

 Type          | Function
-------------|-------------------------------------------------------------------------------------------------------------------------------------------------
 **Cache** | **Progressive HTTP(S) streams can use [AndroidVideoCache](https://github.com/danikula/AndroidVideoCache). Media3 uses SimpleCache. See [streaming cache, preloading and offline downloads](doc/CACHE_EN.md).**
 **Protocols** | **HTTP(S), HLS, RTSP, RTMP and DASH for on-demand or live playback, depending on [engine and device](doc/ENGINES_17_EN.md). See [IJK codecs and protocols](doc/DECODERS_EN.md) for H.263, H.264, H.265 and MPEG.**
 **Filters**      | **Basic filters, watermarks, multi-screen playback, multi-pass Gaussian/pyramid blur, Bloom, LUT grading, beauty, Glitch, CRT and analog-TV interference. [Details](doc/RECENT_FEATURES_EN.md).**
 **Frame images**      | **Video first frame, video frame screenshots, composed player screenshots including UI, and video to gif function.**
 **Playback**      | **List playback, continuous list playback, gravity rotation and manual rotation, video's own rotation attribute, fast and slow playback, network video loading speed.**
 **Screen**      | **Adjust display ratio: default, 16:9, 4:3, fill; rotate screen angle during playback (0,90,180,270); mirror rotation.**
 **Short video** | **[Vertical feed Demo](#short-video) with engine switching, preloading, hold for 2× and first-frame timing. [Integration](doc/SHORT_VIDEO_EN.md)**
 **Playback control** | **[PlaybackController](doc/USE_EN.md) manages the queue, audio focus and output for [View](doc/DEPENDENCIES_EN.md), [Compose](doc/COMPOSE_USE_EN.md) and existing widgets.**
 **Kernel**      | **IJKPlayer, Media3(EXOPlayer), MediaPlayer, AliPlayer switching, custom kernel**
 **Layout**      | **Full screen and non-full screen two sets of layout switching, pure playback support without any operation controls, barrage function, inherited custom any layout.**
 **Playback**      | **Singleton playback, multiple simultaneous playback, video list sliding automatic playback, seamless playback of list switching detail pages.**
 **Window**      | **Small window, small window playback in multiple windows (including desktop).**
 **Ads**      | **Opening ads, skip ad support, interstitial ad function.**
 **Subtitles**      | **Unified external subtitle overlay supports SRT/WebVTT across IJK, Media3(EXOPlayer), and MediaPlayer; Media3 embedded cues can bridge to the same UI.**
 **Dash** | **Media3 supports DASH and HLS. Available tracks depend on the source and the engine.**
 **Stream**  | **Supports metadata playback**
 **Adapt 16k**  | **ex_so and arm64/x64 adapt to 16K Page Size**
 **openssl** | **Currently ex_so and arm64/armv7a/x64 all use OpenSSL 3.5.10**
 **FFmpeg**  | **Currently ex_so and arm64/armv7a/x64 (arm64-v8a / armeabi-v7a / x86_64) all use FFmpeg n6.1.7**
 **FFmpeg**  | **Currently ex_so and arm64/armv7a/x64 (arm64-v8a / armeabi-v7a / x86_64) all support G711a(pcm_alaw)**
 **Cast** | **Optional DLNA/UPnP via `gsyvideoplayer-cast` (API 26+). In 17, [CastRoute](doc/CAST_TEST_PLAYBOOK_EN.md) connects to the session. The cast artifact no longer includes the standard widgets.**
 **More** | **Multiple source URLs, adaptive HLS / DASH tracks, [keep the last frame](doc/KEEP_LAST_FRAME_EN.md) and [WebVTT seek previews](doc/RECENT_FEATURES_EN.md).**
 **Customization**     | **Customizable rendering layer, custom management layer, custom playback layer (control layer), custom cache layer.**
 **Foldables** | **Foldable and multi-window layouts. [17 examples](doc/WINDOWS_EN.md) include playlists, concurrent players, floating windows, TV, foldables and Web.**

[![Maven Central Version](https://img.shields.io/maven-central/v/io.github.carguo/gsyvideoplayer)](https://central.sonatype.com/artifact/io.github.carguo/gsyvideoplayer)
[![JitPack](https://jitpack.io/v/CarGuo/GSYVideoPlayer.svg)](https://jitpack.io/#CarGuo/GSYVideoPlayer)
[![Github Actions](https://github.com/CarGuo/GSYVideoPlayer/workflows/CI/badge.svg)](https://github.com/CarGuo/GSYVideoPlayer/actions)

[![GitHub stars](https://img.shields.io/github/stars/CarGuo/GSYVideoPlayer.svg)](https://github.com/CarGuo/GSYVideoPlayer/stargazers)
[![GitHub forks](https://img.shields.io/github/forks/CarGuo/GSYVideoPlayer.svg)](https://github.com/CarGuo/GSYVideoPlayer/network)
[![GitHub issues](https://img.shields.io/github/issues/CarGuo/GSYVideoPlayer.svg)](https://github.com/CarGuo/GSYVideoPlayer/issues)
[![GitHub License](https://img.shields.io/badge/License-Apache_2.0-blue.svg)](https://github.com/CarGuo/GSYVideoPlayer/blob/master/LICENSE)

[![Star](https://gitcode.com/ZuoYueLiang/GSYVideoPlayer/star/badge.svg)](https://gitcode.com/ZuoYueLiang/GSYVideoPlayer/overview)
![AndroidX Media](https://img.shields.io/github/v/release/androidx/media?label=media)

| Official Account | Juejin                                                          | Zhihu                                        | CSDN                                    | Jianshu
|---------|-------------------------------------------------------------|-------------------------------------------|-----------------------------------------|----------------------------------------------|
| GSYTech | [Click me](https://juejin.im/user/582aca2ba22b9d006b59ae68/posts) | [Click me](https://www.zhihu.com/people/carguo) | [Click me](https://blog.csdn.net/ZuoYueLiang) | [Click me](https://www.jianshu.com/u/6e613846e1ea)

![GSYTech](https://img.cdn.guoshuyu.cn/WeChat-Code)

### [--------------Demo APK Download Address---------------](https://github.com/CarGuo/GSYVideoPlayer/releases)

<a id="dependencies"></a>

## I. Using Dependencies

| Channel | Coordinates to use after the 17.0.0 release |
| --- | --- |
| [Maven Central](#maven-central) | `io.github.carguo:gsyvideoplayer:17.0.0` |
| [GitHub Packages](#github-packages) | `com.shuyu:gsyvideoplayer:17.0.0` |
| [JitPack](#jitpack) | `com.github.CarGuo.GSYVideoPlayer:gsyvideoplayer:v17.0.0` |

Keep your current channel and choose A, B or C below. D adds optional Compose widgets. New screens can [select a UI and an engine](#install-17). [All 20 artifacts](doc/DEPENDENCIES_EN.md#artifacts) · [Play a first video](#player-17)

Use Maven Central for releases from 11.0.0 onwards. GitHub Packages started at 9.1.0. Some early releases require JitPack. Keep all GSY player artifacts on one version from a single repository.

#### [--- Version Update Instructions --- ](doc/UPDATE_VERSION_EN.md).

#### [--- Recent Playback Features --- ](doc/RECENT_FEATURES_EN.md).

**v16.0.0** introduces playback sessions, request-scoped caches, Compose output handoff and bundled R8 rules. Review the [IJK callback, headers and Google Cast migration guide](doc/UPDATE_VERSION_EN.md#v16) and [native manifest](doc/IJK_FFMPEG6_NATIVE.md) before upgrading.

**17.0.0** lets new screens select a UI and an engine independently. Check the [breaking changes](doc/UPDATE_VERSION_EN.md#v17) and [migration guide](doc/MIGRATION_17_EN.md) before upgrading.

### ABI and dependency selection in v17.0.0

The `gsyvideoplayer` aggregate already includes Java, Exo2 and `ex_so`. For modular IJK setup, choose `ex_so` or the required standalone ABI modules; do not include two native sets for the same ABI.

| Native artifact | ABI | Native libraries in this release |
| --- | --- | --- |
| `gsyvideoplayer-ex_so` | `arm64-v8a` / `armeabi-v7a` / `x86_64` | FFmpeg n6.1.7 + OpenSSL 3.5.10 |
| `gsyvideoplayer-arm64` | `arm64-v8a` | Identical to the matching `ex_so` tuple |
| `gsyvideoplayer-armv7a` | `armeabi-v7a` | Identical to the matching `ex_so` tuple |
| `gsyvideoplayer-x64` | `x86_64` | Identical to the matching `ex_so` tuple |
| `gsyvideoplayer-armv5` / `gsyvideoplayer-x86` | Legacy `armeabi` / `x86` | Available in older releases only. Removed in 17 |

Migrated standalone modules and `ex_so` share codec/protocol configuration. Choose by ABI and package size. Add `compose`, `cast` and `aliplay` only as needed; `cast` requires API 26, while the core requires API 23. See [DECODERS_EN.md](doc/DECODERS_EN.md) and [BUILD_SO_EN.md](doc/BUILD_SO_EN.md).

<a id="maven-central"></a>

### 1. Maven Central · 17.0.0 (recommended)

Keep `google()` and `mavenCentral()` in the host `settings.gradle`. Add the vendor repository below if you use AliPlayer.

#### Configure repositories in settings.gradle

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

**Choose A, B or C in the app module’s `dependencies` block. Uncomment only the optional modules you need.**

#### A. Aggregate dependency

```groovy
// Aggregate artifact

implementation 'io.github.carguo:gsyvideoplayer:17.0.0'

// Optional AliPlayer integration
// implementation 'io.github.carguo:gsyvideoplayer-aliplay:17.0.0'

// Optional DLNA/UPnP casting (optional, minSdk 26)
// implementation 'io.github.carguo:gsyvideoplayer-cast:17.0.0'
```

#### B. Java widgets with selected ABIs

```groovy
implementation 'io.github.carguo:gsyvideoplayer-java:17.0.0'

// Optional ExoPlayer integration
// implementation 'io.github.carguo:gsyvideoplayer-exo2:17.0.0'

//Optional direct RTMP module; exo2 already exposes it transitively
// implementation 'io.github.carguo:gsyvideoplayer-rtmp:17.0.0'

//Optional DLNA/UPnP cast implementation (minSdk 26); the default player does not include Jetty
// implementation 'io.github.carguo:gsyvideoplayer-cast:17.0.0'

// Optional AliPlayer integration
// implementation 'io.github.carguo:gsyvideoplayer-aliplay:17.0.0'

//Select required ABIs; do not also add ex_so
implementation 'io.github.carguo:gsyvideoplayer-arm64:17.0.0'
implementation 'io.github.carguo:gsyvideoplayer-armv7a:17.0.0'
implementation 'io.github.carguo:gsyvideoplayer-x64:17.0.0'
```

#### C. Modular setup with all three migrated ABIs

`ex_so` bundles all three migrated ABIs with the same codec configuration as the standalone modules in B. Select B when only a subset of ABIs is needed.

```groovy
implementation 'io.github.carguo:gsyvideoplayer-java:17.0.0'

// Optional ExoPlayer integration
// implementation 'io.github.carguo:gsyvideoplayer-exo2:17.0.0'

// Optional AliPlayer integration
// implementation 'io.github.carguo:gsyvideoplayer-aliplay:17.0.0'

//IJK native libraries for the three migrated ABIs
implementation 'io.github.carguo:gsyvideoplayer-ex_so:17.0.0'

```

#### D. Jetpack Compose Support (Optional)

Keep using `GSYVideoPlayerView` and `rememberGSYPlayerController` in Compose-enabled hosts. The artifact imports the Compose BOM. The Java and Compose widgets can run without Media3 or RTMP.

```groovy
implementation 'io.github.carguo:gsyvideoplayer-compose:17.0.0'
```

See the [Compose guide](doc/COMPOSE_USE_EN.md) and [test scenarios](doc/DEVELOPMENT_EN.md).

<a id="github-packages"></a>

### 2. GitHub Packages (optional)

Keep the credentials you used for 15 or 16. For a new setup, open [Tokens (classic) on GitHub](https://github.com/settings/tokens), select **Generate new token (classic)**, enter a description, set an expiration date and select `read:packages`. Downloading packages requires no write permission. See [GitHub token management](https://docs.github.com/en/authentication/keeping-your-account-and-data-secure/managing-your-personal-access-tokens) and [Gradle registry authentication](https://docs.github.com/en/packages/working-with-a-github-packages-registry/working-with-the-gradle-registry).

Add this repository to `dependencyResolutionManagement.repositories` in `settings.gradle`. Supply one username and token pair. The example checks these sources in order. Keep credentials out of project files, command lines and logs.

1. `githubReadUser` and `githubReadToken` in your personal `~/.gradle/gradle.properties`.
2. The `GITHUB_READ_USER` and `GITHUB_READ_TOKEN` environment variables.
3. `GITHUB_ACTOR` and `GITHUB_TOKEN` in GitHub Actions. The workflow repository needs read access to the target package. Pass the token to the Gradle step as an environment variable.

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

#### A. Aggregate dependency

```groovy
// Aggregate artifact
implementation 'com.shuyu:gsyvideoplayer:17.0.0'

// Optional AliPlayer integration
// implementation 'com.shuyu:gsyvideoplayer-aliplay:17.0.0'

// Optional DLNA/UPnP casting (optional, minSdk 26)
// implementation 'com.shuyu:gsyvideoplayer-cast:17.0.0'
```

#### B. Java widgets with selected ABIs

```groovy
implementation 'com.shuyu:gsyvideoplayer-java:17.0.0'

// Optional ExoPlayer integration
// implementation 'com.shuyu:gsyvideoplayer-exo2:17.0.0'

//Optional direct RTMP module; exo2 already exposes it transitively
// implementation 'com.shuyu:gsyvideoplayer-rtmp:17.0.0'

//Optional DLNA/UPnP cast implementation (minSdk 26); the default player does not include Jetty
// implementation 'com.shuyu:gsyvideoplayer-cast:17.0.0'

// Optional AliPlayer integration
// implementation 'com.shuyu:gsyvideoplayer-aliplay:17.0.0'

//Select required ABIs; do not also add ex_so
implementation 'com.shuyu:gsyvideoplayer-armv7a:17.0.0'
implementation 'com.shuyu:gsyvideoplayer-arm64:17.0.0'
implementation 'com.shuyu:gsyvideoplayer-x64:17.0.0'
```

#### C. Modular setup with all three migrated ABIs

`ex_so` bundles all three migrated ABIs with the same codec configuration as the standalone modules in B. Select B when only a subset of ABIs is needed.

```groovy
implementation 'com.shuyu:gsyvideoplayer-java:17.0.0'

// Optional ExoPlayer integration
// implementation 'com.shuyu:gsyvideoplayer-exo2:17.0.0'

// Optional AliPlayer integration
// implementation 'com.shuyu:gsyvideoplayer-aliplay:17.0.0'

//IJK native libraries for the three migrated ABIs
implementation 'com.shuyu:gsyvideoplayer-ex_so:17.0.0'

```

#### D. Jetpack Compose Support (Optional)

```groovy
implementation 'com.shuyu:gsyvideoplayer-compose:17.0.0'
```

<a id="jitpack"></a>

### 3. JitPack (optional, by tag)

Check whether the tagged build is available before switching. See [#4144](https://github.com/CarGuo/GSYVideoPlayer/issues/4144):

#### Configure repositories in settings.gradle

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

**Choose A, B or C in the app module’s `dependencies` block. Uncomment only the optional modules you need.**

#### A. Aggregate dependency

```groovy
// Aggregate artifact

implementation 'com.github.CarGuo.GSYVideoPlayer:gsyvideoplayer:v17.0.0'

// Optional AliPlayer integration
// implementation 'com.github.CarGuo.GSYVideoPlayer:gsyvideoplayer-aliplay:v17.0.0'

// Optional DLNA/UPnP casting (optional, minSdk 26)
// implementation 'com.github.CarGuo.GSYVideoPlayer:gsyvideoplayer-cast:v17.0.0'
```

#### B. Java widgets with selected ABIs

```groovy
implementation 'com.github.CarGuo.GSYVideoPlayer:gsyvideoplayer-java:v17.0.0'

// Optional ExoPlayer integration
// implementation 'com.github.CarGuo.GSYVideoPlayer:gsyvideoplayer-exo2:v17.0.0'

//Optional DLNA/UPnP cast implementation (minSdk 26)
// implementation 'com.github.CarGuo.GSYVideoPlayer:gsyvideoplayer-cast:v17.0.0'

// Optional AliPlayer integration
// implementation 'com.github.CarGuo.GSYVideoPlayer:gsyvideoplayer-aliplay:v17.0.0'

//Select required ABIs; do not also add ex_so
implementation 'com.github.CarGuo.GSYVideoPlayer:gsyvideoplayer-arm64:v17.0.0'
implementation 'com.github.CarGuo.GSYVideoPlayer:gsyvideoplayer-armv7a:v17.0.0'
implementation 'com.github.CarGuo.GSYVideoPlayer:gsyvideoplayer-x64:v17.0.0'
```

#### C. Modular setup with all three migrated ABIs

`ex_so` bundles all three migrated ABIs with the same codec configuration as the standalone modules in B. Select B when only a subset of ABIs is needed.

```groovy
implementation 'com.github.CarGuo.GSYVideoPlayer:gsyvideoplayer-java:v17.0.0'

// Optional ExoPlayer integration
// implementation 'com.github.CarGuo.GSYVideoPlayer:gsyvideoplayer-exo2:v17.0.0'

// Optional AliPlayer integration
// implementation 'com.github.CarGuo.GSYVideoPlayer:gsyvideoplayer-aliplay:v17.0.0'

//IJK native libraries for the three migrated ABIs
implementation 'com.github.CarGuo.GSYVideoPlayer:gsyvideoplayer-ex_so:v17.0.0'

```

#### D. Jetpack Compose Support (Optional)

```groovy
implementation 'com.github.CarGuo.GSYVideoPlayer:gsyvideoplayer-compose:v17.0.0'
```

<a id="install-17"></a>

### 4. Choose a UI and an engine

These optional combinations use Maven Central. The aggregate already includes the standard widget, Exo2 adapter, Media3, system and IJK engines, plus native libraries for three ABIs.

#### A. Existing widgets, builders or shared managers

```groovy
dependencies {
    implementation 'io.github.carguo:gsyvideoplayer:17.0.0'
    // implementation 'io.github.carguo:gsyvideoplayer-compose:17.0.0'
    // implementation 'io.github.carguo:gsyvideoplayer-aliplay:17.0.0'
    // implementation 'io.github.carguo:gsyvideoplayer-cast:17.0.0'
}
```

The [aggregate](./gsyVideoPlayer/build.gradle) exposes the Java widget, Exo2 adapter, Media3, system and IJK engines. It includes `ex_so` at runtime. Avoid adding individual IJK ABI artifacts on top. AliPlayer, casting and Compose are optional additions.

#### B. A View with a single engine

```groovy
dependencies {
    implementation 'androidx.activity:activity:1.10.1'
    implementation 'io.github.carguo:gsyvideoplayer-ui:17.0.0'
    implementation 'io.github.carguo:gsyvideoplayer-system:17.0.0'
}
```

To use another engine, replace the last dependency and supply the corresponding factory when creating `PlaybackController`. [Engine and protocol support](doc/ENGINES_17_EN.md) · [Isolated engine consumer](./tests/session-consumer/build.gradle)

| Engine | Dependency | Factory and requirements |
| --- | --- | --- |
| System | `io.github.carguo:gsyvideoplayer-system:17.0.0` | `SystemPlaybackEngine::new`, no IJK libraries needed |
| Media3 | `io.github.carguo:gsyvideoplayer-media3:17.0.0` | `Media3Engine::new`, includes RTMP transitively |
| IJK | `io.github.carguo:gsyvideoplayer-ijk:17.0.0` | `IjkPlaybackEngine::new`, add native libraries as shown below |
| AliPlayer | `io.github.carguo:gsyvideoplayer-ali:17.0.0` | `AliPlaybackEngine::new`, configure the vendor repository and app license |

The adapter uses `AliyunPlayer:7.20.0-full`. If needed, add `maven { url = uri('https://maven.aliyun.com/repository/public') }` to `repositories`. Playback requires an [AliPlayer license](doc/ENGINES_17_EN.md) matching your package name and signing certificate.

#### C. IJK with selected ABIs

```groovy
dependencies {
    implementation 'io.github.carguo:gsyvideoplayer-ui:17.0.0'
    implementation 'io.github.carguo:gsyvideoplayer-ijk:17.0.0'
    runtimeOnly 'io.github.carguo:gsyvideoplayer-arm64:17.0.0'
    // runtimeOnly 'io.github.carguo:gsyvideoplayer-armv7a:17.0.0'
    // runtimeOnly 'io.github.carguo:gsyvideoplayer-x64:17.0.0'
}
```

For all three ABIs, replace every `runtimeOnly` line above with `runtimeOnly 'io.github.carguo:gsyvideoplayer-ex_so:17.0.0'`. For [StandardGSYVideoPlayer](doc/WIDGET_EN.md) and the shared manager, you can replace both GSY `implementation` lines with `implementation 'io.github.carguo:gsyvideoplayer-java:17.0.0'`. The shared `PlayerFactory` defaults to IJK. The `java` module leaves IJK native libraries to the host. If you reference engine classes directly, declare the corresponding engine module or use the aggregate.

**17 removes `gsyvideoplayer-armv5` and `gsyvideoplayer-x86`.** If you still support `armeabi` or 32-bit `x86`, evaluate another engine or stay on the earlier release. Avoid mixing old native libraries with 17. The individual packages match their ABI in `ex_so`. See the [native library inventory](doc/IJK_FFMPEG6_NATIVE.md).

#### D. Native Compose with Media3

```groovy
dependencies {
    implementation 'io.github.carguo:gsyvideoplayer-ui-compose:17.0.0'
    implementation 'io.github.carguo:gsyvideoplayer-media3:17.0.0'
}
```

Enable Compose in the host. The `ui-compose` module provides `Player`, `PlayerSurface` and `rememberPlaybackState` and includes `ui`. Screens using `GSYVideoPlayerView` or `rememberGSYPlayerController` can add `gsyvideoplayer-compose` to the aggregate. [Compose guide](doc/COMPOSE_USE_EN.md)

<a id="player-17"></a>

#### Play the first video

The SDK requires API 23. The demo includes DLNA and requires API 26. This example uses the system engine with an AndroidX Activity and the dependencies in option B above.

Use an AndroidX Activity host. Save the layout as `res/layout/activity_video.xml` and add a local clip at `res/raw/test.mp4`.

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

Declare `android.permission.INTERNET` for network media. Replace `url` with your media address. The view handles lifecycle transitions and preserves a manual pause.

| Task | Module and entry point |
| --- | --- |
| Compose playback and custom controls | [Player, PlayerSurface and overlay in `ui-compose`](doc/COMPOSE_USE_EN.md) |
| Standard widget with fullscreen | [StandardGSYVideoPlayer in `java`](doc/WIDGET_EN.md) |
| One engine only | [`system`, `ijk`, `media3` or `ali`](doc/ENGINES_17_EN.md) |
| Preloading and offline downloads | [FeedEngineFactory](doc/SHORT_VIDEO_EN.md) · [OfflineMediaStore](doc/CACHE_EN.md) |
| Upgrade an existing app | [Modules and ABIs](doc/DEPENDENCIES_EN.md) · [Public API migration](doc/MIGRATION_17_EN.md) |

### 5. Global defaults for existing widgets

Independent `PlaybackController` instances use the factory supplied at construction. These global defaults apply to the shared manager and existing widgets.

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

// Select one render mode
// GSYVideoType.setRenderType(GSYVideoType.SURFACE);
// GSYVideoType.setRenderType(GSYVideoType.GLSURFACE);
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
 **API documentation** | [Wiki home](https://github.com/CarGuo/GSYVideoPlayer/wiki/Home-EN) · [First playback](https://github.com/CarGuo/GSYVideoPlayer/wiki/Start-EN) · [Upgrade from 15 / 16](https://github.com/CarGuo/GSYVideoPlayer/wiki/Migration-EN) · [Examples](https://github.com/CarGuo/GSYVideoPlayer/wiki/Examples-EN)
 **FAQ Entrance**    | ***[--- FAQ - Entrance (most of the problems you encounter are solved here) ](doc/QUESTION_EN.md)***
 Encoding Format          | **[--- IJK so file configuration format description](https://github.com/CarGuo/GSYVideoPlayer/blob/master/doc/DECODERS_EN.md)**
 Compile Custom SO       | **[--- IJKPlayer Compile Custom SO - Entrance](doc/BUILD_SO_EN.md)**
 Version Update Instructions        | **[--- Version Update Instructions - Entrance](doc/UPDATE_VERSION_EN.md)**
 **Migration to 17** | [Breaking changes and migration](doc/MIGRATION_17_EN.md) · [All 20 artifacts](doc/DEPENDENCIES_EN.md#artifacts) · [Protocols by engine](doc/ENGINES_17_EN.md)
 **Playback scenarios** | [Feed and preloading](doc/SHORT_VIDEO_EN.md) · [Fullscreen and concurrent players](doc/WINDOWS_EN.md) · [Subtitles and previews](doc/RECENT_FEATURES_EN.md) · [Casting](doc/CAST_TEST_PLAYBOOK_EN.md)
 **Tests and troubleshooting** | [Demo index](doc/DEMO_COVERAGE_17_EN.md) · [Regression suites](doc/REGRESSION_17_EN.md) · [Test apps](doc/DEVELOPMENT_EN.md)
 compileSdk too high | --- **[#3514](https://github.com/CarGuo/GSYVideoPlayer/issues/3514)**

<a id="player-architecture"></a>

### Playback architecture and module structure

[Architecture guide](doc/ARCHITECTURE_EN.md) · [Short video feeds](doc/SHORT_VIDEO_EN.md) · [Demos](#player-gallery) · [Code Wiki](https://codewiki.google/github.com/carguo/gsyvideoplayer)

#### How commands reach an engine

The controller owns play intent, selected media, state and output. The factory supplies an engine. Media3 handles its own media sources. System, IJK and Ali share an asynchronous driver contract. Ads and casting attach to a session. Custom outputs and timed comments live in the UI layer.

**Existing View and Compose calls** use the same controller. The shared manager passes the selected player and cache to `ManagerPlaybackEngine`. To run independent sessions, supply a factory for each one. [Migration guide](doc/MIGRATION_17_EN.md)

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

#### Which modules belong together

Arrows show key dependencies. Direct integrations choose one UI and one engine. The aggregate also exposes the `exo_player2` adapter for existing public APIs. New screens using `Media3Engine` can depend on `media3` directly.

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

#### Widget callbacks and playback sessions

Observers receive the current state immediately. Check `selection` before applying an asynchronous result after a media change. Close the screen’s subscription when detaching.

```mermaid
sequenceDiagram
    participant UI as Screen
    participant C as PlaybackController
    participant E as PlaybackEngine
    UI->>C: addObserver(observer)
    C-->>UI: onStateChanged(state)
    UI->>C: setMediaItem(item)
    C->>E: select(item, index, playWhenReady)
    E-->>C: Playback event
    C-->>UI: onStateChanged(state)
    UI->>C: subscription.close()
```

#### Playback during a fullscreen handoff

The incoming window supplies a fresh Surface. The old window returns only its own Surface. Both windows use the same controller.

```mermaid
sequenceDiagram
    participant A as Inline
    participant C as PlaybackController
    participant B as Fullscreen
    participant E as PlaybackEngine
    A->>C: setSurface(A)
    C->>E: setSurface(A)
    B->>C: setForeground(B, true)
    B->>C: setSurface(B)
    C->>E: setSurface(B)
    A->>C: detachSurface(A)
    A->>C: setForeground(A, false)
    Note over C,E: Keep B active
```

#### Preloading across engines

`FeedEngineFactory` checks whether the engine implements `PreloadingEngine`. The same rule applies to custom engines.

```mermaid
flowchart TD
    A[FeedEngineFactory] --> B{PreloadingEngine}
    B -->|Implemented| C["Media3Engine.forFeed"]
    B -->|Other engines| D["System / IJK / Ali"]
    C --> E["Engine manages source and buffer"]
    D --> F["Prepare one muted player"]
    F --> G["Attach output on selection"]
```

#### Swiping to the next video

`FeedEngineFactory` provides one active selection and one candidate for each of the four engines. Media3 uses its preload path. Other engines prepare a separate muted, paused candidate. Disable preloading for live media, single items, memory pressure or disallowed networks. Verify candidate readiness and visible output separately.

```mermaid
flowchart TD
    A["Current first frame"] --> B{"Preload allowed"}
    B -->|No| C["Cancel candidate"]
    B -->|Yes| D["Prepare one candidate"]
    D --> E{"Settled page matches"}
    E -->|Yes| F["Promote candidate"]
    E -->|No| G["Cancel and open target"]
    F --> H["Check frame and texture"]
    G --> H
```

#### Caching and offline playback

Enable streaming cache with `cache(true)`. For offline playback check `OfflineMediaStore.supports`, download on a worker, confirm `READY` and reopen the same request with `offlineOnly(true)`. Recheck availability when account or authorization changes.

```mermaid
flowchart TD
    A[PlaybackItem] --> B{"Live"}
    B -->|Yes| C["Direct source"]
    B -->|No| D{"Engine and source"}
    D -->|Media3| E[Media3OfflineStore]
    D -->|System / IJK / Ali| F[ProxyOfflineStore]
    E --> G["Check cache and index"]
    F --> H["Check complete progressive file"]
```

[Architecture and ownership](doc/ARCHITECTURE_EN.md) · [Implement a new engine](doc/EXTENSIONS_EN.md) · [Events and errors](doc/EVENTS_EN.md) · [Cache boundaries](doc/CACHE_EN.md)

**For 16.0.0** disable playback caching for live HLS to avoid reading a stale playlist.

#### View hierarchy and Compose host

These are the existing widget subclasses. New screens can bind `PlayerView` or the Compose `Player` directly to a controller.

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

#### Gradle projects and artifacts

`app` builds the Demo APK. The 17 aggregate has six direct dependencies. The dotted line marks the runtime dependency.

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

## IV. Running Effect

<a id="short-video"></a>

### 17.0.0 · Vertical feed, View and Compose

Open **Short videos · Preload** from the Demo home screen. Swipe to change clips, tap to pause and hold for 2× speed. Tap the gauge for first-frame timing and the next clip’s readiness. Playback settings let you switch to Media3, Android System, IJK or a licensed AliPlayer.

[Feed integration](doc/SHORT_VIDEO_EN.md) · [Pager source](app/src/main/java/com/example/gsyvideoplayer/compose/host/VerticalShortVideoComposeActivity.kt) · [Preloading and handoff](app/src/main/java/com/example/gsyvideoplayer/compose/host/ShortFeedPlayback.kt)

| View | Compose | Feed |
| --- | --- | --- |
| [![View playing a local video](img/readme/v17-view.webp)](img/readme/v17-view.webp) | [![Compose player](img/readme/v17-compose.webp)](img/readme/v17-compose.webp) | [![Vertical feed](img/readme/v17-feed.webp)](img/readme/v17-feed.webp) |

Switch engines, media and audio tracks in View and Compose. The vertical feed plays local clips or an HTTP(S) playlist. These screenshots use bundled media. Run separate checks for network latency and live streaming.

[Demo index](doc/DEMO_COVERAGE_17_EN.md) · [Ads, comments and filters](doc/EFFECTS_EN.md) · [Casting](doc/CAST_TEST_PLAYBOOK_EN.md) · [Concurrent playback and windows](doc/WINDOWS_EN.md)

**More 17 examples**　[Both Compose widgets](app/src/main/java/com/example/gsyvideoplayer/session/ComposeWidgetsActivity.kt) · [Autoplay, detail and picture-in-picture](app/src/main/java/com/example/gsyvideoplayer/session/ListDetailActivity.kt) · [Capture, GIF, previews, captions and effects](app/src/main/java/com/example/gsyvideoplayer/session/ToolkitActivity.kt)

Build the Demo from the project root with an existing Android toolchain.

```sh
./gradlew -Pandroid.builder.sdkDownload=false :app:assembleDebug
```

### Controls and gestures

Select a thumbnail to open the original recording. These clips show the v16 controls. Use the [17 demo index](doc/DEMO_COVERAGE_17_EN.md) for the current screens and controls.

| Scale and mirror | List playback | Fullscreen and detail | Floating and rotation |
| --- | --- | --- | --- |
| <a href="./img/11.gif"><img src="./img/readme/v16-11.webp" alt="Scale and mirror" width="194"></a> | <a href="./img/22.gif"><img src="./img/readme/v16-22.webp" alt="List playback" width="194"></a> | <a href="./img/33.gif"><img src="./img/readme/v16-33.webp" alt="Fullscreen and detail" width="194"></a> | <a href="./img/44.gif"><img src="./img/readme/v16-44.webp" alt="Floating and rotation" width="194"></a> |

| Comments | GL filters | Blurred fill | Seek preview |
| --- | --- | --- | --- |
| <a href="./img/55.gif"><img src="./img/readme/v16-55.webp" alt="Comments" width="194"></a> | <a href="./img/09.gif"><img src="./img/readme/v16-09.webp" alt="GL filters" width="194"></a> | <a href="./img/99.png"><img src="./img/readme/v16-99.webp" alt="Blurred fill" width="194"></a> | <a href="./img/07.gif"><img src="./img/readme/v16-07.webp" alt="Seek preview" width="194"></a> |

#### Seek previews

[![Preview WebVTT thumbnails while seeking](./img/readme/v16-07.webp)](./img/07.gif)

The 16 sample uses a WebVTT thumbnail track for seek preview instead of extracting many frames from the original video on the client. The VTT can point to separate images or sprite coordinates:

```text
WEBVTT

00:00:00.000 --> 00:00:01.000
160p-00001.jpg#xywh=0,0,284,160
```

In the 17 Demo, [ToolkitPreviews](app/src/main/java/com/example/gsyvideoplayer/session/ToolkitPlayer.kt) reads [test.vtt](app/src/main/assets/preview/test.vtt). `GSYVideoPreviewVttParser` builds a `GSYVideoPreviewProvider`. While scrubbing, look up the `GSYVideoPreviewFrame` for the position in milliseconds and crop the sprite at its coordinates.

For the 16 implementation, see `setPreviewVttUrl(String)` in [PreViewGSYVideoPlayer](https://github.com/CarGuo/GSYVideoPlayer/blob/v16.0.0/app/src/main/java/com/example/gsyvideoplayer/video/PreViewGSYVideoPlayer.java#L204).

<a id="original-demos"></a>

### Classic widget gallery

These earlier transitions, rotations and effects are useful references for custom widget layouts.

| Scale and mirror | List playback | Fullscreen and detail | Floating and rotation |
| --- | --- | --- | --- |
| <a href="./img/readme/original-11.webp"><img src="./img/readme/original-11.webp" alt="Scale and mirror" width="194"></a> | <a href="./img/readme/original-22.webp"><img src="./img/readme/original-22.webp" alt="List playback" width="194"></a> | <a href="./img/readme/original-33.webp"><img src="./img/readme/original-33.webp" alt="Fullscreen and detail" width="194"></a> | <a href="./img/readme/original-44.webp"><img src="./img/readme/original-44.webp" alt="Floating and rotation" width="194"></a> |

| Comments | GL filters | Blurred fill | Seek preview |
| --- | --- | --- | --- |
| <a href="./img/readme/original-55.webp"><img src="./img/readme/original-55.webp" alt="Comments" width="194"></a> | <a href="./img/readme/original-09.webp"><img src="./img/readme/original-09.webp" alt="GL filters" width="194"></a> | <a href="./img/readme/original-99.webp"><img src="./img/readme/original-99.webp" alt="Blurred fill" width="194"></a> | <a href="./img/readme/original-07.webp"><img src="./img/readme/original-07.webp" alt="Seek preview" width="194"></a> |

<a id="versions"></a>

## V. Recent Versions

### v17.0.0 (upcoming, breaking changes)

**Before upgrading, read the [15 / 16 → 17 migration guide](doc/MIGRATION_17_EN.md) and [full changelog](doc/UPDATE_VERSION_EN.md#v17).**

- **Dependencies** Apps using standard widgets through `gsyvideoplayer-cast` must explicitly add the aggregate or `gsyvideoplayer-java`. IJK drops `armv5` and 32-bit `x86`. The aggregate brings in `ex_so` at runtime. Check target ABIs and remove duplicate native libraries.
- **Behavior** `AnimatedGifEncoder.setTransparent(-1)` now makes white transparent. Call `clearTransparent()` to disable transparency. When upgrading from 15, also check [request headers and IJK initialization in 16](doc/UPDATE_VERSION_EN.md#v16).
- **Architecture** Existing widgets and managers remain available. New screens can use `PlaybackController` to own the queue, focus, window handoff and extensions, choosing an engine per screen.
- **Feed and caching** Media3 preloads a media source. System, IJK and Ali can prepare one muted candidate. Preloading, streaming cache and offline playback have separate controls.
- **Engines** The IJK fix prevents a SoundTouch switch from stalling startup on affected Xiaomi phones. AliPlayer now uses `7.20.0-full` and requires an application license.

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
- For extensionless HLS playlists, serve `application/vnd.apple.mpegurl`. Keep `find_stream_info=1` for MP4/MOV rotation metadata. See the [15.0.0 migration notes](doc/UPDATE_VERSION_EN.md#v15).

[Release history](doc/UPDATE_VERSION_EN.md)

## VI. About Issues

[Report an issue](https://github.com/CarGuo/GSYVideoPlayer/issues)

```
Before asking questions, please refer to the documents and instructions above, and reproduce the problem in the Demo.

Problem description:

1. Which page in which Demo.
2. Problem manifestation and reproduction steps.
3. Provide a public test stream or sample and screenshots. Remove tokens, signatures and personal information.
4. Supplementary model and Android version of the problem.
```

## VII. Obfuscation

[Full mode, reflection and JNI](doc/R8_ANALYZER_REPORT.md) · [Architecture](doc/ARCHITECTURE_EN.md)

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

Sizes below are measured from the 17 release AARs. The last column sums the uncompressed native libraries. Installed size depends on ABI splits and compression.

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

This project uses the [Apache License 2.0](LICENSE). Thanks to [IJKPlayer](https://github.com/CarGuo/ijkplayer), [AndroidX Media](https://github.com/androidx/media), [AndroidVideoCache](https://github.com/danikula/AndroidVideoCache) and the original Jiecao player. Review [third-party native component notices](doc/IJK_FFMPEG6_NATIVE.md) before distribution.

```
Please refer to the IJKPlayer and AndroidVideoCache related agreements.
The project started from jiecao, and was refactored after some changes.
Occasionally, some variable and method names may still have a shadow of jiaozi, but it is basically a new project.
```
