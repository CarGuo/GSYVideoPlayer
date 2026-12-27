# CAST_FEATURE_PLAN — 投屏能力规划

> 立项日期：2026-07-01
> 分支：`feature/cast-capability`
> 基线：master @ `v13.1.0`（commit `5cbab191`）；13.2.1 起按可选 module 交付协议实现
> 关联文档：[CAST_RECEIVER_DESIGN.md](./CAST_RECEIVER_DESIGN.md) · [CAST_TEST_PLAYBOOK.md](./CAST_TEST_PLAYBOOK.md) · [ARCHITECTURE.md](./ARCHITECTURE.md)

---

## 0. 首要红线（不可破坏项）

本次投屏能力的 **零号约束**：**不得破坏 GSYVideoPlayer 已有任何能力**。

具体展开为：

1. **不改动播放内核**：`IJK / EXO(Media3) / System` 三大内核代码零改动，投屏能力通过 **内核 SPI（CastCapability / CastProvider / CastSession）** 挂接，UI overlay + 管理层与主播放器解耦。
2. **不动 `gsyVideoPlayer-java` 公共 API**：`GSYBaseVideoPlayer`、`StandardGSYVideoPlayer`、`GSYVideoControlView`、`GSYVideoManager` 等对外 API 只允许**新增方法**，不改签名、不改语义、不改默认行为。SPI 接口以新增形式引入。
3. **不改 Demo 默认行为**：`MainActivity` 现有 39 个入口按钮的顺序/文本/回调保持不变；投屏 Demo 作为**新按钮追加到列表末尾**。
4. **协议实现独立发布**：协议无关 SPI 留在 `gsyVideoPlayer-java`；jUPnP/Jetty 和 DLNA Provider
   仅由可选的 `gsyvideoplayer-cast` 发布，默认播放器 POM 不得传递这些依赖。
5. **不改测试基线**：J 轮基线的 4 项基础能力（播放/暂停、拖动进度、全屏切换、切换内核）在 `DetailPlayer` 上 100% 通过率必须保持；`java_cold_smoke.sh` 的 38/39 (97.4%) 通过率不允许下滑。
6. **不引入必选新依赖到主 AAR**：投屏依赖 `jUPnP 3.0.3`（DLNA/UPnP）以可选方式引入；三方厂商 SDK（乐播等）保持 flavor / 独立 aar 分发。

每一次 PR 合入前，必须回归下列 4 个断言：

- `./gradlew assembleDebug` 全绿
- `./gradlew :gsyVideoPlayer-java:test :gsyVideoPlayer-cast:test` 全绿
- `bash doc/test_scripts/java_basic_regression.sh "Detail模式"` 全绿
- `bash doc/test_scripts/java_cold_smoke.sh` ≥ 38/39

---

## 1. 能力目标

> 第 2、3 节展示 v16.0.0 的实际架构。下表保留立项时的验收目标，第 4、6 至 8 节保留立项时的规划，不代表已交付的功能或测试结果。

在 GSYVideoPlayer 上补齐"投屏"能力，覆盖 5 个可断言的能力点：

| 编号 | 能力 | 判据 |
| --- | --- | --- |
| Cast-A | 设备发现 | 5s 内 `onDeviceListChanged` 收到至少 1 台设备 |
| Cast-B | 连接投屏 | `ConnectCallback.onConnected` 成功，随后进入 `LOADING/PLAYING`，耗时 < 5s |
| Cast-C | 远端起播 + 本地暂停 | 远端 `PLAYING` + 本地 `changeUiToPauseShow` |
| Cast-D | 远端 seek 回传 | `SessionListener.onPositionChanged` 回报的位置与目标差 ≤ 2s |
| Cast-E | 退投恢复本地 | 断开后 `onSeekComplete` 到远端最后 position，本地恢复 `CURRENT_STATE_PLAYING` |

---

## 2. 分层架构

[播放器分层](./ARCHITECTURE.md)中，Demo 负责本地与远端的播放交接，协议实现通过 SPI 接入。

```text
app 发送端
  MainActivity → CastDemoActivity → SampleCastControlVideo（继承 StandardGSYVideoPlayer）
  ├─ sample_cast_video.xml 中的 cast_entry → AlertDialog 选择设备
  └─ cast_remote_overlay 提供远端播放、暂停、定位与断开操作
                  ↓ GSYVideoManager.instance().getCastCapability()
gsyVideoPlayer-java（minSdk 23）
  CastCapability 管理已注册的 Provider、设备列表和当前会话
  ├─ CastProvider 负责发现与建连 → ConnectCallback.onConnected(CastSession)
  └─ CastSession 接收播控命令 → SessionListener 回报状态、进度和错误
                  ↓ Demo 显式注册 JupnpDlnaProvider
gsyVideoPlayer-cast（可选，minSdk 26）
  ├─ JupnpDlnaProvider 通过 jUPnP 发现设备，创建 JupnpDlnaSession
  └─ JupnpDlnaSession 通过 JupnpActions 发命令，使用 PollRound 汇总轮询结果
                  ↓ DLNA / UPnP
接收端
  ├─ 局域网 DLNA 设备
  └─ 同机 Demo 的 DevReceiverService（:dlna 进程）
```

连接成功后，`SampleCastControlVideo` 释放由当前页面持有的本地播放，显示遥控层，再调用 `setMediaItem`。点击遥控层的“断开投屏”会请求远端停止。只有确认 `STOPPED`、当前页面仍在前台且播放源和会话仍匹配时，才按最后进度恢复本地播放。普通控制失败或位置查询失败不会自动切回本地。

---

## 3. 模块划分

### 3.1 独立发布可选投屏 module

协议无关 SPI 保留在 `gsyVideoPlayer-java`；jUPnP DLNA/UPnP 实现由
`gsyVideoPlayer-cast` 独立发布。默认播放器不传递 jUPnP/Jetty，维持 API 23 下限；只有显式
依赖投屏 artifact 的应用受 Jetty 约束要求 API 26。v16.0.0 提供 DLNA 实现，Chromecast、乐播等仅为可扩展方向。

### 3.2 SPI 与协议实现目录

```text
gsyVideoPlayer-java/src/main/java/com/shuyu/gsyvideoplayer/cast/
├── CastCapability.java        （管理协议、设备与当前会话）
├── CastProvider.java          （发现与建连接口）
├── CastSession.java           （会话生命周期与播控接口）
├── CastState.java             （会话状态）
├── CastListener.java          （设备列表、会话状态与错误回调）
├── SessionListener.java       （会话状态、进度与错误回调）
├── CastDevice.java
└── CastMediaInfo.java

gsyVideoPlayer-cast/src/main/java/com/shuyu/gsyvideoplayer/cast/dlna/
├── DidlLite.java              （媒体元数据）
├── JupnpDlnaProvider.java     （设备发现与建连）
├── JupnpDlnaSession.java      （命令调度与会话状态）
├── JupnpActions.java          （AVTransport 与 RenderingControl 操作）
└── PollRound.java             （汇总一轮播放状态与位置查询）
```

> 注：`gsyvideoplayer-cast` 的 POM 统一传递 jUPnP/Jetty，并通过 AAR Manifest 合并所需 Service
> 与组播权限；基础 AAR 的 classpath、Manifest 和 minSdk 均不受影响。

### 3.3 App 层：本地 loopback 接收端

回环接收端只在 Demo 中提供。授予悬浮窗权限后，`DevReceiverService` 在 `:dlna` 进程中作为 `mediaPlayback` 前台服务运行，用 `LoopbackDeviceFactory` 创建并注册 jUPnP `MediaRenderer:1`。

```text
app/src/main/java/com/example/gsyvideoplayer/
├── cast/
│   ├── DevReceiverService.java
│   ├── LoopbackDeviceFactory.java
│   ├── LoopbackAvTransportService.java
│   ├── LoopbackRenderingControlService.java
│   └── CastReceiverFloatingWindow.java
└── video/
    ├── CastReceiverPlayer.java
    └── manager/CastReceiverManager.java
```

`LoopbackAvTransportService` 将播控命令交给 `CastReceiverFloatingWindow`。窗内的 `CastReceiverPlayer` 通过独立的 `CastReceiverManager` 使用 `IjkPlayerManager`。`LoopbackRenderingControlService` 只记录音量与静音值，不调节实际播放音量。

---

## 4. 里程碑与推进节奏

| M | 内容 | 交付物 | 回归动作 |
| --- | --- | --- | --- |
| **M0**（本轮） | 分支 + 3 份规划文档 + ARCHITECTURE 追加 | 本 PR | 无源码改动，仅 doc/ 增加 |
| **M1** | 在 `gsyVideoPlayer-java` 内新增 cast 目录 + SPI 空骨架（CastCapability / CastProvider / CastSession），`app` 不新增依赖 | 空实现可编译 | 跑 basic_regression + cold_smoke，确认无回归 |
| **M2** | jUPnP 3.0.3 DLNA/UPnP 缺省实现：设备发现（SSDP + Registry Listener）+ AVTransport1 起播 / 暂停 / Seek / Stop；App 层 `DevReceiverService(:dlna)` 前台 Service 起 jUPnP `LocalDevice` + `LoopbackAvTransportService`，用于单机自投自收 | Demo 中新增"投屏DEMO"入口，与本机 loopback receiver 起播通链 | Cast-A ~ Cast-E 全绿 + 原有能力零回归 |
| **M3** | 位置同步、退投恢复、异常回退（`onCastError`） | `SampleCastControlVideo` + `CastOverlay` 上线 | 端到端回归 |
| **M4** | 扩展：Chromecast provider、字幕投屏、Header 透传、乐播 SDK 挂载点 | 各 provider 各自实现 SPI，独立可选 | 各 provider 独立回归 |

**每个 M 单独提交 PR**，PR 合入前必跑第 0 节 4 项断言。

---

## 5. 对已有能力的影响面盘点

| 已有能力 | 影响 | 缓解 |
| --- | --- | --- |
| [MainActivity.java](../app/src/main/java/com/example/gsyvideoplayer/MainActivity.java) 39 个入口 | 追加 1 个按钮 | 追加到 layout 末尾，不改 id/顺序；`java_cold_smoke.sh` 更新为 40/40 |
| [StandardGSYVideoPlayer.java](../gsyVideoPlayer-java/src/main/java/com/shuyu/gsyvideoplayer/video/StandardGSYVideoPlayer.java) | 零改动 | 投屏按钮/UI 走 Demo 子类 `SampleCastControlVideo`，不修改父类 |
| [video_layout_standard.xml](../gsyVideoPlayer-java/src/main/res/layout/video_layout_standard.xml) | 零改动 | 投屏按钮放 Demo 层 layout：`sample_cast_video.xml` |
| [PlayerFactory](../gsyVideoPlayer-java/src/main/java/com/shuyu/gsyvideoplayer/player/PlayerFactory.java) 三内核切换 | 零改动 | 投屏通过 SPI 与内核解耦 |
| [ARCHITECTURE.md](./ARCHITECTURE.md) | 架构说明 | 对齐分层原则 |
| [gradle/dependencies.gradle](../gradle/dependencies.gradle) | 追加 `jUPnP 3.0.3` 可选依赖 | 仅由可选的 `gsyVideoPlayer-cast` 模块引入 |
| [gsyVideoPlayer-cast/build.gradle](../gsyVideoPlayer-cast/build.gradle) 发布配置 | 独立发布协议实现 | SPI 保留在 `gsyVideoPlayer-java`，DLNA 实现由 `gsyvideoplayer-cast` 提供 |

---

## 6. ARCHITECTURE.md 追加行（预告，在 M0 末尾提交）

将在 [ARCHITECTURE.md](./ARCHITECTURE.md) 表格中维护投屏分层说明：

| 能力 | 所在层级 | 设计说明 |
| --- | --- | --- |
| 投屏（DLNA / Chromecast） | UI overlay + 内核 SPI（CastCapability / CastProvider / CastSession） | 内核只负责本地时间线；投屏走 jUPnP 3.0.3 DLNA/UPnP 缺省实现（AVTransport1），第三方厂商实现（Chromecast/乐播）通过同一 SPI 挂接；投屏中本地暂停并保留 UI，退投时按远端最后 position 恢复本地播放。 |

---

## 7. 风险清单

| 风险 | 影响 | 应对 |
| --- | --- | --- |
| jUPnP SSDP 组播权限被路由器屏蔽 | 发现不到设备 | 提供"手动输入 IP"回退入口；`WifiManager.MulticastLock` 全程保持 |
| 本地文件投屏需 HTTP 化 | 安全 / 端口冲突 | jUPnP 内建 StreamServer 承担 URI 服务，随机端口，退投立即关闭 |
| 电视端 Header/DRM 兼容差 | 部分源无法投 | 白名单降级：会话回调 `onCastError` → 回退本地播放 |
| jUPnP 依赖体积增量 | AAR 变大 | 只在启用 cast 源集时打入；下游不用投屏时零增量 |
| 三方 SDK license | 主库污染 | Chromecast / 乐播作为 flavor / 独立 aar 分发，实现 SPI 挂接 |
| Compose 端集成 | 生命周期泄漏 | 复用 [LifecycleBridge.kt](../gsyVideoPlayer-compose/src/main/java/com/shuyu/gsyvideoplayer/compose/common/LifecycleBridge.kt) 现有机制 |

---

## 8. 下一步

1. 落地本文件 + `CAST_RECEIVER_DESIGN.md` + `CAST_TEST_PLAYBOOK.md`（M0）
2. 在 [ARCHITECTURE.md](./ARCHITECTURE.md) 追加投屏一行
3. 打 M0 PR，通过第 0 节 4 项回归后进入 M1

---

## 9. 变更记录

| 日期 | 版本 | 内容 |
| --- | --- | --- |
| 2026-07-01 | v0.1 | 立项，M0 规划文档落地 |
| 2026-07-01 ~ 2026-07-02 | v0.2 ~ v0.13 | **历史迭代（已废弃架构）**：早期分支曾探索"独立发布 module + 自研 HTTP/JSON 私协议 + 桌面 JVM 接收器 + 单机自研 mDNS 广播 + adb loopback 兜底"路线，历时 12 版迭代，其间涉及的独立 module、私协议控制服务器、私自定义 mDNS 广告/解析组件、单机 loopback 通知栏命名等**均已在 v0.14 整体下线**，仅保留能力目标（Cast-A~E）与红线约束不变。若需追溯历史决策，见 git 历史 v0.2~v0.13 commit 段。 |
| 2026-07-02 | v0.14 | **架构重定向到 jUPnP 3.0.3 DLNA/UPnP + 内核 SPI**：（1）取消独立发布 module，投屏能力（`CastCapability` / `CastProvider` / `CastSession` 三件 SPI + `dlna/` 缺省实现）并入 `gsyVideoPlayer-java`；（2）线上真投屏与本地验收**统一走 DLNA/UPnP 标准协议**——`DlnaCastProvider` 通过 jUPnP `Registry` + `RegistryListener` 做 SSDP 发现，`DlnaCastSession` 封装 `AVTransport:1` action（`SetAVTransportURI` / `Play` / `Pause` / `Stop` / `Seek` / `GetPositionInfo`）；（3）单机自投自收验收工具重构为 `DevReceiverService(:dlna)`：前台 Service (`foregroundServiceType=mediaPlayback`) 内起 jUPnP `UpnpService`，注册 `LocalDevice: urn:schemas-upnp-org:device:MediaRenderer:1` + `LoopbackAvTransportService`（AVTransport1 Service 实现，action 回调驱动本机播放器），设备名按 jUPnP UDN 规范生成；（4）废弃全部自研 HTTP/JSON 端点、自研 mDNS 广告/解析组件、adb reverse 兜底路径；（5）第三方厂商（Chromecast / 乐播）实现同一 SPI，作为可选 flavor / 独立 aar 挂接。 |
| 2026-08-19 | v0.15 | **发布边界修正**：保持 v0.14 的标准 SPI 和 DLNA 协议不变，把 `JupnpDlnaProvider` / `JupnpDlnaSession`、jUPnP 与 Jetty 迁入独立 `gsyvideoplayer-cast` artifact。根因是 Jetty 9.4.53 的 `MethodHandle.invoke` 会把所有默认消费者的 Dex 下限抬到 API 26；拆分后默认播放器保持 Media3 1.10.1 的真实 API 23 下限，只有显式投屏消费者要求 API 26。 |

---

## 10. 历史章节归档说明

原文档 §10（GSY-Cast v1 自研 HTTP/JSON 协议规格）、§11（M4 现状盘点）、§12（M5-a JavaFX Backend）、§13（M5-b 竞态修复 + UI 反向桥）、§14（M6 UX 补齐三件套：Disconnect / Polling / Lifecycle Gate）**均描述的是 v0.2~v0.13 期间的废弃架构**（自研私协议控制端点、桌面 JVM 接收器、单机自研 mDNS 广告与解析组件、adb loopback 兜底、HeadlessPlayerBackend / JavaFxPlayerBackend 等），与当前 v0.14 落地的 **jUPnP 3.0.3 DLNA/UPnP + 内核 SPI (CastCapability/CastProvider/CastSession) + DevReceiverService(:dlna)** 架构不再吻合，故在本次整理时整体下线以避免误导后续实现者。

如需追溯历史决策（例如为何一度放弃 UPnP 走自研协议、又为何回归 DLNA），请查阅 git 历史中 v0.2~v0.13 对应的 commit。当前落地方向以本文件 §0~§9 + [CAST_TEST_PLAYBOOK.md](./CAST_TEST_PLAYBOOK.md) 为准。
