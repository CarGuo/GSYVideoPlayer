# 17 · Compose 与竖滑验收 / Compose and feed tests

[中文](#cn) · [English](#en) · [View](JAVA_TEST_PLAYBOOK.md) · [测试片源 / Media](VIDEO_URLS.md) · [16.0.0 原手册 / Original guide](https://github.com/CarGuo/GSYVideoPlayer/blob/v16.0.0/doc/COMPOSE_TEST_PLAYBOOK.md)

<a id="cn"></a>

## 分别验证各个入口

| 目标 | 操作 | 通过条件 |
| --- | --- | --- |
| [原生 Compose 播放器](../app/src/main/java/com/example/gsyvideoplayer/session/StandardComposeActivity.kt) | 播放本地视频，暂停后切后台再回前台，恢复播放后切换内核 | 暂停意图保留。同一媒体的普通重组不重启播放。更换内核会创建新会话，原内核不再发声 |
| [竖滑短视频 · 预加载](SHORT_VIDEO.md) | 打开仪表，等候选就绪，连续上滑、反向滑动，轻点暂停再继续，支持倍速时长按并松手 | 画面和声音属于停稳页。命中候选时核对首帧及实际纹理回执。松手恢复原速，后台取消预加载 |
| [双入口示例](../app/src/main/java/com/example/gsyvideoplayer/session/ComposeWidgetsActivity.kt) | 在 `GSYComposePlayer` 与 `GSYVideoPlayerView` 间切换，再切回原生 Compose | 每个入口均有可见视频与前进的播放进度，退出后不会重复发声 |
| [已有 Compose 调用方](COMPOSE_USE.md) | 测试同一个控制器在不同输出间移交，并检查全屏退出和公开截图 | 保留会话和准备次数，旧输出销毁不影响新画面，退出后无重复回调 |

再单独关闭预加载，确认切页仍能正常播放且不报告候选命中。用自己的 HTTP(S) 直播列表时开启「直播列表」，确认预加载、磁盘缓存与自动切换均停用。网络播放和内置样片分开记录。

## 可重复执行的检查

在仓库根目录执行。设置 `SERIAL` 指向已连接的测试手机。第二条命令会重启已安装的 Debug Demo，第三条需要另行安装的 [Compose R8 测试 APK](../tests/r8-consumer/DEVICE.md)，将 `COMPOSE_PACKAGE` 设为其实际包名。

```sh
./gradlew -Pandroid.builder.sdkDownload=false :gsyVideoPlayer-compose:testDebugUnitTest :app:testDebugUnitTest
python3 -B tests/verify-feed.py --serial "$SERIAL" --engine MEDIA3 --engine SYSTEM --engine IJK
python3 -B tests/r8-consumer/run-installed.py --serial "$SERIAL" --package "$COMPOSE_PACKAGE" --compose --runs 2
```

- [竖滑脚本](../tests/verify-feed.py)核对暂停和恢复、长按两倍速、五次预加载接管、反向切换、后台取消与关闭预加载后的切页。有授权时另传 `--engine ALI`。候选就绪不代表屏幕已显示新画面。
- [混淆宿主脚本](../tests/r8-consumer/run-installed.py)每轮按三个内核分别检查三次输出移动。要求 `session` 和 `attempt` 不变、`output` 递增、`starts=1`，并验证进度、实际像素和公开截图。

<a id="en"></a>

## Verify the Compose screen, feed and existing clients

In [Compose widgets](../app/src/main/java/com/example/gsyvideoplayer/session/ComposeWidgetsActivity.kt), switch from `GSYComposePlayer` to `GSYVideoPlayerView` and back. Check real frames and increasing positions for both. The [showcase checks](DEVELOPMENT_EN.md) cover these transitions on the installed Debug Demo.

Use the commands above from the repository root. Set `SERIAL` to an authorized phone and `COMPOSE_PACKAGE` to the separately installed minified Compose host. The feed script restarts the installed Debug Demo.

1. Open the [native Compose screen](COMPOSE_USE_EN.md), pause, background and return. The player should stay paused. Recomposition keeps the same session. Changing engines creates another session and stops the previous engine.
2. Open the [vertical feed](SHORT_VIDEO_EN.md). Check five preloaded handoffs, direction reversal, pause and resume, hold for 2×, release, background cancellation and a switch with preload disabled. Verify each new page using first-frame and texture events. Supply `--engine ALI` only with a licensed app.
3. Test a live HTTP(S) list with live mode enabled. Preloading, disk caching and auto-advance must be disabled. Report network and bundled clips separately.
4. The minified host moves outputs three times per engine. The session and attempt must stay unchanged, output IDs must advance, playback must start only once and both pixel checks and public captures must succeed.

[测试入口](DEVELOPMENT.md) · [Test projects](DEVELOPMENT_EN.md) · [回归矩阵](REGRESSION_17.md) · [Regression matrix](REGRESSION_17_EN.md)
