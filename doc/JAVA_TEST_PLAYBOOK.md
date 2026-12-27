# 17 · View 与 Java 控件验收 / View and Java widget tests

[中文](#cn) · [English](#en) · [Compose](COMPOSE_TEST_PLAYBOOK.md) · [测试片源 / Media](VIDEO_URLS.md) · [16.0.0 原手册 / Original guide](https://github.com/CarGuo/GSYVideoPlayer/blob/v16.0.0/doc/JAVA_TEST_PLAYBOOK.md)

<a id="cn"></a>

## 用同一条视频核对两种入口

在已安装 17 Demo 的 Android 8.0 及以上真机上打开首页。用「播放内核」依次选择 Media3、系统播放器、IJK。阿里云需测试应用授权。首页的选择只影响随后打开的页面。Demo 页面使用 Kotlin 调用 SDK。要验证实际 Java 调用方，请另跑下方的 Java R8 应用。

| 入口 | 操作 | 通过条件 |
| --- | --- | --- |
| [标准 View 播放器](../app/src/main/java/com/example/gsyvideoplayer/session/StandardViewActivity.kt) | 播放本地横屏，暂停、定位、继续，点停止后重播 | 可见画面和时间一起推进，暂停时不偷播，定位后显示目标画面，重播不残留旧进度 |
| [播放内容和音轨](../app/src/main/java/com/example/gsyvideoplayer/session/SessionDemoActivity.kt) | 选「双音轨 · 测试信号」，切到第二轨，重新打开选择菜单。再切到纯音频 | 可选时第二轨保持选中。MP3 用音频就绪与进度判断，无需视频首帧 |
| [标准控件与全屏切换](../app/src/main/java/com/example/gsyvideoplayer/session/WidgetActivity.kt) | 进入全屏，按返回键，再暂停并切到后台后回来 | 首次返回只退出全屏。切换期间无重播或双重发声，用户暂停状态保留。退出页面后释放 |
| [列表自动播放和详情](../app/src/main/java/com/example/gsyvideoplayer/session/ListDetailActivity.kt) | 滑动列表，待新视频播放后进入详情、返回，再打开系统画中画 | 列表停稳再切换，详情往返和画中画沿用同一会话，进度无跳回 |
| [播放器工具箱](../app/src/main/java/com/example/gsyvideoplayer/session/ToolkitActivity.kt) | 拖动预览、切换 WebVTT 和 SRT、关闭字幕、选负片、截帧并录制 GIF | 缩略图跟随进度，字幕随时间出现或关闭，滤镜改变画面，JPEG 可解码且 GIF 有多帧变化 |
| [列表与多实例](WINDOWS.md) | 两个窗口同时播放，停止一路，再切换另一路 | 两路进度和控制独立，回收旧窗口不清空新画面 |

## 复测已有 Java 接入

从仓库根目录执行。第一条运行 Java 组件单测。第二条针对已经安装的 **Java R8 测试 APK**，将 `SERIAL` 和 `JAVA_PACKAGE` 设为目标真机和测试应用的实际值。安装与签名说明见 [R8 真机手册](../tests/r8-consumer/DEVICE.md)。

```sh
./gradlew -Pandroid.builder.sdkDownload=false :gsyVideoPlayer-java:testDebugUnitTest
python3 -B tests/r8-consumer/run-installed.py --serial "$SERIAL" --package "$JAVA_PACKAGE" --runs 2
```

每轮核对本次启动的三个内核完成记录和 `PASS all`。单独记录首帧、定位和全屏交接。小米 IJK 起播回归还要观察进度能否持续前进，并用[双音轨测试](../tests/api-coverage/README.md)验证 SoundTouch 切换后没有停在起点。仅收到准备完成回调不能判定通过。

<a id="en"></a>

## Verify both View entry points

On an Android 8.0+ phone with the 17 Demo installed, select Media3, System and IJK in turn. AliPlayer needs an app license. The home picker applies to the next screen.

1. In **Standard View**, play the local landscape clip. Pause, seek, resume, stop and replay. Check frames and elapsed time together. A seek must update the picture without resuming paused playback.
2. Choose the dual-audio test signal. If track selection is available, select the second track and reopen the picker to check the selection. For MP3 check audio readiness and progress.
3. In **Standard widget and fullscreen**, press Back once from fullscreen. Playback should continue inline without restarting or double audio. A manual pause must survive a background round trip. Leaving the page releases the player.
4. In the concurrent playback example, stop one player and operate the other. Verify independent callbacks and progress.

5. Scroll the video list and wait for autoplay. Open the playing row, go back and enter system picture-in-picture. Confirm the same session and uninterrupted position.
6. In the toolkit, scrub for thumbnail previews, switch WebVTT and SRT, disable subtitles, select negative colors and export JPEG and GIF. Verify the visible effects and distinct GIF frames with the [showcase checks](DEVELOPMENT_EN.md).

The Demo calls the SDK from Kotlin. Run the commands above for Java unit tests and the installed minified Java host. Set `SERIAL` and `JAVA_PACKAGE` to the test phone and the installed Java host's application ID. Each run must complete all three engines and report `PASS all`. For IJK, also test continuing progress after switching SoundTouch on a dual-track source.

[测试入口](DEVELOPMENT.md) · [Test projects](DEVELOPMENT_EN.md) · [升级指南](MIGRATION_17.md) · [Migration](MIGRATION_17_EN.md)
