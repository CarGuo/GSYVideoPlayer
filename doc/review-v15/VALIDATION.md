# 验证记录、回归与放量手册

> 历史基线。以下发现和原始结果来自 15.0.0。开发版的修改和实测范围见[开发记录](../DEVELOPMENT.md)。

[回到总方案](README.md) · [问题与源码](FINDINGS.md) · [独立用例源码](../../gsyVideoPlayer-compose/src/test/java/com/shuyu/gsyvideoplayer/compose/native_/PlaybackContractReviewTest.kt)

## 一、直接执行

### 1. 本次实际完成的验证

2026-12-25，基线 `9d37a8f`，OpenJDK 21.0.8、Gradle 8.12、AGP 8.9.1、Media3 1.10.1、Robolectric 4.15.1。使用本地已缓存依赖，Gradle 离线运行。未执行发布、应用签名、安装、推送或系统镜像下载。

| 验证对象 | 实际结果 | 能证明的范围 |
|---|---|---|
| [Manager 主机测试](../../tests/rtsp-session/README.md) | 48/48 | 真实 Manager 源文件配合模拟 Looper 和内核，覆盖旧回调、超时、释放顺序和部分回退。未连接 RTSP |
| 原有 Java、Exo、Cast、Compose 单测 | 每变体 10+6+4+12=32，Debug、Release 共 64 次通过，0 跳过 | Java 为字幕与预览，Exo 为缓存容量配置，Cast 为 DIDL 和轮询状态映射，Compose 为缓冲、生命周期与速度。独立用例运行后再次执行原套件通过 |
| 下表独立 Robolectric 测试 | 完整 20 项交付前再次连跑两轮，均为 18 个断言失败、2 个正常对照通过。逐测试名称与错误信息相同 | Android API 33 的 JVM 环境，真实 View、Controller、适配器回调及文件逻辑，使用受控时间、模拟输出边界和临时文件。未在设备上播放 |
| 所有 15 个库的 assembleRelease | 成功 | AAR 可构建，未重打 Demo APK、执行消费者 R8 安装或核验线上仓库 |
| verifyCastDependencyIsolation | 默认 GitHub 与 Maven Central 配置均通过 | 本地生成的 Java、聚合、Cast POM 的指定依赖隔离。不能推导所有传递依赖与 Gradle metadata 均已检查 |
| IJK 两套来源与两套产物 | 3 ABI × 3 个 so，逐项核对 [v15 清单](https://github.com/CarGuo/GSYVideoPlayer/blob/v15.0.0/doc/IJK_FFMPEG6_NATIVE.md) SHA-256，单包与 ex_so 源文件、AAR 内字节一致。ex_so 无其他 ABI | 读取 ELF 所有 PT_LOAD，arm64-v8a、x86_64 为 16384，armeabi-v7a 为 4096。尚无本轮 APK 打包对齐或运行结论 |
| [RTMP 校验](../../third_party/rtmp-client/verify-aar.sh) | 4 个 ABI 及 API、许可证打包检查通过 | 原生静态布局，未执行真实 RTMP 拉流 |
| 已连接设备 | 只读确认一台 PLP110，API 37、arm64-v8a、4096 字节页 | 未更改设备环境。该设备无法代表 16 KiB 真机，未测首帧、耗电、音画、蓝牙、折叠或电视 |

### 2. 如何重跑与判读

在仓库根执行。下列命令针对开发版。原来独立加载的 20 个用例现已原样进入 Compose 测试源集，并只在测试时引入 Exo。首次构建请确保能解析 Gradle 依赖与 Robolectric API 33 测试 JAR，再选择是否使用离线模式。

```bash
python3 tests/rtsp-session/run_host_tests.py

./gradlew --offline :gsyVideoPlayer-java:test :gsyVideoPlayer-exo_player2:test \
  :gsyVideoPlayer-cast:test :gsyVideoPlayer-compose:test :gsyVideoPlayer-proxy_cache:test verifyCastDependencyIsolation

./gradlew --offline verifyCastDependencyIsolation -PPUBLISH_TARGET=mavenCentral
./gradlew --offline :gsyVideoPlayer-ex_so:assembleRelease :gsyVideoPlayer-rtmp:assembleRelease
bash third_party/rtmp-client/verify-aar.sh
```

上面是常规回归与原生检查的最小命令。此次为确保实际重跑，额外用临时 Gradle 设置强制各 Test 任务执行，将 Robolectric 限制到本地测试 JAR，并对 settings 中全部 15 个库执行 assembleRelease。RTMP 脚本需要仓库指定的本地 NDK r22b。

单独筛选评审用例时，原基线为 18 项失败，开发版以全部通过为目标。报告位置为 `gsyVideoPlayer-compose/build/reports/tests/testDebugUnitTest/index.html`。再次跑常规套件会更新这个路径，保留对比结果时先另存测试 XML。

```bash
./gradlew --offline \
  :gsyVideoPlayer-compose:testDebugUnitTest --tests '*PlaybackContractReviewTest'
```

也可以把筛选条件换为 `'*PlaybackContractReviewTest.pausedSeekSurvivesResume'`。常规套件若因 Robolectric 本地包缺失无法运行，按环境问题记录，不能折算成断言失败。稀疏文件用例在临时目录设置 2 GiB 逻辑长度，建议在支持稀疏文件的本地文件系统运行。

| 用例 | 测试名 | 期望 → v15 结果 | 所属 |
|---|---|---|---|
| P01 | `bindingListNeighbourPreservesSpeed` | A 保持 1.5 倍 → 收到 1 倍 | S01 |
| P02 | `lazySetupPreservesHeaders` | 合成头保留 A → 值消失 | S02 |
| P03 | `releasedViewDoesNotRetryAfterNetworkChange` | 释放后启动 0 次 → 1 次 | S03 |
| P04 | `releasedDuringPreparedMustNotStart` | 业务释放后进入 startAfterPrepared 0 次 → 1 次 | S04 |
| P05 | `staleFocusLossCannotReleaseNextPlayer` | B 继续绑定 → B 被解绑 | S05 |
| P06 | `pausedSeekSurvivesResume` | 60,000 ms → 10,000 ms | S06 |
| P07 | `adResumeReachesOnlyAd` | 广告、正片收到恢复次数 (1,0) → (0,1) | S07 |
| P08 | `remoteReasonIsNotEndOfMedia` | remote 原因触发完成 0 次 → 1 次 | E01 |
| P09 | `lossOfFocusIsNotBuffering` | 失焦原因触发缓冲开始 0 次 → 1 次 | E01 |
| P10 | `rawReadsLastByte` | 末字节返回长度 1 → -1 | N03 |
| P11 | `streamHonorsAbsoluteOffset` | 偏移 2 读取 30 → 10 | N03 |
| P12 | `cacheLengthDoesNotWrap` | 2,147,483,648 → -2,147,483,648 | N04 |
| P13 | `latestSetupControlsAutoPlay` | A 自动播换到 B 禁自动播，启动 0 次 → 1 次 | U01 |
| P14 | `releaseCancelsAutoPlay` | 软释放后启动 0 次 → 1 次 | U01 |
| P15 | `reusedHostResumesSampling` | 复用后 550 ms 速度为 1.5 → 1.0 | U01 |
| P16 | `composePreservesBackendError` | (2004,-17) → (0,0) | U02 |
| P17 | `bufferingTogglePauses` | PAUSE 5 → 仍在 BUFFERING 3 | U03 |
| P18 | `latestCastConnectionWins` | 连接顺序 A、B，回调 B、A，最终 B → A | T01 |
| 对照 1 | `controlAutoPlayStartsOnce` | 正常自动启动恰好 1 次 → 通过 | U01 |
| 对照 2 | `controlTrueEndCompletesOnce` | 真实状态 ENDED 完成恰好 1 次 → 通过 | E01 |

**复现边界。** 用例拦截启动函数记录调用，未连接媒体源。倍速与位置用 RecordingManager 记录发给后端的命令。失焦和 Media3 原因码为直接注入回调，投屏用假 Provider 主动倒排。它们证明相应输入下的行为，不能给出真实设备触发频率。P18 在首个断言失败后尚未验证迟到会话释放，P11 的逆读也待首个断言通过后继续。目标为全部 20 项通过，不能去掉有效断言或让失败变成被跳过。逐个修复后把原行为测试移到相应常规源集，跨模块场景保留在可执行集成套件。

### 3. 改造前先建立可比较的指标

在按键事件、Manager 接单、建核开始/结束、数据源打开、首字节、准备完成、请求开播、首音频输出、首视频输出、缓冲、seek、切换、释放开始/结束记录单调时间。建议使用 elapsedRealtime 或同一单调时基的纳秒值，处理不同后端时间戳前先对齐。注明来源和可信度，禁止将 position、壁钟、UI 回调毫秒值混用。

每条记录至少带 sessionId、attemptId、outputId、eventSeq、媒体类型、内核与版本、渲染路径、播放意图、暂停原因、媒体位置、缓存状态、网络档位和错误分类。明细仅本地短期留存，日志不含原始 URL、请求头、文件路径、用户标识或设备序列号。采样关闭时走轻量空实现，打开后限制队列大小与写盘频率，记录丢弃数。

| 指标 | 计算与边界 | 误判防护 |
|---|---|---|
| 起播成功与首帧 TTFF | 点击到当次播放在目标可见输出首次提交视频帧，分别报告冷、热、预加载以及缓存命中。成功率按首帧到达且未超时的有效请求数 / 有效请求数 | prepared、PLAYING 和占位 Surface 不算。首帧因输出重建再到达另记。纯音频另算首音频。用户主动取消独列并保留全量请求漏斗 |
| 感知首帧与黑屏 | 带帧号/色块的本地样片，采集 UI 点击到屏幕上第一个正确像素，另算输出交接最后旧帧到首个正确新帧 | 内核回调只证明渲染事件。黑色视频内容与黑屏分开，不能只按亮度判断。硬件受保护内容不读回像素 |
| 重缓冲 | 首帧后有播放意图且未受抑制时，重缓冲累计时间 / (实际播放时间 + 重缓冲时间)，另报次数/播放小时、最长一次及恢复率 | 起播、主动暂停、主动 seek、切换与后台抑制单独计时。重复 START 合并，不重复累加 |
| 拖动、切源、切屏 | 最后有效 seek 到确认、到首个正确目标帧分别计时。切源另报成功率、回退率、位置误差、双声和黑帧间隔 | 按定位模式和关键帧间隔评价误差。快速重复操作只让最后请求提交，旧请求记取消原因 |
| 流畅度 | UI 用 FrameTimingMetric / Perfetto 的帧超期分布，视频用各解码器输出、实际渲染、丢弃与缓慢帧计数 | 按刷新率、帧率、分辨率分组。UI 卡顿与视频丢帧分报，无可靠分母只报计数。[Macrobenchmark 指标](https://developer.android.com/topic/performance/benchmarking/macrobenchmark-metrics) |
| 稳定性与资源 | 播放失败率、每千次启动的崩溃、每百小时 ANR、原生错误、释放耗时、Java/native/GPU 内存、PSS、线程、FD、Decoder 和 Surface 活跃数 | 一逻辑播放最多计一次最终失败，保留各尝试明细。记录资源归还后的稳定值和增长趋势，PSS 单点上涨不直接判泄漏 |
| 功耗、流量与质量 | 每播放分钟能耗、CPU 时间、温度状态、实际网络字节、缓存命中字节、未消费预载字节。直播报告距直播边缘偏差与恢复耗时 | 同亮度、音量、刷新率、网络和温度。无可信功耗计量则单报 CPU/热状态，不能换算实测电量。设备总流量不能当单流速度 |
| 音画与字幕 | 统一时标测试片同步闪光和脉冲，测相对源的 A/V 偏差、30 分钟漂移、seek 后再同步。字幕以 cue 起止时间与显示差衡量 | 扬声器、有线与蓝牙分测。时间线推进或静音播放不证明声音正确。缺少同步采集设备时标未验证 |

可按 [AnalyticsListener](https://developer.android.com/reference/androidx/media3/exoplayer/analytics/AnalyticsListener) 接 Media3，IJK/系统后端按实际支持的渲染和缓冲回调实现，Ali 接 SDK 事件。首帧、总线事件和用户可见性至少做一次同场对齐。只记录应用能观察的事实。

### 4. 可直接排期的回归矩阵

所有媒体使用获准的本地样片或自建测试端，固定素材哈希、编码、分辨率、帧率、GOP、网络脚本和预期。优先用仓库 [test.mp4](../../app/src/main/res/raw/test.mp4) 做文件路径冒烟。增加带帧号和同步音轨的样片用于像素与 A/V 验证。测试包使用独立应用 ID 和自有测试目录，不复用或清空用户目录。

| 层级 | 场景与工作量建议 | 通过依据 |
|---|---|---|
| 每次相关变更 | 原 48 项、四模块单测、对应已迁入回归。状态机用虚拟时钟和可控适配器，随机生成合法/乱序序列，保存失败种子 | 旧事件无副作用，结果和资源回收各一次，取消后不再起播。包含回调内再入、两个 Manager 相同 URL、旧输出迟到和异常退出 |
| 数据层变更 | 本地文件、assets、content、顺序流。代理模拟 200/206/416、改 ETag、缺长度、停读、302、分片缺失、配额不足、缓存目录切换。8 个以上并发请求用合成请求头核对归属 | 完整文件与原件哈希一致。离线模式无外网请求，未完成不声称完整，不误删旧输出。取消后无监听或下载工作残留 |
| 内核变更 | IJK 软解/可用硬解、Media3、系统、Ali 各跑支持的 MP4、音频、暂停、定位、倍速、静音、循环、起播前退出、坏源。HLS、DASH、RTSP、RTMP 只在声明支持的组合跑 | 同一命令的可观察结果一致。不支持有明确返回。每种后端至少一个渲染成功样本与一个真实失败样本。检查异常分类、线程和首音频输出 |
| UI 或输出变更 | XML、Compose、列表、小窗、全屏、横竖屏、折叠、分屏。Surface/Texture/GL 各做 100 次切换。叠加暂停封面、字幕、截图、滤镜重设、后台 30 s 后返回 | 帧号正确、无旧源像素、无音源串播、持续黑屏、错误旋转、重复回调或悬挂输出。无障碍、文字缩放和常亮状态恢复 |
| 弱网和直播 | 使用本地可控测试端，依次稳定播放、限速低于当前码率、断流 5 s、恢复、退后台、回前台。另测 HLS 主清单变轨、直播窗口过期、RTSP 重定向和 RTMP 断后重拉 | 有界恢复或明确终止，暂停期间不偷偷重试。直播目标落在有效窗口，报告恢复耗时和直播延迟，不能拿 VOD seek 目标验收 |
| 多路、切源、广告 | 滚动 1,000 项、同时两路不同内核、50 次快速换源、预载中退出、广告中插切前后台。有限解码能力设备加入资源拒绝 | 新旧请求隔离、同组仅一个可听音源、旧任务被取消。预载不占满解码器，未消费网络字节可解释 |
| 投屏变更 | 假 Provider 乱序、迟到、单侧 SOAP 失败、轮询超时。再做本地 Loopback 与一台真实 DLNA 接收器，覆盖音量拒绝、换设备、切网和断开 | 最终设备正确，终止后无命令，控制拒绝不误判结束，切回本地位置可信。Loopback 不能代替真实电视兼容 |
| 原生、打包变化 | 核心 API 23 消费者、可选 Cast API 26+、主流中低端 ARM64、受支持的 ARMv7、x86_64、现有 16 KiB 真机。双渠道分别解依赖，R8 打开且不复制 Demo 规则 | API/ABI 差异有说明，AAR、APK/AAB split 库集合、哈希、LOAD 与打包正确。真机启动、JNI、首帧、声音、seek 与回收均有记录。缺设备时标缺口 |
| 候选发布 | 单流连续 2 h、反复切源与全屏 30 min、后台恢复和故障注入。核心发布前安排一次 8 h 长稳 | 无新增崩溃、ANR、资源耗尽、无界增长与音画持续漂移。结束后逐项核对会话、FD、线程、Surface、音频焦点、计时器和缓存占用 |

现成资料可直接复用 [Java 手册](../JAVA_TEST_PLAYBOOK.md)、[Compose 手册](../COMPOSE_TEST_PLAYBOOK.md)、[Cast 手册](../CAST_TEST_PLAYBOOK.md)、[原生记录](../IJK_FFMPEG6_NATIVE.md) 与 [RTMP 说明](../../third_party/rtmp-client/README.md)。设备不足记录未覆盖，不能把同一机器多轮记成多台，也不因测试矩阵新增模拟器或下载系统镜像。

### 5. 性能如何比较

1. **固定对照**。A 为 v15 基线，B 为候选。先在同一二进制上做 A/A 噪声测试，固定构建类型、R8、ABI、刷新率、编解码、音量、供电和网络。使用 release 等价、可分析的独立测试应用，不在 Debug 构建估算线上耗时。
2. **分层采样**。每组合预热 5 次，冷进程、热进程、冷缓存、暖缓存、预载命中单列。采用 ABBA 或随机交错顺序，先各 30 次发现大幅变化，关键组合各至少 100 次评估 P95。P99 样本不足时只给明细，不作稳定结论。首帧失败进入失败率，不能靠丢弃失败改善耗时。
3. **只改一个变量**。先比较会话改造前后，再按同一内核测渲染类型、缓存策略、解码路径。后端对照另列。记录中位数、P95、样本数、分机型变化与不确定性。建议按设备和运行批次重采样估计 95% 区间，区间跨越退化线时补样。
4. **定位到代码阶段**。用 Perfetto 的主线程、调度、Binder、磁盘、FrameTimeline 和自定义 Trace 段定位。对代理启动、占位 EGL、建核、Surface 挂接、首帧、截图、关闭分别记录。StrictMode 仅用于定位，最终跑分关闭诊断放大器。
5. **保留可复核证据**。每一组交付设备配置、样片标识和哈希、构建 SHA、事件序列、摘要、异常轨迹、测试结果和未覆盖项。使用本地保存的匿名运行编号，不能将用户播放地址、授权头或媒体内容写入报告。

建议使用下列字段作为每轮明细的起点。单位固定为毫秒、字节和计数，未知值留空，未成功填明 cause。实际样本与分位数摘要分开存。

```text
run_id,build_sha,scenario,device_group,api,abi,page_bytes,engine,codec,output,asset_id,network,cache_mode,cold_start,attempts,ttff_ms,visible_ms,seek_frame_ms,rebuffer_ms,playing_ms,rendered_frames,dropped_frames,release_ms,peak_pss_bytes,steady_pss_bytes,fd_delta,thread_delta,result,cause
```

**以下为原始候选标准。** 单机首画面和定位已完成首轮对照，见[性能对照](../DEVELOPMENT.md#性能对照)。其余指标按实际采集范围判断。 首轮采完 A/A 和 A/B 后保存阈值与变更理由。不能为了让候选构建通过而临时提高阈值。

| 类别 | 初始判断规则 | 未达标时的动作 |
|---|---|---|
| 确定性正确性 | 本批回归与原套件全过。误删、请求错用、错误会话发声、释放后启动、坏缓存标为完整均为 0 | 停止相关改动放量，先复现并修复。性能改善不能抵销这些问题 |
| 首帧、seek 和输出切换 | 同设备同源 P95 相比基线的增加不超过 max(基线的 5%, 30 ms)，同时报告首次画面、失败率和黑屏间隔 | 拆开主线程等待、缓存、解码器、Surface 和慢源。对照数据不足时暂缓切默认 |
| 视频与界面 | 固定脚本重缓冲时长占比、视频丢帧率、UI 超期帧率分别最多增加 0.2 个百分点。局部高频长卡顿单独检查 | 分层回看轨迹，确认是否由重组、同步读、GL 编译或后台争用引起。低基数时同时看绝对事件 |
| 内存与资源 | 同分辨率、同 UI 资源稳态 PSS 增幅目标不超过 5%。固定轮次后等待 30 s，比较后五个批次活跃资源斜率。已归还会话的专属句柄应为 0 | 区分预热池平台期和持续增长。连续上升必须查分配栈、引用链和 FD，不以强制 GC 通过 |
| 功耗与同步 | 同环境稳定播放 30 min，能耗增幅目标不超过 5%。实验室同步片先以绝对 A/V 偏差 P95 ≤80 ms、30 min 漂移 ≤40 ms 为候选值 | 按音频路径、倍速、采样率分桶。计量能力不足则暂不下结论，不把候选标准称为行业规范 |
| 稳定性 | 自有回归不得有新增崩溃、ANR、卡死和不可恢复黑屏。线上或合作宿主按同机型、同版本与对照比较失败率、无崩溃播放率和 ANR | 新增致命堆栈或可信的显著退化立即回退对应路径。罕见故障用分母和置信区间判断，少量零故障样本不能宣布可靠 |

### 6. 发布、退回与验证闭环

- **改动前**。保存公共 API、Kotlin 可调用形式、反射构造器、老回调顺序、资源 ID 和 POM 依赖树。选一个旧 Java 自定义播放器、一个 Compose 页面和一个自定义 Manager 作为外部消费者，分别验证只换二进制和重新编译。
- **旁路阶段**。给新状态转换输入同一事件序列，仅记录差异。禁止旁路实例再开解码器、网络连接、音频或文件写入。对预期修复建立明确差异清单，意外差异必须解释。
- **内测阶段**。开关由宿主在创建会话时注入，可分别选择执行路径、数据源和输出。固定到本次会话结束。可先验证普通 VOD，再验证列表和全屏，最后覆盖直播、广告与投屏。遇错误保留可重放的最短命令序列。
- **兼容回退**。保留上一稳定实现和依赖坐标。新缓存使用独立版本目录，确认可读再迁移，暂不清理旧目录。回退时关闭新写入、取消关联任务、待使用者退出后再切路径。禁止把已经确认会误删文件或错用请求头的旧路径当作兜底。
- **分发阶段**。库自身不能替所有接入者做在线灰度。对有控制权且获授权的宿主可采用内部 → 1% → 5% → 25% → 全量，按稳定用户分组，保留对照。每档至少覆盖一轮高低峰并达到预先约定的样本量。无宿主数据时采用预发布版本、示例矩阵和合作方反馈，不能声称完成线上验证。
- **回退演练**。选同一批本地样例执行旧→新→旧。核对音量、播放位置、旧缓存读取、释放、重复回调及离线项目完整性。可独立停用单个新路径。已分发且无开关的 SDK 需要宿主更新依赖并重新发版，不能承诺远程即时回滚。
- **验收材料**。每项工单附失败复现、修复后相同断言、版本注释、真实设备或明确缺口、性能对照、消费者兼容结果及回退记录。对外发布和数据传输另需授权。

## 二、深度交互

**可靠性来自可证伪的行为约束和实际对照。** 本轮最强的证据是可独立重跑的 18 条行为偏差与两条正常对照，以及产物核验。风险最大的证据缺口是真机有画面和有声音时的结果、复杂网络下的数据一致性、反复交接时的资源回收、真实电视和下游 R8 消费者。历史 [v15 原生验证](https://github.com/CarGuo/GSYVideoPlayer/blob/v15.0.0/doc/IJK_FFMPEG6_NATIVE.md) 已说明此前部分测试静音且无视频 Surface，不能充当这里的画面、音质或功耗基线。

第一批改造完成后，先让独立用例与正常回归全部通过，再决定是否让新会话实际接管。若只完成小范围修复，按该变更对应的工单验收，不需要等待全部架构阶段。若要改变默认内核、渲染或交付坐标，则需另有消费者兼容和分设备收益证据。
