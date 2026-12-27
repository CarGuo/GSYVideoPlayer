# GSYVideoPlayer 17

[English](README.md) · [架构](#player-architecture) · [示例](#player-gallery) · [迁移](doc/MIGRATION_17.md) · [中文 Wiki](https://github.com/CarGuo/GSYVideoPlayer/wiki/Home) · [已发布版本](https://github.com/CarGuo/GSYVideoPlayer/releases)

Android 播放器 SDK。一个 `PlaybackController` 负责播放队列、焦点和状态。接入 View 或 Compose 后，可按页面选择系统播放器、IJK、Media3 或阿里云播放器。

本页对应 **17.0.0 源码**。可使用工程模块或本地构建的 Maven 仓库。公开下载请核对 [Maven Central](https://central.sonatype.com/artifact/io.github.carguo/gsyvideoplayer) 与 [GitHub Releases](https://github.com/CarGuo/GSYVideoPlayer/releases) 上的实际版本。

<a id="player-gallery"></a>

<a href="img/home_logo.png"><img src="img/readme/logo.webp" alt="GSYVideoPlayer" width="345"></a>

## 在手机上看三个基本场景

| 标准 View | Compose | 竖滑 |
| --- | --- | --- |
| [![标准 View 的本地播放](img/readme/v17-view.webp)](img/readme/v17-view.webp) | [![Compose 播放界面](img/readme/v17-compose.webp)](img/readme/v17-compose.webp) | [![竖滑播放页面](img/readme/v17-feed.webp)](img/readme/v17-feed.webp) |

标准 View 和 Compose 页面可以更换内核、切换媒体与音轨。竖滑页可以播放内置样片，也能加载自己的 HTTP(S) 列表。图中是本地样片，网络延迟和直播表现要单独测试。

[完整 Demo 索引](doc/DEMO_COVERAGE_17.md) · [广告、弹幕和滤镜](doc/EFFECTS.md) · [投屏](doc/CAST_TEST_PLAYBOOK.md) · [多实例与小窗](doc/WINDOWS.md)

使用已安装的 Android 工具链，在工程根目录构建 Demo。

```sh
./gradlew -Pandroid.builder.sdkDownload=false :app:assembleDebug
```

<a id="player-17"></a>

## 接入第一条视频

SDK 基础模块最低支持 Android API 23。Demo 集成了可选 DLNA 组件，最低 API 26。使用工程依赖时，按一个界面配一个内核接入。下面选择系统播放器，无需加载 IJK 原生库。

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

在应用清单声明 `android.permission.INTERNET` 后才能使用网络源。需要播放自己的视频时替换 `url`。让控件管理前后台切换，保留用户手动暂停的选择。

| 需求 | 模块与入口 |
| --- | --- |
| Compose 播放和自定义控件 | [`ui-compose` 的 Player、PlayerSurface 和 overlay](doc/COMPOSE_USE.md) |
| 标准播放器和内置全屏 | [`java` 的 StandardGSYVideoPlayer](doc/WIDGET.md) |
| 仅接入一个内核 | [`system`、`ijk`、`media3` 或 `ali`](doc/ENGINES_17.md) |
| 管理预加载与离线下载 | [FeedEngineFactory](doc/SHORT_VIDEO.md) · [OfflineMediaStore](doc/CACHE.md) |
| 迁移已有工程 | [模块与 ABI](doc/DEPENDENCIES.md) · [公开 API 迁移](doc/MIGRATION_17.md) |

<a id="player-architecture"></a>

## 播放架构

### 播放命令走哪条路径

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

### 哪些模块需要一起引入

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

### 换到全屏后，谁继续播放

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

### 竖滑到下一条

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

### 缓存与严格离线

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

## 交互效果参考

以下压缩动图来自已发布的控件示例，保留用于对照交互。点击打开对应 GIF 或原图。17 的当前入口和功能验证见 [Demo 场景索引](doc/DEMO_COVERAGE_17.md)。

| 切换视频 | 进入和退出全屏 | 列表与小窗 |
| --- | --- | --- |
| <a href="img/22.gif"><img src="img/readme/v16-22.webp" alt="切换视频" width="230"></a> | <a href="img/33.gif"><img src="img/readme/v16-33.webp" alt="进入和退出全屏" width="230"></a> | <a href="img/44.gif"><img src="img/readme/v16-44.webp" alt="列表与小窗" width="230"></a> |

| 镜像、旋转和比例 | 滚动弹幕 |
| --- | --- |
| <a href="img/11.gif"><img src="img/readme/v16-11.webp" alt="镜像、旋转和比例" width="330"></a> | <a href="img/55.gif"><img src="img/readme/v16-55.webp" alt="滚动弹幕" width="330"></a> |

| GL 滤镜 | 进度预览 |
| --- | --- |
| <a href="img/09.gif"><img src="img/readme/v16-09.webp" alt="GL 滤镜" width="330"></a> | <a href="img/07.gif"><img src="img/readme/v16-07.webp" alt="进度预览" width="330"></a> |

<a href="img/99.png"><img src="img/readme/v16-99.webp" alt="模糊背景" width="460"></a>

<a id="original-demos"></a>

<details>
<summary>展开最初版本的八个交互示例</summary>

<a href="img/readme/original-22.webp"><img src="img/readme/original-22.webp" alt="原版列表与小窗播放" width="182"></a>
<a href="img/readme/original-33.webp"><img src="img/readme/original-33.webp" alt="原版列表转详情动画" width="182"></a>
<a href="img/readme/original-44.webp"><img src="img/readme/original-44.webp" alt="原版横竖屏切换" width="182"></a>
<a href="img/readme/original-11.webp"><img src="img/readme/original-11.webp" alt="原版播放与镜像" width="182"></a>
<a href="img/readme/original-55.webp"><img src="img/readme/original-55.webp" alt="原版弹幕" width="182"></a>
<a href="img/readme/original-09.webp"><img src="img/readme/original-09.webp" alt="原版 GL 特效" width="182"></a>
<a href="img/readme/original-07.webp"><img src="img/readme/original-07.webp" alt="原版进度预览" width="182"></a>
<a href="img/readme/original-99.webp"><img src="img/readme/original-99.webp" alt="原版模糊背景" width="182"></a>

</details>

## 升级和验收

- **公开 API**　高层控件、Builder 与管理器入口需要逐项核对。`exo_player2` 和 `aliplay` 负责已有调用方接入。新页面可以直接使用 `media3` 与 `ali`。用真实消费端检查编译、继承、回调、R8 和设备行为。
- **内核差异**　系统解码取决于机型。AliPlayer `7.20.0-full` 需要绑定应用的许可。IJK 直连需要证书验证时使用 `withVerifiedHttps` 和可信 PEM。
- **原生库**　三 ABI 的 IJK 构建固定为 FFmpeg n6.1.7 与 OpenSSL 3.5.10。64 位库、APK 偏移与实际 16 KiB 设备分别验证。ARMv7 保留 4 KiB ELF 对齐。

[测试工程与复现](doc/DEVELOPMENT.md) · [回归项目](doc/REGRESSION_17.md) · [字幕与预览](doc/RECENT_FEATURES.md) · [版本记录](doc/UPDATE_VERSION.md) · [原生库构建](doc/BUILD_SO.md) · [解码器清单](doc/DECODERS.md) · [常见问题](doc/QUESTION.md)

## 项目与许可

[完整文档](doc/GSYVIDEO_PLAYER_PROJECT_INFO.md) · [问题反馈](https://github.com/CarGuo/GSYVideoPlayer/issues) · [OpenHarmony 社区移植](https://gitcode.com/openharmony-tpc/openharmony_tpc_samples/tree/master/GSYVideoPlayer) · [作者的技术文章](https://juejin.cn/user/817692379985752/posts)

项目采用 [Apache License 2.0](LICENSE)。感谢 [IJKPlayer](https://github.com/CarGuo/ijkplayer)、[AndroidX Media](https://github.com/androidx/media)、[AndroidVideoCache](https://github.com/danikula/AndroidVideoCache) 和早期 Jiecao 播放器的工作。分发时请核对[第三方组件及原生库声明](doc/IJK_FFMPEG6_NATIVE.md)。
