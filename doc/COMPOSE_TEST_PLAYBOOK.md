# Compose / Java Demo 测试参考手册

> 用途：在 emulator-5554（**1080×2400**）上对 GSYVideoPlayer demo app 做真实回归测试时，
> **不再每次重新滚屏 + dump + find_xy**。本手册沉淀了：
> 1. MainActivity / ComposeDemoListActivity 的 demo 列表入口与定位策略
> 2. 每个 demo 的 Activity 类名、是否自动起播、关键操作步骤、真起播判定信号
> 3. 配套测试脚本入口与已知坑

> 维护人：每发现新 demo 或 demo 行为变更时同步更新本表。
> 最近一次回归：2026-05-20（I 轮，17 个 Compose demo + 3 个 Java demo 全 PASS）

---

## 0. 设备 / 工具约定

| 项 | 值 |
|---|---|
| ADB 设备号 | `emulator-5554` |
| 屏幕分辨率 | `1080 × 2400`（`adb shell wm size`） |
| App 包名 | `com.example.gsyvideoplayer` |
| 主入口 Activity | `.MainActivity` |
| Compose 列表入口 | `.compose.ComposeDemoListActivity` |
| 启动主页 | `adb -s emulator-5554 shell am start -n com.example.gsyvideoplayer/.MainActivity` |

### 配套脚本

| 脚本 | 用途 |
|---|---|
| `doc/test_scripts/` | 输入 `ui.xml + 文本`，输出该文本节点中心点 `X Y`。`text="..."[^>]*?bounds="..."` 不跨节点。 |
| `doc/test_scripts/ X Y EXP LABEL` | Compose demo 真起播脚本：clear logcat → tap → 8s → 校验 `topResumed==EXP` + logcat 信号 + back |
| `doc/test_scripts/ "title" EXP LABEL` | 在 ComposeDemoListActivity 上滚屏定位 title → 调 real_test.sh |
| `doc/test_scripts/java_test.sh X Y EXP LABEL` | Java demo 真起播脚本：进入后自动找 `resource-id 含 start` 的播放按钮 |

### 真起播判定信号矩阵（logcat -d）

| 内核路径 | onPrepared | CURRENT_STATE_PLAYING | 渲染信号 | 进度信号 |
|---|---|---|---|---|
| **IjkPlayer**（默认） | ≥1 | ≥1 | `MEDIA_INFO_VIDEO_RENDERING_START` | `Net speed:` |
| **Media3 短视频队列**（`VerticalShortVideoComposeActivity`） | 无（改用 `GSYFeed`） | 无（改用 `active=true`） | `frameMs=` / `GSYOutput` `textureMs=` | Debug 下输出 `GSYFeed` / `GSYOutput` |
| **EXO**（PlayerFactory.setPlayManager(Exo2PlayerManager)） | ≥1 | ≥1 | `videoSizeChanged` / `videoWidth:` | 16.0.0 支持按实例统计 Net speed (B/s) |
| **Audio**（raw mp3） | ≥1 | ≥1 | 无 | 无 |
| **Java demo（callback 设 null）** | 可能 0 | ≥1 | `MEDIA_INFO_VIDEO_RENDERING_START` | `Net speed:` |

通用统一过滤式（与 real_test.sh（历史本地辅助文件，未随仓库交付） 一致）：
```bash
PREP=$(echo "$LOG"   | grep -c   "onPrepared")
PLAY=$(echo "$LOG"   | grep -c   "CURRENT_STATE_PLAYING")
RENDER=$(echo "$LOG" | grep -cE  "MEDIA_INFO_VIDEO_RENDERING_START|videoSizeChanged|videoWidth:")
NET=$(echo "$LOG"    | grep -c   "Net speed:")
```

---

## 1. MainActivity（Java demo 入口）

> **重要**：item text 显示时被系统大写化（"打开Video" → "打开VIDEO"，"List列表" → "LIST列表"）。
> find_xy.py 必须用大写 keyword 才能匹中。

冷启动 MainActivity，**任务 ID 每次重启会变**，但 demo 项 X 都是 357，cy 列出的是首次 dump 的中心 Y（如卡片高度无改动则可直接复用）。

### 第一屏（顶部，`adb shell am start` 后立刻可见）

| Demo 文本 | 跳转 Activity | (X,Y) | 自动起播 | 备注 |
|---|---|---|---|---|
| 简单播放 | `SimplePlayer.SimpleActivity` | (357, 388) | 是 | 无导航 bar |
| 竖滑短视频 · 预加载 | [`VerticalShortVideoComposeActivity`](../app/src/main/java/com/example/gsyvideoplayer/compose/host/VerticalShortVideoComposeActivity.kt) | (357, 567) | 是 | Media3/IJK/System 队列，英文环境标题为 `Short videos · Preload` |
| **打开VIDEO** | [`PlayActivity`](../app/src/main/java/com/example/gsyvideoplayer/PlayActivity.java) | (357, 746) | 是 | 经典 demo，callback=null 不打 onPrepared 但 render+net 充足 |
| 带控制DEMO | `DetailControlActivity` | (357, 925) | 是 | |
| 完成保留最后一帧 | `KeepLastFrameDemoActivity` | (357, 1104) | 是 | |
| 透明 | `DetailTransparentActivity` | (357, 1283) | 是 | |
| 无UI界面 | `PlayEmptyControlActivity` | (357, 1462) | 是 | |
| **滤镜** | [`DetailFilterActivity`](../app/src/main/java/com/example/gsyvideoplayer/DetailFilterActivity.java) | (357, 1641) | 是 | GLSL 滤镜，验证 GSYVideoType GL Surface 不被污染 |
| 带广告 | `DetailADPlayer` | (357, 1820) | 是 | |
| 带广告2 | `DetailADPlayer2` | (357, 1999) | 是 | |
| 无缝切换 | `SwitchListVideoActivity` | (357, 2178) | 列表，需点列表项 | |
| **LIST列表** | [`ListVideoActivity`](../app/src/main/java/com/example/gsyvideoplayer/ListVideoActivity.java) | (357, 2357) | 是（列表自动起播第一项） | |
| LIST全屏和小窗口列表 | `ListVideo2Activity` | (357, 2526) | 是 | 需略微上滑可见 |

### 滚屏 1 后（按 `swipe 540 1900 540 700 500` × 3）

| Demo 文本 | 跳转 Activity | (X,Y) |
|---|---|---|
| 多任务支持 | `RecyclerViewActivity` | (357, 345) |
| 列表详情切换 | `RecyclerView2Activity` | (357, 524) |
| 列表带广告模式 | `ListADVideoActivity` | (357, 703) |
| 硬解码支持 | `RecyclerView3Activity` | (357, 882) |
| 缓存下载支持 | `DetailDownloadPlayer` | (357, 1061) |
| EXO特有缓存下载支持 | `DetailDownloadExoPlayer` | (357, 1240) |
| 普通 ACTIVITY | `DetailNormalActivityPlayer` | (357, 1419) |
| 自定义EXO | `DetailExoListPlayer` | (357, 1598) |
| EXO自适应清晰度 | `ExoAdaptiveTrackActivity` | (357, 1777) |
| 自定义EXO支持字幕 | `ExoSubtitleActivity` | (357, 1956) |
| 通用字幕非EXO | `SubtitleDetailPlayer` | (357, 2135) |
| 音频 | `AudioDetailPlayer` | (357, 2314) |

### 滚屏 2 后（再 swipe × 3）

| Demo 文本 | 跳转 Activity | (X,Y) |
|---|---|---|
| 缓存下载支持 | `DetailDownloadPlayer` | (357, 263) |
| EXO特有缓存下载支持 | `DetailDownloadExoPlayer` | (357, 442) |
| 普通 ACTIVITY | `DetailNormalActivityPlayer` | (357, 621) |
| 自定义EXO | `DetailExoListPlayer` | (357, 800) |
| EXO自适应清晰度 | `ExoAdaptiveTrackActivity` | (357, 979) |
| 自定义EXO支持字幕 | `ExoSubtitleActivity` | (357, 1158) |
| 通用字幕非EXO | `SubtitleDetailPlayer` | (357, 1337) |
| 音频 | `AudioDetailPlayer` | (357, 1516) |
| IJK 内核 | `KernelDemoActivity` | (357, 1695) |
| PROXY 缓存 | `ProxyCacheActivity` | (357, 1874) |
| **CLEAR CACHE** | （按钮） | (357, 2053) |
| **COMPOSE DEMO 大全** | [`.compose.ComposeDemoListActivity`](../app/src/main/java/com/example/gsyvideoplayer/compose/ComposeDemoListActivity.kt) | **(357, 2232)** |

> **快捷**：MainActivity 任意位置后**滚 2 次到底，COMPOSE DEMO 大全 永远在 (357, 2232) 附近**。

---

## 2. ComposeDemoListActivity（Compose demo 列表，**25 个**）

> 列表 LazyColumn，**卡片高度随 subtitle 长度变化**（多行卡 ≈ 296 px，单行卡 ≈ 178 px），
> 因此**绝对 Y 坐标不稳定**。推荐用 locate_and_test.sh（历史本地辅助文件，未随仓库交付） 滚屏定位。
>
> 但首屏 / 第二屏 demo 在不滚动时坐标稳定，列在表里以备 emergency 直接 tap。

### 25 个 demo 完整索引（源：[ComposeDemoListActivity.kt#L71-L191](../app/src/main/java/com/example/gsyvideoplayer/compose/ComposeDemoListActivity.kt)）

| # | Title | Activity | 自动起播 | 内核 | 已知操作 |
|---|---|---|---|---|---|
| 0 | P0 · Wrapper 基础 | [`BasicWrapperActivity`](../app/src/main/java/com/example/gsyvideoplayer/compose/host/BasicWrapperActivity.kt) | **按钮交互**（"开始播放" @ 178,2074）| Ijk | AndroidView 包装；setStartAfterPrepared(true) 但需先点 startPlayLogic |
| 1 | P0 · Native 详情 | [`DetailNativeActivity`](../app/src/main/java/com/example/gsyvideoplayer/compose/host/DetailNativeActivity.kt) | 是 | Ijk | 经典 |
| 2 | P0 · Native 完整控件层 | [`FullFeatureNativeActivity`](../app/src/main/java/com/example/gsyvideoplayer/compose/host/FullFeatureNativeActivity.kt) | 是 | Ijk | 自绘控件 |
| 3 | P1 · Native 列表 | [`ListPlayNativeActivity`](../app/src/main/java/com/example/gsyvideoplayer/compose/host/ListPlayNativeActivity.kt) | **否** | Ijk | autoPlay=false，需点列表项 |
| 4 | P1 · Native 切换 URL | [`SwitchUrlActivity`](../app/src/main/java/com/example/gsyvideoplayer/compose/host/SwitchUrlActivity.kt) | 是 | Ijk | |
| 5 | P1 · Native 多窗口 | [`MultiWindowActivity`](../app/src/main/java/com/example/gsyvideoplayer/compose/host/MultiWindowActivity.kt) | **否** | Ijk | autoPlay=false，3 Surface 互斥，需点窗口 |
| 6 | P1 · Native 自动连播 | [`AutoPlayListActivity`](../app/src/main/java/com/example/gsyvideoplayer/compose/host/AutoPlayListActivity.kt) | 是 | Ijk | 段间 release+attach |
| 7 | P1 · Native 列表 + 内层全屏 | [`ListWithFullscreenActivity`](../app/src/main/java/com/example/gsyvideoplayer/compose/host/ListWithFullscreenActivity.kt) | 列表型，需点项 | Ijk | |
| 8 | P5 · Native 滤镜 | [`DetailFilterComposeActivity`](../app/src/main/java/com/example/gsyvideoplayer/compose/host/DetailFilterComposeActivity.kt) | 是 | Ijk | withHost 注入 setEffectFilter |
| 9 | P5 · Native 缓存 / 下载 | [`CacheDownloadComposeActivity`](../app/src/main/java/com/example/gsyvideoplayer/compose/host/CacheDownloadComposeActivity.kt) | 是 | Ijk + Proxy | derivedStateOf→remember 已修复 |
| 10 | P5 · Native 字幕 | [`SubtitleComposeActivity`](../app/src/main/java/com/example/gsyvideoplayer/compose/host/SubtitleComposeActivity.kt) | 是 | **强制 Ijk**（PlayerFactory.setPlayManager(IjkPlayerManager)） | |
| 11 | P5 · Native Seamless 切换 | [`SwitchSeamlessComposeActivity`](../app/src/main/java/com/example/gsyvideoplayer/compose/host/SwitchSeamlessComposeActivity.kt) | 列表型，需点 item1 起播 | Ijk | controller 跨页复用 |
| 12 | P5 · Native 前贴片广告 | [`AdInListComposeActivity`](../app/src/main/java/com/example/gsyvideoplayer/compose/host/AdInListComposeActivity.kt) | 是 | Ijk | AD→AutoComplete→正片，buffer 较慢需 16s |
| 13 | P5 · Native Compose 自绘弹幕 | [`DanmakuComposeActivity`](../app/src/main/java/com/example/gsyvideoplayer/compose/host/DanmakuComposeActivity.kt) | 是 | Ijk | Canvas + textMeasurer |
| 14 | **P5 · Native EXO 多源切换** | [`ExoSwitchSourceComposeActivity`](../app/src/main/java/com/example/gsyvideoplayer/compose/host/ExoSwitchSourceComposeActivity.kt) | 是 | **EXO**（PlayerFactory.setPlayManager(Exo2PlayerManager)） | onDestroy 反射还原 IjkPlayerManager（**P0 防回归核心**） |
| 15 | P5 · Wrapper 真并行多窗口 | [`MultiWindowParallelComposeActivity`](../app/src/main/java/com/example/gsyvideoplayer/compose/host/MultiWindowParallelComposeActivity.kt) | 列表型 | Ijk + CustomManager | |
| 16 | 竖滑短视频 · 预加载（en-US：`Short videos · Preload`） | [`VerticalShortVideoComposeActivity`](../app/src/main/java/com/example/gsyvideoplayer/compose/host/VerticalShortVideoComposeActivity.kt) | 是 | Media3、IJK、系统 | [单控制器与预加载验收](SHORT_VIDEO.md)（Debug 日志为 `GSYFeed`/`GSYOutput`） |
| 17 | P5-2 · 悬浮窗（画中画） | [`FloatingWindowComposeActivity`](../app/src/main/java/com/example/gsyvideoplayer/compose/host/FloatingWindowComposeActivity.kt) | **按钮交互** | Ijk | 需 SYSTEM_ALERT_WINDOW 权限 |
| 18 | P5-2 · 多类型列表 | [`MoreTypeComposeActivity`](../app/src/main/java/com/example/gsyvideoplayer/compose/host/MoreTypeComposeActivity.kt) | 列表型 | Ijk | |
| 19 | P5-2 · 图文混排（视频 + WebView） | [`WebDetailComposeActivity`](../app/src/main/java/com/example/gsyvideoplayer/compose/host/WebDetailComposeActivity.kt) | 是 | Ijk | WebView 共存 |
| 20 | P5-2 · 纯音频播放 | [`AudioOnlyComposeActivity`](../app/src/main/java/com/example/gsyvideoplayer/compose/host/AudioOnlyComposeActivity.kt) | **按钮交互** | Ijk(audio) | raw://test33.mp3，进页面后点"播放"按钮；信号只有 prep+play 无 render |
| 21 | P5-2 · 自定义 URL / 本地文件 | [`LocalFileComposeActivity`](../app/src/main/java/com/example/gsyvideoplayer/compose/host/LocalFileComposeActivity.kt) | **按钮交互** | Ijk | "▶ 起播"按钮，"Release"软释放后可再次起播（本次拆分修复点） |
| 22 | P5-2 · MediaCodec 硬解切换 | [`MediaCodecComposeActivity`](../app/src/main/java/com/example/gsyvideoplayer/compose/host/MediaCodecComposeActivity.kt) | **按钮交互** | Ijk + MediaCodec | "▶ 起播"按钮 + "切换硬解 + 重 setUp" |
| 23 | P5-2 · 自定义主题 Controls | [`CustomControlsThemeComposeActivity`](../app/src/main/java/com/example/gsyvideoplayer/compose/host/CustomControlsThemeComposeActivity.kt) | 是 | Ijk | Slider seek + 主题切换 |
| 24 | P5-2 · 折叠屏（BOOK/TABLETOP） | [`FoldComposeActivity`](../app/src/main/java/com/example/gsyvideoplayer/compose/host/FoldComposeActivity.kt) | 是 | Ijk | FLAT/BOOK/TABLETOP、旋转、全屏、真实/注入姿态 |

> v14.0.0 实际为 25 个 entries（index 0..24）；最后一项为折叠屏 Demo。姿态注入用于布局/全屏矩阵，实体设备的传感器与铰链行为须另行验证。

### 滚屏首屏稳定坐标（仅参考，重启后可能错位）

| # | Title | (X,Y) |
|---|---|---|
| 0 | P0 · Wrapper 基础 | (257, 419) |
| 1 | P0 · Native 详情 | (237, 715) |
| 2 | P0 · Native 完整控件层 | (301, 1011) |
| 3 | P1 · Native 列表 | (237, 1307) |
| 4 | P1 · Native 切换 URL | (281, 1603) |
| 5 | P1 · Native 多窗口 | (259, 1899) |
| 6 | P1 · Native 自动连播 | (280, 2195) |

### 推荐定位方式

```bash
# 通用：滚屏直至 dump 包含 title 文本
bash doc/test_scripts/ "P5 · Native EXO 多源切换" "ExoSwitchSourceComposeActivity" "I-EXO"
```

---

## 3. 已知坑（Compose 端）

| 坑 | 位置 | 处理方式 |
|---|---|---|
| `controller.release()` 单调置 `released=true` 让控制器一次性失效 | [GSYPlayerController.kt#L921-L955](../gsyVideoPlayer-compose/src/main/java/com/shuyu/gsyvideoplayer/compose/native_/GSYPlayerController.kt#L921-L955) | I 轮拆为 `release()` 软释放 + `dispose()` 永久销毁。已 commit `74c8a0eb` |
| EXO demo 退出未还原 PlayerFactory 会污染 Java 端 | [ExoSwitchSourceComposeActivity.kt#L66-L72](../app/src/main/java/com/example/gsyvideoplayer/compose/host/ExoSwitchSourceComposeActivity.kt) | onDestroy 反射写回 IjkPlayerManager，回归已验证 |
| Audio demo 多次 release 触发崩溃 | [AudioOnlyComposeActivity](../app/src/main/java/com/example/gsyvideoplayer/compose/host/AudioOnlyComposeActivity.kt) | H 轮已删重复 release |
| Cache demo derivedStateOf 频繁重组 | [CacheDownloadComposeActivity](../app/src/main/java/com/example/gsyvideoplayer/compose/host/CacheDownloadComposeActivity.kt) | 改为 remember |
| Slider 拖拽路径 | [GSYDefaultControls.kt#L144](../gsyVideoPlayer-compose/src/main/java/com/shuyu/gsyvideoplayer/compose/native_/GSYDefaultControls.kt) | `dragging = v.coerceIn(0f, 1f)` 边界已校验 |
| zsh 不 word-split unquoted vars | shell 调用 | 用 `awk '{print $1}'` / `$2` 拆 X Y 再传 |
| python regex `[^/]*bounds=` 跨节点失配 | find_xy.py（历史本地辅助文件，未随仓库交付） | 改 `[^>]*?` |
| swipe 速率 100ms 不生效 | shell | 用 400-500ms |

---

## 4. 标准回归 Checklist（下次执行直接抄）

```bash
# 0. 重启 emulator app
adb -s emulator-5554 shell am force-stop com.example.gsyvideoplayer
adb -s emulator-5554 shell am start    -n com.example.gsyvideoplayer/.MainActivity

# 1. Java demo 基线（独立冷启动）
bash doc/test_scripts/java_test.sh 357 746  PlayActivity        JAVA-Play
bash doc/test_scripts/java_test.sh 357 1641 DetailFilterActivity JAVA-Filter
bash doc/test_scripts/java_test.sh 357 2357 ListVideoActivity   JAVA-List

# 2. 进 Compose demo 大全
adb -s emulator-5554 shell am start -n com.example.gsyvideoplayer/.compose.ComposeDemoListActivity

# 3. 自动起播 demo（17 个）按 locate_and_test 顺序跑
bash doc/test_scripts/ "P0 · Native 详情"            DetailNativeActivity              D2
bash doc/test_scripts/ "P5 · Native 字幕"            SubtitleComposeActivity           Sub
bash doc/test_scripts/ "P5 · Native EXO 多源切换"    ExoSwitchSourceComposeActivity    EXO
bash doc/test_scripts/ "P0 · Native 详情"            DetailNativeActivity              D2-after-EXO   # P0 防回归
bash doc/test_scripts/ "P5 · Native 滤镜"            DetailFilterComposeActivity       Filter
bash doc/test_scripts/ "P5 · Native 缓存 / 下载"     CacheDownloadComposeActivity      Cache
bash doc/test_scripts/ "P0 · Native 完整控件层"      FullFeatureNativeActivity         Full
bash doc/test_scripts/ "P0 · Wrapper 基础"           BasicWrapperActivity              Wrap
bash doc/test_scripts/ "P1 · Native 切换 URL"        SwitchUrlActivity                 SwitchUrl
bash doc/test_scripts/ "P5 · Native 前贴片广告"      AdInListComposeActivity           AD          # 16s buffer
bash doc/test_scripts/ "P5 · Native Compose 自绘弹幕" DanmakuComposeActivity            Danmaku
# en-US 模拟器上标题为 "Short videos · Preload"，使用 GSYFeed/GSYOutput 指标而非旧四要素日志
bash doc/test_scripts/ "竖滑短视频 · 预加载" VerticalShortVideoComposeActivity Vertical
bash doc/test_scripts/ "P5-2 · 图文混排（视频 + WebView）" WebDetailComposeActivity      Web
bash doc/test_scripts/ "P5-2 · 自定义主题 Controls"  CustomControlsThemeComposeActivity Theme

# 4. 手动按钮 demo（5 个）：进入页面后找 "▶ 起播" / "播放" 按钮，本地脚本暂未自动化
#    Audio / LocalFile / MediaCodec / Float / Seamless（item1）
#    Audio：prep+play 即 PASS（无 render/net）
#    LocalFile：▶起播 → Release → ▶起播（验证 release/dispose 拆分）
#    MediaCodec：▶起播 → 切换硬解 + 重 setUp
#    Float：需开 SYSTEM_ALERT_WINDOW 权限

# 5. 列表型 demo（5 个）：进页面后点 item1
#    List / MultiWindow / AutoPlay / ListFull / MoreType / MultiPara

# 6. 整盘 crash check
adb -s emulator-5554 logcat -d -b crash | grep -c "FATAL EXCEPTION"   # 应 == 0
adb -s emulator-5554 logcat -d         | grep -c "ANR in"             # 应 == 0
```

### PASS 判定阈值

| Demo 类别 | PASS 条件 |
|---|---|
| 普通 Ijk 自动起播 | `prep ≥ 1 && play ≥ 1 && render ≥ 1 && net ≥ 1` |
| **Media3 短视频队列** | `GSYFeed` 含 `active=true` 且 `frameMs=` ≥ 0（或 `GSYOutput` 含 `textureMs=`） |
| Audio | `prep ≥ 1 && play ≥ 1` |
| Java demo（callback=null） | `play ≥ 1 && render ≥ 1 && net ≥ 1` |
| 全局 | `FATAL EXCEPTION == 0 && ANR == 0` |

---

## 5. 历史回归记录

| 轮次 | 日期 | 范围 | 结果 |
|---|---|---|---|
| H | 2026-05-19 | P0 修复 | release/dispose 设计 bug 发现 |
| I | 2026-05-20 | 17 Compose + 3 Java demo + lib 修复 | 全 PASS, 0 crash 0 ANR. commit `74c8a0eb` |
| **I-2** | **2026-05-20** | **13 Compose demo (Wrap/D2/FullFeat/SwitchUrl/EXO/D2-after-EXO/Filter/Cache/Subtitle/AdInList/Danmaku/Vertical/Web/Theme)** | **全 PASS, 0 crash 0 ANR. emulator 切回 -gpu host 后 dump 正常** |

### I-2 轮明细（2026-05-20）

| Demo | Activity | 信号 | 状态 |
|---|---|---|---|
| Wrap（手动开始播放）| BasicWrapperActivity | prep=1 play=1 render=9 net=16 | PASS |
| D2 | DetailNativeActivity | prep=1 play=2 render=9 net=16 | PASS |
| FullFeature | FullFeatureNativeActivity | prep=1 play=1 render=9 net=15 | PASS |
| SwitchUrl | SwitchUrlActivity | prep=1 play=2 render=9 net=16 | PASS |
| EXO | ExoSwitchSourceComposeActivity | prep=1 play=2 render=9 net=0（EXO 在 16.0.0 通过 NetworkTransferRate 统计 B/s）| PASS |
| **D2-after-EXO** | DetailNativeActivity | prep=1 play=1 render=5 net=3 Ijk=4 Exo=0 | **P0 防回归 PASS** |
| Filter | DetailFilterComposeActivity | prep=1 play=1 render=9 net=15 | PASS |
| Cache | CacheDownloadComposeActivity | prep=1 play=1 render=9 net=16 | PASS |
| Subtitle | SubtitleComposeActivity | prep=1 play=1 render=9 net=13 | PASS |
| AdInList | AdInListComposeActivity | prep=1 play=2 render=9 net=5 | PASS（16s wait）|
| Danmaku | DanmakuComposeActivity | prep=1 play=1 render=9 net=15 | PASS |
| Vertical | VerticalShortVideoComposeActivity | prep=1 play=1 render=9 net=16 | PASS |
| Web | WebDetailComposeActivity | prep=1 play=3 render=13 net=3 | PASS |
| Theme | CustomControlsThemeComposeActivity | prep=1 play=2 render=9 net=15 | PASS |

> **本轮新发现坑**：emulator AVD `Pixel_7` 在 swiftshader_indirect 模式下渲染失败（屏幕全黑、dump null root）。**修复**：`emulator -avd Pixel_7 -no-snapshot-save -no-boot-anim -gpu host` 启动后恢复正常。
> **PLAYBOOK 修正**：P0 · Wrapper 基础**不是自动起播**，需点列底部"开始播放"按钮（屏幕滚到最底，X≈178 Y≈2074）。表格中 #0 的"自动起播=是"已纠正（改为 builder.setStartAfterPrepared 配合按钮触发）。

## v14.0.0 增量回归

- `GSYPlayerControllerBufferTest`：轮询缓冲值、回调值、边界值及非活动状态；纳入 CI 的 Compose 单测。
- #4259：在 AndroidView 先 onRelease、controller 后 dispose 的顺序下确认 host 和内核资源被释放。
- #4261：IJK + ProxyCache / EXO + ExoCache 分别检查 `bufferPercent`、`isCacheReady`，并确认退出后全局 PlayerFactory / CacheFactory 恢复。
- `FullFeatureNativeActivity`：内嵌和全屏切换显示比例，退出后确认原 `GSYVideoType` 比例恢复。
- `FoldComposeActivity`：FLAT/BOOK/TABLETOP × 横竖屏 × 普通/全屏；未注入时确认真实 FoldingFeature 路径。

发布时实际结果及未覆盖范围见 [V14_RELEASE_REVIEW.md](V14_RELEASE_REVIEW.md)，本清单本身不表示新增用例已执行。


## v14.1.0 增量回归

- `GSYPlayerControllerSpeedTest`：重复 `setUp` 后立即同步默认倍速、builder 指定倍速及延迟挂载、通过 host 修改倍速后的轮询同步；同时核对 `snapshot` 和 `stateFlow`（#4267）。
- `GSYPlayerLifecyclePauseTest`：重复/迟到的缓冲通知、缓冲结束前恢复、后端 `isPlaying=false` 时暂停，以及准备阶段暂停和预加载兼容路径；调用真实 host 状态方法与 `GSYVideoManager.onPause/onResume`，替换媒体后端以确定性重现时序（#4268）。

```sh
./gradlew :gsyVideoPlayer-compose:test
```

这两组共 8 个独立用例，分别运行 Debug / Release，并进入现有 Compose CI 单测。它们验证状态转换和配置同步，不替代真机音视频播放验证。
