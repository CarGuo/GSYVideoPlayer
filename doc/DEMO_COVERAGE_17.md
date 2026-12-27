# Demo 场景索引

[English](DEMO_COVERAGE_17_EN.md) · [项目首页](../README_CN.md) · [文档目录](GSYVIDEO_PLAYER_PROJECT_INFO.md)

连接 Android 8.0 或更高版本的手机，运行 `./gradlew -Pandroid.builder.sdkDownload=false :app:installDebug`，打开 **GSYVideoPlayer 17**。在[首页](../app/src/main/java/com/example/gsyvideoplayer/MainActivity.kt)点「播放内核」，选择 Media3、系统播放器、IJK 或已配置授权的阿里云播放器。选择只影响接下来打开的页面。

下面按首页顺序列出 **22 个播放入口**，由 11 个 Activity 承载。点第一列可看对应源码，点最后一列可看接入方法。内核、片源和设备决定哪些功能可用。

## 先试竖滑短视频

在首页选 Media3，点「竖滑短视频 · 预加载」。默认静音，四段内置样片轮换显示 20 页。点右上角仪表，等「第 2 条已就绪」后上滑。确认「已接管预加载」、新画面和进度，再上滑到第 3 条。轻点暂停，进「播放设置」从 Media3 切到 IJK，点「应用」。核对页码、进度和暂停状态，恢复播放后再上滑。

[列表宿主](../app/src/main/java/com/example/gsyvideoplayer/compose/host/ShortFeedPlayback.kt)通过 `FeedEngineFactory` 只准备一条相邻视频。Media3 预加载媒体源，另外三种内核用独立的静音实例准备。[页面输出](../app/src/main/java/com/example/gsyvideoplayer/compose/host/FeedOutput.kt)在纹理更新后移除本地封面。打开仪表看到的候选就绪和实际出画是两个时刻。

| 标准 View | Compose | 竖滑 |
| --- | --- | --- |
| [![标准 View 的本地播放](../img/readme/v17-view.webp)](../img/readme/v17-view.webp) | [![Compose 播放界面](../img/readme/v17-compose.webp)](../img/readme/v17-compose.webp) | [![竖滑播放页面](../img/readme/v17-feed.webp)](../img/readme/v17-feed.webp) |

## 播放示例

| 首页按钮与源码 | 试一试 | 观察结果 |
| --- | --- | --- |
| [标准 View 播放器](../app/src/main/java/com/example/gsyvideoplayer/session/StandardViewActivity.kt) | 在「播放内容」中把本地横屏 H.264 换成纯音频 MP3。 | `PlayerView` 继续绑定同一会话。[页面指标](EVENTS.md)从首帧耗时变为「音频就绪」。 |
| [原生 Compose 播放器](../app/src/main/java/com/example/gsyvideoplayer/session/StandardComposeActivity.kt) | 暂停本地视频，在「播放内核」中从 Media3 切到系统播放器。 | [`Player` 和 `rememberPlaybackState`](COMPOSE_USE.md) 绑定新会话，核对会话号、进度与暂停状态。 |
| [竖滑短视频 · 预加载](../app/src/main/java/com/example/gsyvideoplayer/compose/host/VerticalShortVideoComposeActivity.kt) | 上下滑动，轻点暂停。支持倍速时长按加速，松手恢复。 | [停稳后才选中](SHORT_VIDEO.md)。关闭「预加载下一条」再翻页，仪表应显示「普通加载」。 |

## 画面与投屏

| 首页按钮与源码 | 试一试 | 观察结果 |
| --- | --- | --- |
| [标准控件与全屏切换](../app/src/main/java/com/example/gsyvideoplayer/session/WidgetActivity.kt) | 点全屏按钮，拖到另一处后按返回键。 | [`StandardGSYVideoPlayer`](WIDGET.md) 在窗口间移交同一会话。第一次返回退出全屏，进度应接续。 |
| [OpenGL 滤镜](../app/src/main/java/com/example/gsyvideoplayer/session/effects/EffectsActivity.kt) | 暂停后反复点「切换滤镜」，比较黑白、暖色和反色。 | [`GlVideoOutput`](EFFECTS.md) 重绘同一帧，切换滤镜时进度保持不变。 |
| [同步弹幕](../app/src/main/java/com/example/gsyvideoplayer/session/effects/EffectsActivity.kt) | 输入文字，点「发送弹幕」，暂停后拖动进度条。 | [`DanmakuView`](EFFECTS.md) 跟随播放时钟，定位后显示目标时间的弹幕。输入只在本机展示。 |
| [前贴与中插广告](../app/src/main/java/com/example/gsyvideoplayer/session/effects/EffectsActivity.kt) | 前贴满 2 秒后跳过，正片播放至第 8 秒观察中插。 | 页面根据 [`AdSchedule`](EFFECTS.md) 的状态禁用广告期间的拖动，广告结束后从中断点继续正片。 |
| [投屏到电视](../app/src/main/java/com/example/gsyvideoplayer/session/cast/CastActivity.kt) | 填入不含凭据的公开 HTTP(S) 地址，点「查找接收器」，只选同一局域网内可信的 DLNA 设备。 | [`CastRoute`](CAST_TEST_PLAYBOOK.md) 会发送完整地址。点「停止投屏并返回手机」，确认电视停止且手机没有重复发声。 |

## 媒体与存储

| 首页按钮与源码 | 试一试 | 观察结果 |
| --- | --- | --- |
| [切换片源与直播](../app/src/main/java/com/example/gsyvideoplayer/session/media/MediaActivity.kt) | 勾选「切换片源时保留进度」切换点播，再用「输入地址」加载直播并勾选「直播」。 | [点播与直播](ENGINES_17.md) 分开处理。直播不沿用点播位置，RTMP 自动按直播处理。 |
| [下载与离线播放](../app/src/main/java/com/example/gsyvideoplayer/session/media/MediaActivity.kt) | 选择在线 MP4，点「开始下载」，留在页面等待完成，再点「检查离线状态」。 | [`OfflineMediaStore`](CACHE.md) 核对通过后才开放「离线播放」。断网复播验证无需回源。 |
| [SRT 与 WebVTT 字幕](../app/src/main/java/com/example/gsyvideoplayer/session/media/MediaActivity.kt) | 切换两个字幕示例，调整字号，点「延后 500 毫秒」后定位。 | [字幕覆盖层](SUBTITLE_CN.md) 依据会话进度选取文本，核对偏移和显示时机。 |
| [音轨与画质](../app/src/main/java/com/example/gsyvideoplayer/session/media/MediaActivity.kt) | 在默认有声的双音轨样片中切换测试音。另选多码率片源试「画质选择」。 | [`TrackSelection`](ENGINES_17.md) 决定可选轨道。听脉冲节奏是否改变，核对音轨和视频轨数量。 |
| [视频解码偏好](../app/src/main/java/com/example/gsyvideoplayer/session/media/MediaActivity.kt) | 用 Media3 或 IJK 点「内核默认」，切换「优先硬解」或「优先软解」。 | [解码偏好](ENGINES_17.md) 改变时重建会话并恢复点播进度。首帧后核对页面显示的实际解码器。系统播放器自行选择。 |

## 列表与窗口

| 首页按钮与源码 | 试一试 | 观察结果 |
| --- | --- | --- |
| [选集与自动连播](../app/src/main/java/com/example/gsyvideoplayer/session/library/LibraryActivity.kt) | 选择第 2 集，勾选「自动播放下一集」，等这一集自然播完。 | [同一队列](USE.md) 选中第 3 集。关掉自动连播再试，播完应停在当前集。 |
| [双路独立播放](../app/src/main/java/com/example/gsyvideoplayer/session/library/LibraryActivity.kt) | 分别暂停和恢复两路，再点「将声音切到第 2 路」。 | [两个控制器](WINDOWS.md) 独立推进，切换声音时先静音原来的一路。 |
| [小窗与画中画](../app/src/main/java/com/example/gsyvideoplayer/session/library/LibraryActivity.kt) | 点「切换小窗」再点「展开播放器」。支持画中画的设备可另试「进入系统画中画」。 | [应用内小窗](WINDOWS.md) 只调整播放器布局，进度应连续。系统画中画还取决于设备和授权。 |
| [电视遥控](../app/src/main/java/com/example/gsyvideoplayer/session/library/LibraryActivity.kt) | 确定键播放或暂停，左右键快退或快进，下键进入选集、确定键播放，播放区按上键回上一集。 | [遥控按键](WINDOWS.md) 每次定位 10 秒，到集首或集尾时受边界限制。 |
| [折叠屏布局](../app/src/main/java/com/example/gsyvideoplayer/session/library/LibraryActivity.kt) | 在折叠屏设备上展开或调整铰链角度。 | [窗口布局](WINDOWS.md) 根据分隔折痕调整画面和控件位置。检查两部分是否避开折痕。 |
| [网页内嵌播放](../app/src/main/java/com/example/gsyvideoplayer/session/library/LibraryActivity.kt) | 点内置网页中的剧集链接，再调整窗口大小。 | [原生播放器](WINDOWS.md) 响应本地 WebView 的选集请求，调整大小后继续播放当前集。 |

## 三个完整接入示例

| 首页入口与源码 | 操作 | 检查结果 |
| --- | --- | --- |
| [Compose 标准控件与 View 嵌入](../app/src/main/java/com/example/gsyvideoplayer/session/ComposeWidgetsActivity.kt) | 先操作 `GSYComposePlayer`，再点 `GSYVideoPlayerView`。 | 两种 [Compose 接入](COMPOSE_USE.md) 复用首页选择的内核。进入全屏、按返回键、退到后台检查声音与暂停状态。 |
| [滚动自动播放、详情与画中画](../app/src/main/java/com/example/gsyvideoplayer/session/ListDetailActivity.kt) | 将另一条视频滑入可见区域，停稳后打开详情，再返回列表。支持系统画中画的设备可进入小窗后切到其他应用。 | 列表与详情交接同一个控制器，进度连续，无第二路声音。 |
| [截图、GIF、预览、字幕与特效](../app/src/main/java/com/example/gsyvideoplayer/session/ToolkitActivity.kt) | 在样片上拖动进度条，切换字幕、GL 滤镜、LUT 或水印，分别截一帧和录 GIF。 | [缩略图](RECENT_FEATURES.md)读取 WebVTT 时间段与拼图坐标，[字幕](SUBTITLE_CN.md)读取字幕轨道。核对图片、动图与当前效果。 |

[控件动图](../README_CN.md#original-demos)保留了早期录屏。竖滑页可切换适应或铺满，镜像、旋转和模糊背景见[显示配置](DISPLAY.md)。

## 推荐的检查顺序

1. 完成本地 H.264、暂停、定位和重播，再尝试另一种内核。
2. 使用双音轨片和本地 SRT、WebVTT 字幕，确认切换对象与屏幕上显示的状态一致。
3. 测试渐进式 MP4、点播 HLS、滚动直播、可用的 RTSP 和 RTMP 源。将直播开关与真实地址相匹配。
4. 竖滑进入下一页后立即反向，再切到后台并恢复。广告中断时记录正片进度。暂停后比较同一帧的滤镜。
5. 连接实际的 DLNA 设备，验证回切后未发生双重发声。

[运行真机检查](DEVELOPMENT.md) · [数据与离线](CACHE.md)
