# GSYVideoPlayer 17

[简体中文](README_CN.md) · [Architecture](#player-architecture) · [Examples](#player-gallery) · [Migration](doc/MIGRATION_17_EN.md) · [English Wiki](https://github.com/CarGuo/GSYVideoPlayer/wiki/Home-EN) · [Releases](https://github.com/CarGuo/GSYVideoPlayer/releases)

An Android playback SDK for View and Compose. One `PlaybackController` owns a queue, audio focus and playback state. Each screen can choose Android System, IJK, Media3 or AliPlayer.

This guide covers the **17.0.0 source tree**. Use project dependencies or locally built Maven artifacts. For published builds, check the versions on [Maven Central](https://central.sonatype.com/artifact/io.github.carguo/gsyvideoplayer) and [GitHub Releases](https://github.com/CarGuo/GSYVideoPlayer/releases).

<a id="player-gallery"></a>

<a href="img/home_logo.png"><img src="img/readme/logo.webp" alt="GSYVideoPlayer" width="345"></a>

## Three examples to run on a phone

| View | Compose | Feed |
| --- | --- | --- |
| [![View playing a local video](img/readme/v17-view.webp)](img/readme/v17-view.webp) | [![Compose player](img/readme/v17-compose.webp)](img/readme/v17-compose.webp) | [![Vertical feed](img/readme/v17-feed.webp)](img/readme/v17-feed.webp) |

Switch engines, media and audio tracks in View and Compose. The vertical feed plays local clips or an HTTP(S) playlist. These screenshots use bundled media. Run separate checks for network latency and live streaming.

[Demo index](doc/DEMO_COVERAGE_17_EN.md) · [Ads, comments and filters](doc/EFFECTS_EN.md) · [Casting](doc/CAST_TEST_PLAYBOOK_EN.md) · [Concurrent playback and windows](doc/WINDOWS_EN.md)

Build the Demo from the project root with an existing Android toolchain.

```sh
./gradlew -Pandroid.builder.sdkDownload=false :app:assembleDebug
```

<a id="player-17"></a>

## Play the first video

The core SDK requires Android API 23. The Demo includes optional DLNA support and requires API 26. Start with a UI and one engine in this source tree. This example uses the system player without IJK native libraries.

```groovy
dependencies {
    implementation project(':gsyVideoPlayer-ui')
    implementation project(':gsyVideoPlayer-system')
}
```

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

<a id="player-architecture"></a>

## Architecture

### How commands reach an engine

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

### Which modules belong together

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

### Playback during a fullscreen handoff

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

### Swiping to the next video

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

### Caching and offline playback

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

## Interaction gallery

These compressed previews show earlier released widget examples. Click a preview for the GIF or full image. For current entry points and verification see the [17 Demo index](doc/DEMO_COVERAGE_17_EN.md).

| Switch videos | Enter and exit fullscreen | Inline and compact playback |
| --- | --- | --- |
| <a href="img/22.gif"><img src="img/readme/v16-22.webp" alt="Switch videos" width="230"></a> | <a href="img/33.gif"><img src="img/readme/v16-33.webp" alt="Enter and exit fullscreen" width="230"></a> | <a href="img/44.gif"><img src="img/readme/v16-44.webp" alt="Inline and compact playback" width="230"></a> |

| Mirror, rotate and resize | Timed comments |
| --- | --- |
| <a href="img/11.gif"><img src="img/readme/v16-11.webp" alt="Mirror, rotate and resize" width="330"></a> | <a href="img/55.gif"><img src="img/readme/v16-55.webp" alt="Timed comments" width="330"></a> |

| GL filters | Seek preview |
| --- | --- |
| <a href="img/09.gif"><img src="img/readme/v16-09.webp" alt="GL filters" width="330"></a> | <a href="img/07.gif"><img src="img/readme/v16-07.webp" alt="Seek preview" width="330"></a> |

<a href="img/99.png"><img src="img/readme/v16-99.webp" alt="Blurred background" width="460"></a>

<a id="original-demos"></a>

<details>
<summary>Show eight original interaction examples</summary>

<a href="img/readme/original-22.webp"><img src="img/readme/original-22.webp" alt="Original list and floating player" width="182"></a>
<a href="img/readme/original-33.webp"><img src="img/readme/original-33.webp" alt="Original list-to-detail transition" width="182"></a>
<a href="img/readme/original-44.webp"><img src="img/readme/original-44.webp" alt="Original screen rotation" width="182"></a>
<a href="img/readme/original-11.webp"><img src="img/readme/original-11.webp" alt="Original player and mirroring" width="182"></a>
<a href="img/readme/original-55.webp"><img src="img/readme/original-55.webp" alt="Original scrolling comments" width="182"></a>
<a href="img/readme/original-09.webp"><img src="img/readme/original-09.webp" alt="Original GL effects" width="182"></a>
<a href="img/readme/original-07.webp"><img src="img/readme/original-07.webp" alt="Original seek preview" width="182"></a>
<a href="img/readme/original-99.webp"><img src="img/readme/original-99.webp" alt="Original blurred background" width="182"></a>

</details>

## Migration and verification

- **Public APIs**　Check widgets, builders and manager entry points individually. `exo_player2` and `aliplay` support existing integrations. New screens can use `media3` and `ali` directly. Verify consumer compilation, inheritance, callbacks, R8 and device behavior.
- **Engine differences**　System codecs depend on the device. AliPlayer `7.20.0-full` requires an app-specific license. Use `withVerifiedHttps` and a trusted PEM for certificate verification on direct IJK HTTPS.
- **Native libraries**　The IJK builds for three ABIs pin FFmpeg n6.1.7 and OpenSSL 3.5.10. Check 64-bit libraries, APK offsets and actual 16 KiB hardware independently. ARMv7 retains 4 KiB ELF alignment.

[Run tests](doc/DEVELOPMENT_EN.md) · [Regression scenarios](doc/REGRESSION_17_EN.md) · [Subtitles and previews](doc/RECENT_FEATURES_EN.md) · [Changelog](doc/UPDATE_VERSION_EN.md) · [Build native libraries](doc/BUILD_SO_EN.md) · [Decoder inventory](doc/DECODERS_EN.md) · [Troubleshooting](doc/QUESTION_EN.md)

## Project and license

[All guides](doc/GSYVIDEO_PLAYER_PROJECT_INFO_EN.md) · [Report an issue](https://github.com/CarGuo/GSYVideoPlayer/issues) · [OpenHarmony community port](https://gitcode.com/openharmony-tpc/openharmony_tpc_samples/tree/master/GSYVideoPlayer) · [Author’s articles](https://juejin.cn/user/817692379985752/posts)

This project uses the [Apache License 2.0](LICENSE). Thanks to [IJKPlayer](https://github.com/CarGuo/ijkplayer), [AndroidX Media](https://github.com/androidx/media), [AndroidVideoCache](https://github.com/danikula/AndroidVideoCache) and the original Jiecao player. Review [third-party native component notices](doc/IJK_FFMPEG6_NATIVE.md) before distribution.
