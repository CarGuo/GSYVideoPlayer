# View setup and dependencies

[中文](DEPENDENCIES.md) · [Project](../README.md) · [API and examples](GSYVIDEO_PLAYER_PROJECT_INFO_EN.md)

## Smallest setup

Use an app targeting devices on API 23 or newer. Add a UI module and one engine in this source tree. Declare `android.permission.INTERNET` in the app manifest for network playback. The optional casting module needs API 26 or newer.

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

Replace `url` with your media address. `PlayerView` manages foreground ownership using lifecycle, visibility and surface availability. Preserve the user's paused state while switching apps. Unbind and close on the main thread.

## Module choices

| Project module | Purpose |
| --- | --- |
| `gsyVideoPlayer-core` | Controller, state, requests, engine contract, offline interface and extensions |
| `gsyVideoPlayer-ui` · `gsyVideoPlayer-ui-compose` | View and Compose with shared custom outputs |
| `gsyVideoPlayer-system` · `gsyVideoPlayer-ijk` · `gsyVideoPlayer-media3` · `gsyVideoPlayer-ali` | Independent engines |
| `gsyVideoPlayer-base` | Shared manager, cache and request contracts |
| `gsyVideoPlayer-java` · `gsyVideoPlayer-compose` | Widgets with builders and event helpers |
| `gsyVideoPlayer-proxy_cache` · `gsyVideoPlayer-rtmp` | Progressive VOD proxy and RTMP transport |
| `gsyVideoPlayer-cast` | DLNA discovery and control |
| `gsyVideoPlayer-ex_so` | Bundled IJK libraries for arm64-v8a, armeabi-v7a and x86_64 |
| `gsyVideoPlayer-armv64` · `gsyVideoPlayer-armv7a` · `gsyVideoPlayer-x86_64` | Single-ABI IJK packages |
| `gsyVideoPlayer` | Standard widget, Media3, System, IJK and native libraries |

A system-only screen needs just the system engine and selected UI. For standalone IJK, choose either `ex_so` or individual ABI modules. The aggregate already includes `ex_so` and the public `exo_player2` adapter. Check both the release runtime graph and the native libraries inside the final APK.

## Existing consumers

`gsyVideoPlayer-base` supplies types for existing manager and cache contracts. `gsyVideoPlayer-exo_player2` and `gsyVideoPlayer-aliplay` adapt earlier APIs separately. To create `Media3Engine` or `AliPlaybackEngine` directly, use `gsyVideoPlayer-media3` or `gsyVideoPlayer-ali` respectively. A regular Media3 session calls the engine directly without an IJK interface.

[Check APIs during migration](MIGRATION_17_EN.md)

## Project paths and artifacts

The source modules below have publication names that differ from their directory names. Read each module’s `gradle.properties` before assembling a local Maven consumer. Use one repository channel and the same version for every GSY module.

| Project path | Artifact |
| --- | --- |
| [`gsyVideoPlayer-armv64`](../gsyVideoPlayer-armv64/gradle.properties) | `gsyvideoplayer-arm64` |
| [`gsyVideoPlayer-exo_player2`](../gsyVideoPlayer-exo_player2/gradle.properties) | `gsyvideoplayer-exo2` |
| [`gsyVideoPlayer-proxy_cache`](../gsyVideoPlayer-proxy_cache/gradle.properties) | `gsyvideoplayer-androidvideocache` |
| [`gsyVideoPlayer-x86_64`](../gsyVideoPlayer-x86_64/gradle.properties) | `gsyvideoplayer-x64` |
