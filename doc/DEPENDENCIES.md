# GSYVideoPlayer 17 接入与依赖

[English](DEPENDENCIES_EN.md) · [项目首页](../README_CN.md) · [文档目录](GSYVIDEO_PLAYER_PROJECT_INFO.md)

> **17.0.0 是破坏性更新。** 从 15 或 16 升级时，继续使用的模块只改版本号，保留原仓库、组名和模块名。若使用 `gsyvideoplayer-armv5` 或 `gsyvideoplayer-x86`，先处理已移除的 ABI。播放行为和自定义内核的变化见 [迁移指南](MIGRATION_17.md) 和 [版本变更](UPDATE_VERSION.md)。

[版本与仓库](#install) · [按场景选模块](#modules) · [第一条视频](#first-video) · [全部 20 个坐标](#artifacts) · [GitHub Packages 与 JitPack](#repositories)

<a id="install"></a>

## 17.0.0 升级与首次接入

下表和示例是 **17.0.0 发布后的写法**。请在原渠道确认版本可下载后再升级，发布前可继续使用 [16.0.0](https://github.com/CarGuo/GSYVideoPlayer/blob/v16.0.0/README_CN.md)。

| 原渠道 | 17.0.0 整包坐标 | 升级操作 |
| --- | --- | --- |
| [Maven Central](https://central.sonatype.com/artifact/io.github.carguo/gsyvideoplayer) | `io.github.carguo:gsyvideoplayer:17.0.0` | 版本改为 `17.0.0` |
| [GitHub Packages](#github-packages) | `com.shuyu:gsyvideoplayer:17.0.0` | 保留已有读取配置，版本改为 `17.0.0` |
| [JitPack](#jitpack) | `com.github.CarGuo.GSYVideoPlayer:gsyvideoplayer:v17.0.0` | 标签构建成功且依赖可解析后使用 `v17.0.0` |

每个应用的 `gsyvideoplayer*` 模块使用同一渠道、同一版本。原本按模块引入的项目不必改成整包。IJK 的 Java 绑定 `io.github.carguo:gsyijkjava:1.0.0` 有独立版本，由 Gradle 传递引入。

**首次接入推荐 Maven Central。** 将以下仓库并入宿主 `settings.gradle`，已有配置可跳过。基础模块最低 API 23，投屏和集成投屏的 Demo 最低 API 26。本仓库使用 `compileSdk 36`。

```groovy
dependencyResolutionManagement {
    repositories {
        google()
        mavenCentral()
    }
}
```

<a id="modules"></a>

## 17 按场景选模块

在应用 `build.gradle` 中任选一组。以下以 Maven Central 为例，使用其他渠道时沿用上表对应的组名和版本格式。可选功能按需取消注释。

### 已有标准控件、Builder 或共享管理器

```groovy
dependencies {
    implementation 'io.github.carguo:gsyvideoplayer:17.0.0'
    // implementation 'io.github.carguo:gsyvideoplayer-compose:17.0.0'
    // implementation 'io.github.carguo:gsyvideoplayer-aliplay:17.0.0'
    // implementation 'io.github.carguo:gsyvideoplayer-cast:17.0.0'
}
```

[整包](../gsyVideoPlayer/build.gradle) 公开 Java 控件、Exo2 适配、Media3、系统和 IJK，运行时已带 `ex_so`。不要再添加独立 IJK ABI 包。使用阿里云、投屏和 Compose 时单独选择相应扩展。

### 已按 Java 控件和原生库分包接入

```groovy
dependencies {
    implementation 'io.github.carguo:gsyvideoplayer-java:17.0.0'
    // implementation 'io.github.carguo:gsyvideoplayer-exo2:17.0.0'
    // implementation 'io.github.carguo:gsyvideoplayer-aliplay:17.0.0'
    // implementation 'io.github.carguo:gsyvideoplayer-compose:17.0.0'
    // implementation 'io.github.carguo:gsyvideoplayer-cast:17.0.0'
    runtimeOnly 'io.github.carguo:gsyvideoplayer-ex_so:17.0.0'
}
```

`gsyvideoplayer-java` 提供 [StandardGSYVideoPlayer](WIDGET.md) 和共享管理器。共享 `PlayerFactory` 未配置时默认选 IJK，`java` 本身不含 IJK 原生库。已有独立 ABI 依赖时保留原来的行并更新版本，跳过这里的 `ex_so`。已使用 `exo2` 或 `aliplay` 的项目可以保留原有适配器。若在代码中直接引用具体内核类，添加对应内核模块。

单独使用 `java` 或 `compose` 时默认不引入 Media3 或 RTMP。整包通过 `exo2` 引入它们。RTMP 提供 `arm64-v8a`、`armeabi-v7a` 和 `x86_64` 三种 ABI。若 IJK 只选一种 ABI，同时启用 RTMP，请让宿主的 ABI 过滤范围与实际支持的原生库一致。

### 从 15 或 16 迁移列表请求头

`ListVideoUtil.setMapHeadData` 沿用 16 的单次语义，下一次调用 `startPlay` 就消耗该设置，即使请求被拒绝。15 的列表若需要多条视频复用同一组请求头，可显式指定一个 HTTP(S) 源。只有协议、主机和有效端口都匹配时才会复用。

```java
list.setListHeadersForOrigin("https://media.example.org", headers);
list.startPlay("https://media.example.org/one.mp4");
list.startPlay("https://media.example.org/two.mp4");
list.setMapHeadData(null);
list.startPlay("https://media.example.org/public.mp4");
list.setListHeadersForOrigin(null, null);
```

前两条复用请求头，第三条显式跳过一次，最后一行清除列表默认值。切换账号时调用 `releaseVideoPlayer()`，同时清理待用的单次请求头和列表默认值。

### 只要 View 和一个内核

```groovy
dependencies {
    implementation 'androidx.activity:activity:1.10.1'
    implementation 'io.github.carguo:gsyvideoplayer-ui:17.0.0'
    implementation 'io.github.carguo:gsyvideoplayer-system:17.0.0'
}
```

下表给出替换最后一行的方案。使用相应工厂创建 `PlaybackController`。[四种内核与协议](ENGINES_17.md)

| 内核 | 替换后的依赖 | 工厂与附加要求 |
| --- | --- | --- |
| 系统 | `io.github.carguo:gsyvideoplayer-system:17.0.0` | `SystemPlaybackEngine::new`，无需 IJK 原生库 |
| Media3 | `io.github.carguo:gsyvideoplayer-media3:17.0.0` | `Media3Engine::new`，传递引入 RTMP |
| IJK | `io.github.carguo:gsyvideoplayer-ijk:17.0.0` | `IjkPlaybackEngine::new`，另选下一节的原生库 |
| 阿里云 | `io.github.carguo:gsyvideoplayer-ali:17.0.0` | `AliPlaybackEngine::new`，配置厂商仓库与应用授权 |

阿里云使用 `AliyunPlayer:7.20.0-full`。按需在 `repositories` 中加入 `maven { url = uri('https://maven.aliyun.com/repository/public') }`。真实播放需要与包名和签名匹配的[授权](ENGINES_17.md)。

### IJK 只打包需要的 ABI

```groovy
dependencies {
    implementation 'io.github.carguo:gsyvideoplayer-ui:17.0.0'
    implementation 'io.github.carguo:gsyvideoplayer-ijk:17.0.0'
    runtimeOnly 'io.github.carguo:gsyvideoplayer-arm64:17.0.0'
    // runtimeOnly 'io.github.carguo:gsyvideoplayer-armv7a:17.0.0'
    // runtimeOnly 'io.github.carguo:gsyvideoplayer-x64:17.0.0'
}
```

需要三种 ABI 时，将以上所有 `runtimeOnly` 行换成 `runtimeOnly 'io.github.carguo:gsyvideoplayer-ex_so:17.0.0'`。

**17 移除了 `gsyvideoplayer-armv5` 和 `gsyvideoplayer-x86`。** 仍需支持 `armeabi` 或 32 位 `x86` 的项目请先评估替代内核或保留旧版本，不要混装旧 SO。独立包与 `ex_so` 的对应 ABI 相同，详见 [原生库清单](IJK_FFMPEG6_NATIVE.md)。

### 原生 Compose 搭配 Media3

```groovy
dependencies {
    implementation 'io.github.carguo:gsyvideoplayer-ui-compose:17.0.0'
    implementation 'io.github.carguo:gsyvideoplayer-media3:17.0.0'
}
```

宿主需启用 Compose。`ui-compose` 提供 `Player`、`PlayerSurface` 和 `rememberPlaybackState`，同时引入 `ui`。使用已有 `GSYVideoPlayerView` 或 `rememberGSYPlayerController` 的页面可在整包上加 `gsyvideoplayer-compose`。[Compose 用法](COMPOSE_USE.md)

<a id="first-video"></a>

## 用系统播放器播放第一条视频

以下示例使用上面的 View 和系统内核。网络源需要在应用清单中声明 `android.permission.INTERNET`。将布局保存为 `res/layout/activity_video.xml`，在 `res/raw/test.mp4` 放一段本地视频。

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

需要播放自己的视频时替换 `url`。`PlayerView` 会根据宿主生命周期、可见性和输出状态接管前台播放。切到后台时无需改写用户是否暂停的选择。解绑和关闭在主线程执行。

<a id="artifacts"></a>

## 17 的全部模块与发布名

| 工程模块 | Maven artifactId | 用途 |
| --- | --- | --- |
| [`gsyVideoPlayer`](../gsyVideoPlayer/gradle.properties) | `gsyvideoplayer` | 标准控件与多内核整包 |
| [`gsyVideoPlayer-core`](../gsyVideoPlayer-core/gradle.properties) | `gsyvideoplayer-core` | 控制器、状态、请求、扩展与离线接口 |
| [`gsyVideoPlayer-ui`](../gsyVideoPlayer-ui/gradle.properties) | `gsyvideoplayer-ui` | View、视频输出与覆盖层 |
| [`gsyVideoPlayer-ui-compose`](../gsyVideoPlayer-ui-compose/gradle.properties) | `gsyvideoplayer-ui-compose` | 原生 Compose 界面 |
| [`gsyVideoPlayer-system`](../gsyVideoPlayer-system/gradle.properties) | `gsyvideoplayer-system` | Android 系统播放器 |
| [`gsyVideoPlayer-media3`](../gsyVideoPlayer-media3/gradle.properties) | `gsyvideoplayer-media3` | Media3 播放、流缓存和下载 |
| [`gsyVideoPlayer-ijk`](../gsyVideoPlayer-ijk/gradle.properties) | `gsyvideoplayer-ijk` | IJK 驱动，另配原生库 |
| [`gsyVideoPlayer-ali`](../gsyVideoPlayer-ali/gradle.properties) | `gsyvideoplayer-ali` | 阿里云独立驱动 |
| [`gsyVideoPlayer-base`](../gsyVideoPlayer-base/gradle.properties) | `gsyvideoplayer-base` | 管理器与缓存接口 |
| [`gsyVideoPlayer-java`](../gsyVideoPlayer-java/gradle.properties) | `gsyvideoplayer-java` | 标准控件与共享管理器 |
| [`gsyVideoPlayer-compose`](../gsyVideoPlayer-compose/gradle.properties) | `gsyvideoplayer-compose` | 已有 Compose 页面和控制器 |
| [`gsyVideoPlayer-exo_player2`](../gsyVideoPlayer-exo_player2/gradle.properties) | `gsyvideoplayer-exo2` | 基于 Media3 的原 Exo2 API |
| [`gsyVideoPlayer-aliplay`](../gsyVideoPlayer-aliplay/gradle.properties) | `gsyvideoplayer-aliplay` | 原阿里云管理器接口 |
| [`gsyVideoPlayer-proxy_cache`](../gsyVideoPlayer-proxy_cache/gradle.properties) | `gsyvideoplayer-androidvideocache` | 渐进点播缓存代理 |
| [`gsyVideoPlayer-rtmp`](../gsyVideoPlayer-rtmp/gradle.properties) | `gsyvideoplayer-rtmp` | RTMP 传输 |
| [`gsyVideoPlayer-cast`](../gsyVideoPlayer-cast/gradle.properties) | `gsyvideoplayer-cast` | DLNA / UPnP，API 26 起 |
| [`gsyVideoPlayer-ex_so`](../gsyVideoPlayer-ex_so/gradle.properties) | `gsyvideoplayer-ex_so` | 三种 ABI 的 IJK 原生库 |
| [`gsyVideoPlayer-armv64`](../gsyVideoPlayer-armv64/gradle.properties) | `gsyvideoplayer-arm64` | IJK `arm64-v8a` |
| [`gsyVideoPlayer-armv7a`](../gsyVideoPlayer-armv7a/gradle.properties) | `gsyvideoplayer-armv7a` | IJK `armeabi-v7a` |
| [`gsyVideoPlayer-x86_64`](../gsyVideoPlayer-x86_64/gradle.properties) | `gsyvideoplayer-x64` | IJK `x86_64` |

<a id="repositories"></a>

## GitHub Packages 与 JitPack

保留 `google()`、`mavenCentral()` 解析 AndroidX 等第三方依赖。以下仓库只需添加自己使用的一个，已有配置可跳过。

<a id="github-packages"></a>

### GitHub Packages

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

在应用 `build.gradle` 中沿用 `com.shuyu`。以下为发布后的整包示例，按模块接入时保留原模块名。

```groovy
dependencies {
    implementation 'com.shuyu:gsyvideoplayer:17.0.0'
    // implementation 'com.shuyu:gsyvideoplayer-compose:17.0.0'
    // implementation 'com.shuyu:gsyvideoplayer-aliplay:17.0.0'
    // implementation 'com.shuyu:gsyvideoplayer-cast:17.0.0'
}
```

<a id="jitpack"></a>

### JitPack

在 `dependencyResolutionManagement.repositories` 中加入下列仓库。JitPack 使用带 `v` 的标签。下方坐标沿用历史格式，请等 [JitPack](https://jitpack.io/#CarGuo/GSYVideoPlayer) 的 `v17.0.0` 标签构建成功并确认所需依赖可解析后再用。部分历史构建可能不可用，详见 [#4144](https://github.com/CarGuo/GSYVideoPlayer/issues/4144)。

```groovy
maven {
    url = uri('https://jitpack.io')
    content { includeGroup('com.github.CarGuo.GSYVideoPlayer') }
}
```

在应用 `build.gradle` 中使用以下整包模板。按模块接入时仍使用原来的模块名。

```groovy
dependencies {
    implementation 'com.github.CarGuo.GSYVideoPlayer:gsyvideoplayer:v17.0.0'
    // implementation 'com.github.CarGuo.GSYVideoPlayer:gsyvideoplayer-compose:v17.0.0'
    // implementation 'com.github.CarGuo.GSYVideoPlayer:gsyvideoplayer-aliplay:v17.0.0'
    // implementation 'com.github.CarGuo.GSYVideoPlayer:gsyvideoplayer-cast:v17.0.0'
}
```

### 检查 Release 包

将命令中的 `app` 替换为实际应用模块名。

```sh
./gradlew :app:dependencies --configuration releaseRuntimeClasspath
```

确认所有 `gsyvideoplayer*` 依赖来自同一组、同一版本。若使用 IJK，再检查目标设备安装包的 `lib/<ABI>/` 下是否各有一份 `libijkplayer.so`、`libijksdl.so` 和 `libijkffmpeg.so`。发现重复时移除多余依赖，避免用 `pickFirst` 掩盖版本冲突。

[迁移步骤](MIGRATION_17.md) · [测试与验收](DEVELOPMENT.md) · [内核选择](ENGINES_17.md)
