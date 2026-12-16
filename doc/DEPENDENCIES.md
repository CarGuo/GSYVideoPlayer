# 托管方式

**[Click to see the English version](DEPENDENCIES_EN.md)**

目前有三种托管方式：

- MavenCentral : 11.0.0 版本以后才有，所有基类包都发布托管在这里
- Github Package ： 9.1.0 版本开始才有， 但是 11.0.0 之前， GSYIjkJava 的基础依赖还是在托管在 jitpack
- Jitpack IO ：依然会发布，但是存在托管平台随机丢包

### v15.0.0 的 ABI 与依赖选择

`gsyvideoplayer` 整包已包含 Java、Exo2 和 `ex_so`。分模块接入 IJK 时，选择 `ex_so` 或所需的独立 ABI 模块；同一 ABI 不要同时引入两套 so。

| 原生模块 | ABI | 本版原生库 |
| --- | --- | --- |
| `gsyvideoplayer-ex_so` | `arm64-v8a` / `armeabi-v7a` / `x86_64` | FFmpeg n6.1.7 + OpenSSL 3.5.10 |
| `gsyvideoplayer-arm64` | `arm64-v8a` | 与 `ex_so` 对应 ABI 相同 |
| `gsyvideoplayer-armv7a` | `armeabi-v7a` | 与 `ex_so` 对应 ABI 相同 |
| `gsyvideoplayer-x64` | `x86_64` | 与 `ex_so` 对应 ABI 相同 |
| `gsyvideoplayer-armv5` / `gsyvideoplayer-x86` | 旧 `armeabi` / `x86` | 历史库，未升级到 FFmpeg 6，仅旧架构项目按需使用 |

新版独立 ABI 模块与 `ex_so` 的格式/协议配置一致，不再按“普通版不支持 MPEG，扩展版才支持”选择。`compose`、`cast`、`aliplay` 仍按需添加；`cast` 要求 API 26，其余核心最低 API 23。编解码配置与构建见 [DECODERS.md](DECODERS.md) 和 [BUILD_SO.md](BUILD_SO.md)。

从 14.1.0 升级时请统一使用 `15.0.0`，检查应用的 `jniLibs` 是否残留旧库。每个 ABI 的三个 IJK 库按未压缩大小合计，ARM64 增加约 2.56 MiB，ARMv7 增加约 0.08 MiB，x86_64 增加约 1.35 MiB。实际下载增量取决于压缩与 ABI 拆分。详见[哈希清单](IJK_FFMPEG6_NATIVE.md)和[迁移说明](UPDATE_VERSION.md#v1500-2026-12-16)。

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

// 可选 DLNA/UPnP 投屏（API 26）
implementation 'io.github.carguo:gsyvideoplayer-cast:15.0.0'
```

#### B、添加java和你想要的so支持：

```groovy
 implementation 'io.github.carguo:gsyvideoplayer-java:15.0.0'

 //是否需要ExoPlayer模式
 implementation 'io.github.carguo:gsyvideoplayer-exo2:15.0.0'

 //可选直接依赖；exo2 已经通过 api 传递 RTMP 模块
 implementation 'io.github.carguo:gsyvideoplayer-rtmp:15.0.0'

 //可选投屏实现；不投屏不要添加（该模块真实 minSdk 为 26）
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

```groovy
 implementation 'io.github.carguo:gsyvideoplayer-compose:15.0.0'
```

`gsyvideoplayer-compose` 依赖 `gsyvideoplayer-java`，如果需要 ExoPlayer / AliPlayer / 指定 IJK so，仍按上面的方式额外引入对应模块。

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

**你可以选择下面三种的其中一种，在module下的build.gradle添加。**

#### A、直接引入

```groovy
 //完整版引入
 implementation 'com.shuyu:gsyvideoplayer:15.0.0'


 //是否需要AliPlayer模式
 implementation 'com.shuyu:gsyvideoplayer-aliplay:15.0.0'

// 可选 DLNA/UPnP 投屏（API 26）
implementation 'com.shuyu:gsyvideoplayer-cast:15.0.0'
```

#### B、添加java和你想要的so支持：

```groovy
 implementation 'com.shuyu:gsyvideoplayer-java:15.0.0'

 //是否需要ExoPlayer模式
 implementation 'com.shuyu:gsyvideoplayer-exo2:15.0.0'

 //可选直接依赖；exo2 已经通过 api 传递 RTMP 模块
 implementation 'com.shuyu:gsyvideoplayer-rtmp:15.0.0'

 //可选投屏实现；不投屏不要添加（该模块真实 minSdk 为 26）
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

// 可选 DLNA/UPnP 投屏（API 26）
implementation 'com.github.CarGuo.GSYVideoPlayer:gsyvideoplayer-cast:v15.0.0'
```

#### B、添加java和你想要的so支持：

```groovy
 implementation 'com.github.CarGuo.GSYVideoPlayer:gsyvideoplayer-java:v15.0.0'

 //是否需要ExoPlayer模式
 implementation 'com.github.CarGuo.GSYVideoPlayer:gsyvideoplayer-exo2:v15.0.0'

 //可选投屏实现；不投屏不要添加（该模块真实 minSdk 为 26）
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

## 投屏（DLNA/UPnP）依赖

从 13.2.1 起，协议无关的 `CastCapability` / `CastProvider` / `CastSession` SPI 保留在
`gsyvideoplayer-java`，jUPnP/Jetty 和默认 DLNA 实现迁入独立发布的
`gsyvideoplayer-cast`。默认播放器依赖不再传递 jUPnP/Jetty。

依赖坐标（Maven Central）：

```groovy
dependencies {
    implementation 'io.github.carguo:gsyvideoplayer:15.0.0'
    implementation 'io.github.carguo:gsyvideoplayer-cast:15.0.0'
}
```

不需要再手动声明 jUPnP 或 Jetty；`gsyvideoplayer-cast` 的 POM 会统一传递兼容版本。

注意事项：

- 最低版本：默认 `gsyvideoplayer` 受 Media3 1.10.1 约束，最低为 API 23；显式添加投屏 module 后，Jetty 9.4.53 将真实下限提高到 API 26。
- 网络权限：接收端和发送端需要 `INTERNET`、`ACCESS_WIFI_STATE`、`CHANGE_WIFI_MULTICAST_STATE`、`ACCESS_NETWORK_STATE`。同一 Wi-Fi 局域网内 SSDP 才能发现设备。
- Android 独立进程：Demo 的 `Loopback Receiver` 在独立 `:dlna` 进程，避免 jUPnP static 状态污染主进程；下游自集成时可参考 [DevReceiverService](../app/src/main/java/com/example/gsyvideoplayer/cast/DevReceiverService.java)。
- Android 13+ 需要给内部广播加 `RECEIVER_NOT_EXPORTED`，参考 [CastReceiverManager](../app/src/main/java/com/example/gsyvideoplayer/video/manager/CastReceiverManager.java)。
- 悬浮窗接收端需要 `SYSTEM_ALERT_WINDOW` 权限，正式集成建议改成 `Activity` 或 `Surface` 呈现，不必沿用悬浮窗。
- 不需要投屏就不要引入 `gsyvideoplayer-cast`；核心 SPI 仍可用于接入其他投屏 Provider。

更多能力目标与测试判据见 [CAST_FEATURE_PLAN.md](CAST_FEATURE_PLAN.md) 与 [CAST_TEST_PLAYBOOK.md](CAST_TEST_PLAYBOOK.md)。
