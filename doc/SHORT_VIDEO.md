# 竖滑短视频与预加载

[English](SHORT_VIDEO_EN.md) · [架构与类图](GSYVIDEO_PLAYER_PROJECT_INFO.md) · [示例源码](../app/src/main/java/com/example/gsyvideoplayer/compose/host/VerticalShortVideoComposeActivity.kt)

本文针对 **v16.0.0 之后的开发中源码**。已发布的 16.0.0 提供单次播放会话、请求级工厂与缓存隔离。本文的跨视频队列和 Media3 预加载需要从当前源码构建。

## 运行示例

运行 `./gradlew :app:assembleDebug`，安装 Demo 后在首页点击「竖滑短视频 · 预加载」。默认静音，四段内置视频轮换展示，共 20 页。点右上角的仪表图标查看首帧和候选项状态，点右侧的设置图标选择内核或输入一组 HTTP(S) 点播地址。

- **上下滑动**。手动翻页模式下，滑动过程中可调整预加载方向，停稳后才选择新的播放项。轻点暂停或继续，长按临时切到 2 倍速，松手恢复。
- **拖进度条**可以定位。右侧按钮控制声音和画面裁切。双击喜欢只改变本页的本地状态。
- **播放结束**时默认循环当前条。开启自动切换后，播完进入下一条，最后一条回到第一条。
- **检查预加载**时，先关闭「播放时写入缓存」，用同一组地址分别测试预加载开关。默认仅在非计费网络预加载网络视频。观察「第 2 条已就绪」后再滑到第二条，核对「已接管预加载」。当前项准备好、候选项准备好和首帧到达是三个不同事件。

## 接入一个页面

一个页面持有一个 [PlaybackController](../gsyVideoPlayer-base/src/main/java/com/shuyu/gsyvideoplayer/core/PlaybackController.java)。页面提供 Surface 和生命周期，队列控制播放意图、目标页与预加载。一个列表中的各页共用播放器，旧的 View 控件可继续按原方式使用。

```kotlin
import android.content.Context
import com.shuyu.gsyvideoplayer.core.PlaybackController
import com.shuyu.gsyvideoplayer.core.PlaybackItem
import tv.danmaku.ijk.media.exo2.Media3FeedBackend

fun createQueue(context: Context, urls: List<String>): PlaybackController {
    val items = urls.mapIndexed { index, url -> PlaybackItem(index.toString(), url) }
    return PlaybackController(Media3FeedBackend(context), items).apply {
        setMuted(true)
        setPreloadDurationMs(1_500)
    }
}
```

传入非空列表，在主线程创建和操作控制器。上例关闭磁盘缓存，假设宿主已允许预加载。网络变化、内存不足和音频焦点处理可参考 [ShortFeedPlayback](../app/src/main/java/com/example/gsyvideoplayer/compose/host/ShortFeedPlayback.kt)。

| 宿主事件 | 操作 |
| --- | --- |
| 首次展示或回到前台 | 在 `onResume` 中调用 `setForeground(true)`。绑定有效的 `setSurface(surface)`，首次选页调用 `select(0)` |
| 开始拖动、页面停稳 | 拖动时可调用 `anticipate(target)`。停稳后先解绑旧输出，再 `select(index)`、绑定新输出。候选媒体源会在选中时交给当前播放器 |
| 请求下一页列表 | 取到结果后调用 `append(items)`。索引不变，正在播放的视频继续播放 |
| 自动播下一条 | 开启 `setSequentialPreload(true)` 后固定预加载循环队列的下一项，忽略拖动时的 `anticipate(target)`。收到 `state.ended` 后由宿主翻页，停稳后调用 `select` |
| 暂停、失去焦点、进入后台 | 分别使用 `setPlayWhenReady(false)`、`setAudioFocus(false)`、`setForeground(false)`。恢复前台时保留用户主动暂停的意图 |
| 回收旧页面、永久退出 | 用 `detachSurface(oldSurface)` 按对象解绑，再由宿主释放 Surface。退出页面时调用 `close()` |
| 播放失败 | 读取 `state.error`，重试时重新 `select(index)`。只有 `preloadError` 时，当前条可继续播放 |

## 选择内核和缓存

| 场景 | 后端 | 数据路径 |
| --- | --- | --- |
| Media3 竖滑点播 | `Media3FeedBackend(context)` | 一个 ExoPlayer 与一个 DefaultPreloadManager 使用同一个构建器，共享媒体源和已加载的压缩样本 |
| IJK、系统或阿里云 | `ManagerPlaybackEngine(context, IjkPlayerManager::class.java, ProxyCacheManager::class.java)`（按需替换为其他 `IPlayerManager`） | 支持代理的渐进式 HTTP(S) 文件可配 `ProxyCacheManager`。系统解码能力仍受设备影响，阿里云需要业务方完成 SDK 配置 |
| 现有 Exo2 插件 | `ManagerPlaybackEngine(context, Exo2PlayerManager::class.java, ExoPlayerCacheManager::class.java)` | 继续使用现有 Manager 接口 |

[兼容适配器](../gsyVideoPlayer-java/src/main/java/com/shuyu/gsyvideoplayer/player/ManagerPlaybackEngine.java)独立持有 Manager，无需修改全局工厂。内核是否提供候选项预加载由 `supportsPreload()` 返回。Demo 的内核菜单提供 Media3、IJK 和系统三项。

- **预加载**默认关闭。为点播设置正时长后，当前视频就绪且收到首帧才会预加载一个邻居。前台播放缓冲时让出资源，低内存或计费网络可用 `setPreloadDurationMs(0)` 取消候选。直播保持关闭。
- **预算**。示例目标 1.5 秒，后端最多请求 3 秒，预加载缓冲目标 8 MiB。短视频网络播放缓冲目标为 6 至 12 秒。渐进式视频每个分配段检查一次加载进度，完整分片、文件索引与网络缓冲仍可能产生额外读取。
- **磁盘缓存**由 `PlaybackItem` 的 `cache` 选项独立控制。Media3 对在线清单和 HLS 密钥直接回源，音视频数据可进入播放缓存。完整的离线下载可以单独读取，残缺的下载不会拼入在线流。退出页面不会清空已写入的磁盘缓存。
- **身份隔离**。同一条内容从预加载到接管需用同一个播放项。切换账号或鉴权信息时，关闭旧控制器并创建新队列。源站原地更新文件时使用带版本的地址。避免在日志中打印地址和请求头。
