# GSYVideoPlayer 17 setup and dependencies

[中文](DEPENDENCIES.md) · [Project](../README.md) · [API and examples](GSYVIDEO_PLAYER_PROJECT_INFO_EN.md)

> **17.0.0 introduces breaking changes.** For modules retained from 15 or 16, update only the dependency version. Keep your repository, group and artifact names. If you use `gsyvideoplayer-armv5` or `gsyvideoplayer-x86`, address the removed ABIs first. See the [migration guide](MIGRATION_17_EN.md) and [changelog](UPDATE_VERSION_EN.md) for changes to playback and custom engines.

[Versions and repositories](#install) · [Choose modules](#modules) · [First video](#first-video) · [All 20 artifacts](#artifacts) · [GitHub Packages and JitPack](#repositories)

<a id="install"></a>

## Upgrade or install 17.0.0

The following coordinates and examples are **for use after the 17.0.0 release**. Check that your current channel offers the version before upgrading. Until then, you can keep using [16.0.0](https://github.com/CarGuo/GSYVideoPlayer/blob/v16.0.0/README.md).

| Current channel | 17.0.0 aggregate coordinate | Upgrade |
| --- | --- | --- |
| [Maven Central](https://central.sonatype.com/artifact/io.github.carguo/gsyvideoplayer) | `io.github.carguo:gsyvideoplayer:17.0.0` | Set the version to `17.0.0` |
| [GitHub Packages](#github-packages) | `com.shuyu:gsyvideoplayer:17.0.0` | Keep your read credentials and use `17.0.0` |
| [JitPack](#jitpack) | `com.github.CarGuo.GSYVideoPlayer:gsyvideoplayer:v17.0.0` | Use `v17.0.0` once the tag builds and dependencies resolve |

Use one channel and version for all `gsyvideoplayer*` modules in an app. If you already use individual modules, keep them. The transitive IJK binding `io.github.carguo:gsyijkjava:1.0.0` has its own version.

**For a new integration, use Maven Central.** Merge these repositories into the host's `settings.gradle` if needed. The base SDK requires API 23. Casting and the Demo that includes it require API 26. This project uses `compileSdk 36`.

```groovy
dependencyResolutionManagement {
    repositories {
        google()
        mavenCentral()
    }
}
```

<a id="modules"></a>

## Choose modules for 17

Pick one of these examples for the app's `build.gradle`. The examples use Maven Central. For other channels, keep the group and version format in the table above. Uncomment any optional features you use.

### Existing widgets, builders or shared managers

```groovy
dependencies {
    implementation 'io.github.carguo:gsyvideoplayer:17.0.0'
    // implementation 'io.github.carguo:gsyvideoplayer-compose:17.0.0'
    // implementation 'io.github.carguo:gsyvideoplayer-aliplay:17.0.0'
    // implementation 'io.github.carguo:gsyvideoplayer-cast:17.0.0'
}
```

The [aggregate](../gsyVideoPlayer/build.gradle) exposes the Java widget, Exo2 adapter, Media3, system and IJK engines. It includes `ex_so` at runtime. Avoid adding individual IJK ABI artifacts on top. AliPlayer, casting and Compose are optional additions.

### Java widgets with separate native libraries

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

The `gsyvideoplayer-java` module provides [StandardGSYVideoPlayer](WIDGET_EN.md) and the shared manager. Its shared `PlayerFactory` defaults to IJK. The `java` artifact leaves IJK libraries to the app. If you already select individual ABI artifacts, update their versions and skip `ex_so` here. Apps using `exo2` or `aliplay` can keep those adapters. If your code imports engine classes directly, declare the corresponding engine module.

Neither the `java` nor the `compose` artifact pulls in Media3 or RTMP by default. The aggregate includes them through `exo2`. The RTMP library provides `arm64-v8a`, `armeabi-v7a` and `x86_64`. When you restrict IJK to one ABI and also use RTMP, align the app ABI filters with the native libraries you ship.

### Migrating list headers from 15 or 16

`ListVideoUtil.setMapHeadData` still applies only to the next `startPlay` call, including a rejected request. For the repeated headers used by some 15 lists, opt into a single HTTP(S) origin. The scheme, host and effective port must match.

```java
list.setListHeadersForOrigin("https://media.example.org", headers);
list.startPlay("https://media.example.org/one.mp4");
list.startPlay("https://media.example.org/two.mp4");
list.setMapHeadData(null);
list.startPlay("https://media.example.org/public.mp4");
list.setListHeadersForOrigin(null, null);
```

In this example the first two rows share headers. The third opts out for one request. The last line clears the list defaults. On account changes call `releaseVideoPlayer()` to clear pending and shared headers.

### A View with a single engine

```groovy
dependencies {
    implementation 'androidx.activity:activity:1.10.1'
    implementation 'io.github.carguo:gsyvideoplayer-ui:17.0.0'
    implementation 'io.github.carguo:gsyvideoplayer-system:17.0.0'
}
```

To use another engine, replace the last dependency and supply the corresponding factory when creating `PlaybackController`. [Engine and protocol support](ENGINES_17_EN.md)

| Engine | Dependency | Factory and requirements |
| --- | --- | --- |
| System | `io.github.carguo:gsyvideoplayer-system:17.0.0` | `SystemPlaybackEngine::new`, no IJK libraries needed |
| Media3 | `io.github.carguo:gsyvideoplayer-media3:17.0.0` | `Media3Engine::new`, includes RTMP transitively |
| IJK | `io.github.carguo:gsyvideoplayer-ijk:17.0.0` | `IjkPlaybackEngine::new`, add native libraries as shown below |
| AliPlayer | `io.github.carguo:gsyvideoplayer-ali:17.0.0` | `AliPlaybackEngine::new`, configure the vendor repository and app license |

The adapter uses `AliyunPlayer:7.20.0-full`. If needed, add `maven { url = uri('https://maven.aliyun.com/repository/public') }` to `repositories`. Playback requires an [AliPlayer license](ENGINES_17_EN.md) matching your package name and signing certificate.

### IJK with selected ABIs

```groovy
dependencies {
    implementation 'io.github.carguo:gsyvideoplayer-ui:17.0.0'
    implementation 'io.github.carguo:gsyvideoplayer-ijk:17.0.0'
    runtimeOnly 'io.github.carguo:gsyvideoplayer-arm64:17.0.0'
    // runtimeOnly 'io.github.carguo:gsyvideoplayer-armv7a:17.0.0'
    // runtimeOnly 'io.github.carguo:gsyvideoplayer-x64:17.0.0'
}
```

For all three ABIs, replace every `runtimeOnly` line above with `runtimeOnly 'io.github.carguo:gsyvideoplayer-ex_so:17.0.0'`.

**17 removes `gsyvideoplayer-armv5` and `gsyvideoplayer-x86`.** If you still support `armeabi` or 32-bit `x86`, evaluate another engine or stay on the earlier release. Avoid mixing old native libraries with 17. The individual packages match their ABI in `ex_so`. See the [native library inventory](IJK_FFMPEG6_NATIVE.md).

### Native Compose with Media3

```groovy
dependencies {
    implementation 'io.github.carguo:gsyvideoplayer-ui-compose:17.0.0'
    implementation 'io.github.carguo:gsyvideoplayer-media3:17.0.0'
}
```

Enable Compose in the host. The `ui-compose` module provides `Player`, `PlayerSurface` and `rememberPlaybackState` and includes `ui`. Screens using `GSYVideoPlayerView` or `rememberGSYPlayerController` can add `gsyvideoplayer-compose` to the aggregate. [Compose guide](COMPOSE_USE_EN.md)

<a id="first-video"></a>

## Play a first video with the system engine

Use the View and system dependencies above. Add `android.permission.INTERNET` to the app manifest for network sources. Save the layout as `res/layout/activity_video.xml` and add a local clip at `res/raw/test.mp4`.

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

Replace `url` with your media address. `PlayerView` manages foreground ownership using lifecycle, visibility and surface availability. Preserve the user's paused state while switching apps. Unbind and close on the main thread.

<a id="artifacts"></a>

## All 17 modules and publication names

| Project module | Maven artifactId | Purpose |
| --- | --- | --- |
| [`gsyVideoPlayer`](../gsyVideoPlayer/gradle.properties) | `gsyvideoplayer` | Standard widget and multiple engines |
| [`gsyVideoPlayer-core`](../gsyVideoPlayer-core/gradle.properties) | `gsyvideoplayer-core` | Controller, state, requests, extensions and offline contracts |
| [`gsyVideoPlayer-ui`](../gsyVideoPlayer-ui/gradle.properties) | `gsyvideoplayer-ui` | View, video outputs and overlays |
| [`gsyVideoPlayer-ui-compose`](../gsyVideoPlayer-ui-compose/gradle.properties) | `gsyvideoplayer-ui-compose` | Native Compose UI |
| [`gsyVideoPlayer-system`](../gsyVideoPlayer-system/gradle.properties) | `gsyvideoplayer-system` | Android platform player |
| [`gsyVideoPlayer-media3`](../gsyVideoPlayer-media3/gradle.properties) | `gsyvideoplayer-media3` | Media3 playback, streaming cache and downloads |
| [`gsyVideoPlayer-ijk`](../gsyVideoPlayer-ijk/gradle.properties) | `gsyvideoplayer-ijk` | IJK driver, requires native libraries |
| [`gsyVideoPlayer-ali`](../gsyVideoPlayer-ali/gradle.properties) | `gsyvideoplayer-ali` | Standalone AliPlayer driver |
| [`gsyVideoPlayer-base`](../gsyVideoPlayer-base/gradle.properties) | `gsyvideoplayer-base` | Manager and cache contracts |
| [`gsyVideoPlayer-java`](../gsyVideoPlayer-java/gradle.properties) | `gsyvideoplayer-java` | Standard widget and shared manager |
| [`gsyVideoPlayer-compose`](../gsyVideoPlayer-compose/gradle.properties) | `gsyvideoplayer-compose` | Existing Compose screens and controllers |
| [`gsyVideoPlayer-exo_player2`](../gsyVideoPlayer-exo_player2/gradle.properties) | `gsyvideoplayer-exo2` | Earlier Exo2 API backed by Media3 |
| [`gsyVideoPlayer-aliplay`](../gsyVideoPlayer-aliplay/gradle.properties) | `gsyvideoplayer-aliplay` | Earlier AliPlayer manager API |
| [`gsyVideoPlayer-proxy_cache`](../gsyVideoPlayer-proxy_cache/gradle.properties) | `gsyvideoplayer-androidvideocache` | Progressive VOD cache proxy |
| [`gsyVideoPlayer-rtmp`](../gsyVideoPlayer-rtmp/gradle.properties) | `gsyvideoplayer-rtmp` | RTMP transport |
| [`gsyVideoPlayer-cast`](../gsyVideoPlayer-cast/gradle.properties) | `gsyvideoplayer-cast` | DLNA / UPnP, API 26+ |
| [`gsyVideoPlayer-ex_so`](../gsyVideoPlayer-ex_so/gradle.properties) | `gsyvideoplayer-ex_so` | IJK native libraries for all three ABIs |
| [`gsyVideoPlayer-armv64`](../gsyVideoPlayer-armv64/gradle.properties) | `gsyvideoplayer-arm64` | IJK `arm64-v8a` |
| [`gsyVideoPlayer-armv7a`](../gsyVideoPlayer-armv7a/gradle.properties) | `gsyvideoplayer-armv7a` | IJK `armeabi-v7a` |
| [`gsyVideoPlayer-x86_64`](../gsyVideoPlayer-x86_64/gradle.properties) | `gsyvideoplayer-x64` | IJK `x86_64` |

<a id="repositories"></a>

## GitHub Packages and JitPack

Keep `google()` and `mavenCentral()` for third-party dependencies such as AndroidX. Add only your chosen GSY repository if you haven't configured it yet.

<a id="github-packages"></a>

### GitHub Packages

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

Keep `com.shuyu` in the app's `build.gradle`. This aggregate example applies after publication. If you use individual modules, keep your artifact names.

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

Add this repository to `dependencyResolutionManagement.repositories`. JitPack uses tags with a leading `v`. The example follows the historical naming convention. Use it once [JitPack](https://jitpack.io/#CarGuo/GSYVideoPlayer) has built the `v17.0.0` tag and your dependencies resolve. Some historical builds may be unavailable, as discussed in [#4144](https://github.com/CarGuo/GSYVideoPlayer/issues/4144).

```groovy
maven {
    url = uri('https://jitpack.io')
    content { includeGroup('com.github.CarGuo.GSYVideoPlayer') }
}
```

Use the aggregate template below in the app's `build.gradle`. For individual modules, keep your artifact names.

```groovy
dependencies {
    implementation 'com.github.CarGuo.GSYVideoPlayer:gsyvideoplayer:v17.0.0'
    // implementation 'com.github.CarGuo.GSYVideoPlayer:gsyvideoplayer-compose:v17.0.0'
    // implementation 'com.github.CarGuo.GSYVideoPlayer:gsyvideoplayer-aliplay:v17.0.0'
    // implementation 'com.github.CarGuo.GSYVideoPlayer:gsyvideoplayer-cast:v17.0.0'
}
```

### Inspect the release build

Substitute your application module name for `app`.

```sh
./gradlew :app:dependencies --configuration releaseRuntimeClasspath
```

Confirm every `gsyvideoplayer*` artifact has the same group and version. If using IJK, check that the installed APK set contains one copy each of `libijkplayer.so`, `libijksdl.so` and `libijkffmpeg.so` under `lib/<ABI>/` for the target device. Resolve duplicates by removing extra dependencies. Using `pickFirst` can mask version conflicts.

[Migration](MIGRATION_17_EN.md) · [Testing](DEVELOPMENT_EN.md) · [Engine selection](ENGINES_17_EN.md)
