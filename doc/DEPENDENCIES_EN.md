# Hosting Methods

**[Click to see the Chinese version](DEPENDENCIES.md)**

There are currently three hosting methods:

- MavenCentral: Available after version 11.0.0, all base class packages are published and hosted here.
- Github Package: Available from version 9.1.0, but before version 11.0.0, the basic dependencies of GSYIjkJava are still hosted on jitpack.
- Jitpack IO: Will continue to be released, but there is a random loss of packages on the hosting platform.

### ABI and dependency selection in v15.0.0

The `gsyvideoplayer` aggregate already includes Java, Exo2 and `ex_so`. For modular IJK setup, choose `ex_so` or the required standalone ABI modules; do not include two native sets for the same ABI.

| Native artifact | ABI | Native libraries in this release |
| --- | --- | --- |
| `gsyvideoplayer-ex_so` | `arm64-v8a` / `armeabi-v7a` / `x86_64` | FFmpeg n6.1.7 + OpenSSL 3.5.10 |
| `gsyvideoplayer-arm64` | `arm64-v8a` | Identical to the matching `ex_so` tuple |
| `gsyvideoplayer-armv7a` | `armeabi-v7a` | Identical to the matching `ex_so` tuple |
| `gsyvideoplayer-x64` | `x86_64` | Identical to the matching `ex_so` tuple |
| `gsyvideoplayer-armv5` / `gsyvideoplayer-x86` | Legacy `armeabi` / `x86` | Historical libraries, not upgraded to FFmpeg 6; explicit legacy use only |

Migrated standalone modules and `ex_so` share codec/protocol configuration. Choose by ABI and package size, rather than the former standard/extended MPEG distinction. Add `compose`, `cast` and `aliplay` only as needed; `cast` requires API 26, while the core requires API 23. See [DECODERS_EN.md](DECODERS_EN.md) and [BUILD_SO_EN.md](BUILD_SO_EN.md).

When upgrading from 14.1.0, align all GSY modules on `15.0.0` and remove any older copies in your app's `jniLibs`. The three uncompressed IJK libraries grew by about 2.56 MiB on ARM64, 0.08 MiB on ARMv7 and 1.35 MiB on x86_64. Download size depends on compression and ABI splits. See the [hash manifest](IJK_FFMPEG6_NATIVE.md) and [migration notes](UPDATE_VERSION_EN.md#v1500-2026-12-16).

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

implementation 'io.github.carguo:gsyvideoplayer:15.0.0'


//Whether AliPlayer mode is needed
implementation 'io.github.carguo:gsyvideoplayer-aliplay:15.0.0'

// Optional DLNA/UPnP cast (API 26)
implementation 'io.github.carguo:gsyvideoplayer-cast:15.0.0'
```

#### B. Add java and the so support you want:

```groovy
 implementation 'io.github.carguo:gsyvideoplayer-java:15.0.0'

 //Whether ExoPlayer mode is needed
 implementation 'io.github.carguo:gsyvideoplayer-exo2:15.0.0'

 //Optional direct RTMP module; exo2 already exposes it transitively
 implementation 'io.github.carguo:gsyvideoplayer-rtmp:15.0.0'

 //Optional cast implementation; omit it when casting is unused (real minSdk: 26)
 implementation 'io.github.carguo:gsyvideoplayer-cast:15.0.0'

 //Whether AliPlayer mode is needed
 implementation 'io.github.carguo:gsyvideoplayer-aliplay:15.0.0'

 //Select required ABIs; do not also add ex_so
 implementation 'io.github.carguo:gsyvideoplayer-arm64:15.0.0'
 implementation 'io.github.carguo:gsyvideoplayer-armv7a:15.0.0'
 implementation 'io.github.carguo:gsyvideoplayer-x64:15.0.0'
```

#### C. Modular setup with all three migrated ABIs

`ex_so` bundles all three migrated ABIs with the same codec configuration as the standalone modules in B. Select B when only a subset of ABIs is needed.

```groovy
 implementation 'io.github.carguo:gsyvideoplayer-java:15.0.0'

 //Whether ExoPlayer mode is needed
 implementation 'io.github.carguo:gsyvideoplayer-exo2:15.0.0'

 //Whether AliPlayer mode is needed
 implementation 'io.github.carguo:gsyvideoplayer-aliplay:15.0.0'

 //IJK native libraries for the three migrated ABIs
 implementation 'io.github.carguo:gsyvideoplayer-ex_so:15.0.0'

```

#### D. Jetpack Compose Support (Optional)

```groovy
 implementation 'io.github.carguo:gsyvideoplayer-compose:15.0.0'
```

`gsyvideoplayer-compose` depends on `gsyvideoplayer-java`; if you need ExoPlayer, AliPlayer, or a specific IJK so package, keep adding the matching module above.

### 2. Github Package Dependency Method (Recommended)

**Since Jitpack often has the problem of random loss of historical packages, a new Github Package dependency method is added. The usage is as follows**:

> However, accessing github package requires a token to access, which is more troublesome, but it is stable.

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

- To generate your own token, you can see: https://docs.github.com/zh/authentication/keeping-your-account-and-data-secure/managing-your-personal-access-tokens

> In theory, it is the avatar in the upper right corner - Settings - Developer Settings - Personal access tokens - tokens (classic) -
> Generate new token (classic) - read:packages
> Remember to choose permanent for the expiration time

**You can choose one of the following three and add it to the build.gradle under the module.**

#### A. Direct Introduction

```groovy
 //Complete version introduction
 implementation 'com.shuyu:gsyvideoplayer:15.0.0'


 //Whether AliPlayer mode is needed
 implementation 'com.shuyu:gsyvideoplayer-aliplay:15.0.0'

// Optional DLNA/UPnP cast (API 26)
implementation 'com.shuyu:gsyvideoplayer-cast:15.0.0'
```

#### B. Add java and the so support you want:

```groovy
 implementation 'com.shuyu:gsyvideoplayer-java:15.0.0'

 //Whether ExoPlayer mode is needed
 implementation 'com.shuyu:gsyvideoplayer-exo2:15.0.0'

 //Optional direct RTMP module; exo2 already exposes it transitively
 implementation 'com.shuyu:gsyvideoplayer-rtmp:15.0.0'

 //Optional cast implementation; omit it when casting is unused (real minSdk: 26)
 implementation 'com.shuyu:gsyvideoplayer-cast:15.0.0'

 //Whether AliPlayer mode is needed
 implementation 'com.shuyu:gsyvideoplayer-aliplay:15.0.0'

 //Select required ABIs; do not also add ex_so
 implementation 'com.shuyu:gsyvideoplayer-armv7a:15.0.0'
 implementation 'com.shuyu:gsyvideoplayer-arm64:15.0.0'
 implementation 'com.shuyu:gsyvideoplayer-x64:15.0.0'
```

#### C. Modular setup with all three migrated ABIs

`ex_so` bundles all three migrated ABIs with the same codec configuration as the standalone modules in B. Select B when only a subset of ABIs is needed.

```groovy
 implementation 'com.shuyu:gsyvideoplayer-java:15.0.0'

 //Whether ExoPlayer mode is needed
 implementation 'com.shuyu:gsyvideoplayer-exo2:15.0.0'


 //Whether AliPlayer mode is needed
 implementation 'com.shuyu:gsyvideoplayer-aliplay:15.0.0'

 //IJK native libraries for the three migrated ABIs
 implementation 'com.shuyu:gsyvideoplayer-ex_so:15.0.0'

```

#### D. Jetpack Compose Support (Optional)

```groovy
 implementation 'com.shuyu:gsyvideoplayer-compose:15.0.0'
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

 implementation 'com.github.CarGuo.GSYVideoPlayer:gsyvideoplayer:v15.0.0'


 //Whether AliPlayer mode is needed
 implementation 'com.github.CarGuo.GSYVideoPlayer:gsyvideoplayer-aliplay:v15.0.0'

// Optional DLNA/UPnP cast (API 26)
implementation 'com.github.CarGuo.GSYVideoPlayer:gsyvideoplayer-cast:v15.0.0'
```

#### B. Add java and the so support you want:

```groovy
 implementation 'com.github.CarGuo.GSYVideoPlayer:gsyvideoplayer-java:v15.0.0'

 //Whether ExoPlayer mode is needed
 implementation 'com.github.CarGuo.GSYVideoPlayer:gsyvideoplayer-exo2:v15.0.0'

 //Optional cast implementation (real minSdk: 26)
 implementation 'com.github.CarGuo.GSYVideoPlayer:gsyvideoplayer-cast:v15.0.0'

 //Whether AliPlayer mode is needed
 implementation 'com.github.CarGuo.GSYVideoPlayer:gsyvideoplayer-aliplay:v15.0.0'

 //Select required ABIs; do not also add ex_so
 implementation 'com.github.CarGuo.GSYVideoPlayer:gsyvideoplayer-arm64:v15.0.0'
 implementation 'com.github.CarGuo.GSYVideoPlayer:gsyvideoplayer-armv7a:v15.0.0'
 implementation 'com.github.CarGuo.GSYVideoPlayer:gsyvideoplayer-x64:v15.0.0'
```

#### C. Modular setup with all three migrated ABIs

`ex_so` bundles all three migrated ABIs with the same codec configuration as the standalone modules in B. Select B when only a subset of ABIs is needed.

```groovy
 implementation 'com.github.CarGuo.GSYVideoPlayer:gsyvideoplayer-java:v15.0.0'

 //Whether ExoPlayer mode is needed
 implementation 'com.github.CarGuo.GSYVideoPlayer:gsyvideoplayer-exo2:v15.0.0'

 //Whether AliPlayer mode is needed
 implementation 'com.github.CarGuo.GSYVideoPlayer:gsyvideoplayer-aliplay:v15.0.0'

 //IJK native libraries for the three migrated ABIs
 implementation 'com.github.CarGuo.GSYVideoPlayer:gsyvideoplayer-ex_so:v15.0.0'

```

## Cast (DLNA/UPnP) Dependencies

Starting with 13.2.1, the protocol-neutral `CastCapability` / `CastProvider` / `CastSession`
SPI remains in `gsyvideoplayer-java`, while jUPnP/Jetty and the default DLNA implementation
live in the independently published `gsyvideoplayer-cast` module. Default player consumers no
longer resolve jUPnP or Jetty.

Maven Central coordinates:

```groovy
dependencies {
    implementation 'io.github.carguo:gsyvideoplayer:15.0.0'
    implementation 'io.github.carguo:gsyvideoplayer-cast:15.0.0'
}
```

Do not declare jUPnP or Jetty manually; the cast POM exposes one tested dependency set.

Notes:

- Minimum SDK: the default `gsyvideoplayer` artifact is constrained to API 23 by Media3 1.10.1. Adding the cast module raises the real minimum to API 26 because of Jetty 9.4.53.
- Network permissions: both sender and receiver need `INTERNET`, `ACCESS_WIFI_STATE`, `CHANGE_WIFI_MULTICAST_STATE`, and `ACCESS_NETWORK_STATE`. Devices only discover each other on the same Wi-Fi LAN via SSDP.
- Android separate process: the demo `Loopback Receiver` runs in a dedicated `:dlna` process to keep jUPnP's static state out of the main process. See [DevReceiverService](../app/src/main/java/com/example/gsyvideoplayer/cast/DevReceiverService.java) when self-integrating.
- Android 13+ requires `RECEIVER_NOT_EXPORTED` for internal broadcasts. See [CastReceiverManager](../app/src/main/java/com/example/gsyvideoplayer/video/manager/CastReceiverManager.java).
- The floating-window receiver requires `SYSTEM_ALERT_WINDOW`. Production integrations should render the incoming stream in an `Activity` or `Surface` instead of a floating window.
- If you do not need casting, omit `gsyvideoplayer-cast`; the core SPI remains available for other providers.

See [CAST_FEATURE_PLAN.md](CAST_FEATURE_PLAN.md) and [CAST_TEST_PLAYBOOK.md](CAST_TEST_PLAYBOOK.md) for the capability goals and pass/fail criteria.
