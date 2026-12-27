---
name: gsy-kernel-switch
description: 让同一 UI 通过统一会话接入系统、IJK、Media3 和阿里云播放器，区分独立内核和已有管理器入口。
when_to_use: 需要按设备、片源或用户选择更换内核，或接入新驱动和能力。
inputs:
  - name: kernel
    description: IJK、System、Media3、Ali 或自定义内核
    required: true
outputs:
  - 当前页面的工厂、可用能力与切换后用户状态的核对结果。
references:
  - file: gsyVideoPlayer-core/src/main/java/com/shuyu/gsyvideoplayer/core/PlaybackEngine.java
  - file: gsyVideoPlayer-system/src/main/java/com/shuyu/gsyvideoplayer/system/SystemPlaybackEngine.java
  - file: gsyVideoPlayer-ijk/src/main/java/com/shuyu/gsyvideoplayer/ijk/IjkPlaybackEngine.java
  - file: gsyVideoPlayer-media3/src/main/java/com/shuyu/gsyvideoplayer/media3/Media3Engine.java
  - file: gsyVideoPlayer-ali/src/main/java/com/shuyu/gsyvideoplayer/ali/AliPlaybackEngine.java
  - file: doc/ENGINES_17.md
  - file: doc/DEPENDENCIES.md
  - file: doc/EXTENSIONS.md
  - file: app/src/main/java/com/example/gsyvideoplayer/session/StandardComposeActivity.kt
  - file: app/src/main/java/com/example/gsyvideoplayer/compose/host/VerticalShortVideoComposeActivity.kt
  - file: gsyVideoPlayer-java/src/main/java/com/shuyu/gsyvideoplayer/player/PlayerFactory.java
  - file: gsyVideoPlayer-java/src/main/java/com/shuyu/gsyvideoplayer/cache/CacheFactory.java
  - file: gsyVideoPlayer-java/src/main/java/com/shuyu/gsyvideoplayer/GSYVideoBaseManager.java
  - file: gsyVideoPlayer-java/src/main/java/com/shuyu/gsyvideoplayer/player/ManagerPlaybackEngine.java
  - file: doc/MIGRATION_17.md
---

# 选择内核并切换播放会话

## 先选入口

使用 [PlaybackEngine](../../gsyVideoPlayer-core/src/main/java/com/shuyu/gsyvideoplayer/core/PlaybackEngine.java) 的 `Factory` 创建独立驱动。控制器与 UI 都在主线程操作。网络、下载和耗时解析交给对应后端。

| 驱动与工厂 | Maven 模块 | 优先核对 |
| --- | --- | --- |
| [SystemPlaybackEngine](../../gsyVideoPlayer-system/src/main/java/com/shuyu/gsyvideoplayer/system/SystemPlaybackEngine.java) · `SystemPlaybackEngine::new` | `gsyvideoplayer-system` | 本地和网络 MP4、HLS、RTSP，按平台版本与设备验证轨道和倍速 |
| [IjkPlaybackEngine](../../gsyVideoPlayer-ijk/src/main/java/com/shuyu/gsyvideoplayer/ijk/IjkPlaybackEngine.java) · `IjkPlaybackEngine::new` | `gsyvideoplayer-ijk` 加一个原生库组合 | ABI、FFmpeg 协议支持、软硬解与设备音视频同步 |
| [Media3Engine](../../gsyVideoPlayer-media3/src/main/java/com/shuyu/gsyvideoplayer/media3/Media3Engine.java) · `Media3Engine::new` | `gsyvideoplayer-media3` | HLS、DASH、RTSP、RTMP 扩展依赖、轨道和缓存 |
| [AliPlaybackEngine](../../gsyVideoPlayer-ali/src/main/java/com/shuyu/gsyvideoplayer/ali/AliPlaybackEngine.java) · `AliPlaybackEngine::new` | `gsyvideoplayer-ali` | 先核对授权的包名和签名。授权失败单独记录，不能计为成功解码 |

参阅 [四种内核与协议](../../doc/ENGINES_17.md) 和 [依赖表](../../doc/DEPENDENCIES.md)。四种内核允许同时存在。协议、封装和音视频编码分别验证，避免把一次成功播放推广到整个内核。

```java
PlaybackEngine.Factory factory = SystemPlaybackEngine::new;
PlaybackController session = new PlaybackController.Builder(context, factory)
    .withAudioFocus().build();
view.setController(session);
session.setMediaItem(item);
session.play();
```

## 切换流程

1. 读取媒体、播放意图 `state().requested`、静音和可定位进度。停止旧输出，关闭归自己所有的旧会话，防止双声。
2. 使用新工厂创建会话。设置静音与 `setPlayWhenReady`，再设置媒体。仅给可定位的点播恢复进度。旧会话的轨道 ID 和回调不能转给新会话。
3. 重新查询 `state().can(Command.SEEK)`、`TrackSelection` 和 `PlaybackMetrics`。对于不支持的命令收起对应控件。自定义能力走 [扩展契约](../../doc/EXTENSIONS.md)。
4. 在 [StandardComposeActivity](../../app/src/main/java/com/example/gsyvideoplayer/session/StandardComposeActivity.kt) 和 [VerticalShortVideoComposeActivity](../../app/src/main/java/com/example/gsyvideoplayer/compose/host/VerticalShortVideoComposeActivity.kt) 各试一次暂停切换。核对媒体、页码和进度，再恢复播放。直播独立测试断流与重连。

## 已有工程

- [PlayerFactory](../../gsyVideoPlayer-java/src/main/java/com/shuyu/gsyvideoplayer/player/PlayerFactory.java) 和 [CacheFactory](../../gsyVideoPlayer-java/src/main/java/com/shuyu/gsyvideoplayer/cache/CacheFactory.java) 是共享管理器的默认配置。要对某个管理器配对选择，使用 [GSYVideoBaseManager](../../gsyVideoPlayer-java/src/main/java/com/shuyu/gsyvideoplayer/GSYVideoBaseManager.java) 的 `setPlaybackFactories(playerClass, cacheClass)`。设置应在发起新媒体前完成。
- 原有 `IPlayerManager` 通过 [ManagerPlaybackEngine](../../gsyVideoPlayer-java/src/main/java/com/shuyu/gsyvideoplayer/player/ManagerPlaybackEngine.java) 对接会话。需要原生初始化选项时继续检查 `setPlayerInitSuccessListener` 与当前管理器的所属关系。
- 标准 View 可用 `setEngineFactory(factory)` 独立选内核。新建页面只需直接依赖目标驱动。旧 Exo2 和阿里云管理器的模块名见 [升级说明](../../doc/MIGRATION_17.md)。
