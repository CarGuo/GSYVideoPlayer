# View 接入与依赖

[English](DEPENDENCIES_EN.md) · [项目首页](../README_CN.md) · [文档目录](GSYVIDEO_PLAYER_PROJECT_INFO.md)

## 最小组合

使用 API 23 及以上的应用，在同一工程内引入界面和一个内核。使用网络地址时，在应用清单声明 `android.permission.INTERNET`。引入投屏模块的宿主最低为 API 26。

```groovy
dependencies {
    implementation project(':gsyVideoPlayer-ui')
    implementation project(':gsyVideoPlayer-system')
}
```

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

需要播放自己的视频时替换 `url`。`PlayerView` 会根据宿主生命周期、可见性和输出状态接管前台播放。切到后台时无需改写用户是否暂停的选择。解绑和关闭在主线程执行。

## 组合模块

| 工程模块 | 用途 |
| --- | --- |
| `gsyVideoPlayer-core` | 控制、状态、请求、引擎契约、离线接口和扩展 |
| `gsyVideoPlayer-ui` · `gsyVideoPlayer-ui-compose` | View 和 Compose，支持共享自定义输出 |
| `gsyVideoPlayer-system` · `gsyVideoPlayer-ijk` · `gsyVideoPlayer-media3` · `gsyVideoPlayer-ali` | 独立内核，按需选择 |
| `gsyVideoPlayer-base` | 管理器、缓存及来源配置的公共协议 |
| `gsyVideoPlayer-java` · `gsyVideoPlayer-compose` | 带配置构建器和常用回调的组件 |
| `gsyVideoPlayer-proxy_cache` · `gsyVideoPlayer-rtmp` | 渐进点播代理和 RTMP 传输 |
| `gsyVideoPlayer-cast` | DLNA 发现和控制 |
| `gsyVideoPlayer-ex_so` | IJK 原生库合集，含 arm64-v8a、armeabi-v7a、x86_64 |
| `gsyVideoPlayer-armv64` · `gsyVideoPlayer-armv7a` · `gsyVideoPlayer-x86_64` | IJK 独立 ABI 包 |
| `gsyVideoPlayer` | 标准控件、Media3、系统、IJK 及原生库合集 |

按需接入时，系统播放器只需要系统内核和所选界面。不需要引入 IJK 原生库。单独使用 IJK 时，在 `ex_so` 和独立 ABI 包之间选择一种来源。聚合包已经包含 `ex_so` 和公开的 `exo_player2` 适配接口。自定义 Gradle 依赖请同时核对 Release 运行时依赖与 APK 内的原生库。

## 已有调用方

`gsyVideoPlayer-base` 提供已有管理器和缓存接口需要的类型。`gsyVideoPlayer-exo_player2` 与 `gsyVideoPlayer-aliplay` 是原有 API 的独立适配模块。直接创建 `Media3Engine` 或 `AliPlaybackEngine` 时分别依赖 `gsyVideoPlayer-media3` 或 `gsyVideoPlayer-ali`。普通会话不需要通过 IJK 接口来调用 Media3。

[升级时核对 API](MIGRATION_17.md)

## 模块名和发布坐标

以下工程路径和发布名不同。构建本地消费端前，按各模块的 `gradle.properties` 核对坐标。同一应用中的 GSY 模块请保持同渠道、同版本。

| 工程路径 | 发布名 |
| --- | --- |
| [`gsyVideoPlayer-armv64`](../gsyVideoPlayer-armv64/gradle.properties) | `gsyvideoplayer-arm64` |
| [`gsyVideoPlayer-exo_player2`](../gsyVideoPlayer-exo_player2/gradle.properties) | `gsyvideoplayer-exo2` |
| [`gsyVideoPlayer-proxy_cache`](../gsyVideoPlayer-proxy_cache/gradle.properties) | `gsyvideoplayer-androidvideocache` |
| [`gsyVideoPlayer-x86_64`](../gsyVideoPlayer-x86_64/gradle.properties) | `gsyvideoplayer-x64` |
