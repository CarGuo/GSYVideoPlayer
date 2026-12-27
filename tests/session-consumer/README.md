# 17.0.0 独立消费端 · Standalone test app

[中文](#cn) · [English](#en) · [测试源 / Media fixtures](fixtures/README.md) · [Demo 入口](../../doc/DEMO_COVERAGE_17.md) · [Demo inventory](../../doc/DEMO_COVERAGE_17_EN.md)

<a id="cn"></a>

## 在已连接的手机上测试

视频画面验收需要 Android 7.0（API 24）及以上。脚本用 PixelCopy 读取视频区域，检查实际画面。倍速用播放进度与经过时间核对，离线检查同时要求原账号命中、换账号拒绝。

本应用固定使用包名 `com.shuyu.gsy.sessioncheck`，每次构建只带一个独立内核、`ui` 和必要依赖。Release 使用 R8 和测试签名。应用静音运行，测试源仅使用包内文件和本机回环地址。需要本机已有的 Android 构建工具、adb、Python 3.9+ 和带 libx264 的 FFmpeg。先解锁测试手机。在项目根目录执行以下命令。

```sh
adb devices
SERIAL='替换成测试手机的序列号'
python3 -B tests/session-consumer/fixtures/serve.py --check

for backend in system ijk media3 ali; do
  ./gradlew -Pandroid.builder.sdkDownload=false -PsessionBackend="$backend" \
    :session-consumer:assembleRelease || exit 1
  python3 -B tests/session-consumer/run_device.py --serial "$SERIAL" \
    --backend "$backend" --install --report "build/$backend.csv" || exit $?
done
```

- 使用 `--install` 会覆盖安装同包名的测试应用。四个后端共用输出目录和包名，依次构建、安装和执行。可重复传入 `--serial` 在多台已连接的设备并行运行。安装提示需要在手机上处理。脚本不会下载模拟器或系统镜像。
- 已装好对应的应用时可去掉 `--install`。重复使用 `--scenario local --scenario mp4 --scenario hls` 指定子集。场景和断言见[测试源说明](fixtures/README.md)和 [CheckActivity](src/main/java/com/shuyu/gsy/sessioncheck/CheckActivity.java)。
- 脚本自动启动回环服务，申请临时主机端口。使用 `adb reverse --no-rebind` 保留已有的映射，结束时只撤销自己建立的映射。读回执时同时匹配运行编号、内核和场景。若出现缓存缺失以外的异常，跨账号离线检查会失败。
- 退出码 `0` 为所选场景均通过，`1` 为失败，`2` 可表示阿里云许可阻塞或命令行参数有误。授权阻塞会在 CSV 中标为 `BLOCKED`。未执行的场景不计入通过数。按[项目开发说明](../../doc/DEVELOPMENT.md)用 `-PgsyConsumerRepository="$PWD/build/verification-maven17"` 可改用本地发布的组件。
- `python3 -B tests/verify-feed.py --serial "$SERIAL"` 测另一款应用，即已安装的 Debug Demo。它会重启该 Demo，验证六页画面、点击暂停、长按倍速、方向反转、后台取消和前台恢复。通过 `--package com.shuyu.gsy.demo17` 可选用并存的测试版。测试只读取当前页面的数字和布尔状态，不依赖完整的系统日志。内置视频的时延不能代替公网指标。

### 阿里云授权

可先体验[官方应用](https://help.aliyun.com/zh/apsara-video-sdk/demo-for-mediabox-sdk)，也可查看[官方 Android 示例](https://github.com/MediaBox-Demos/AliPlayer-Android)。7.20.0-full 需要匹配当前应用的授权。[试用申请](https://help.aliyun.com/zh/vod/developer-reference/obtain-the-player-sdk-license)有独立的资格和核销要求。按[官方接入说明](https://help.aliyun.com/zh/vod/developer-reference/access-to-license)准备仓库外的专用目录，仅包含以下内容。

- `AndroidManifest.xml` 是用于合并的清单，在 `application` 中声明对应区域的厂商授权元数据。
- `assets/` 仅存放清单引用的证书。不要把授权值写入命令、代码、项目属性或日志。

只给测试宿主设置 `-PsessionAliConfig=/absolute/path/to/private-host`。使用实际测试包名和签名申请授权。该参数仅在 `-PsessionBackend=ali` 时生效。私有授权会进入此测试 APK 和本机构建中间文件，禁止分发这些文件。公开 SDK、普通 Demo 和默认验证流程不读取该目录。

<a id="en"></a>

## Run on connected phones

Video checks require Android 7.0 (API 24) or newer for PixelCopy. The probe samples video pixels, compares media time with elapsed time for speed, and checks both an offline hit and a miss after switching accounts.

Use an unlocked test phone, an existing Android toolchain with adb, Python 3.9+ and FFmpeg with libx264. Run the commands above from the repository root, replacing `SERIAL`. Each R8 build contains one engine and its required dependencies. All builds share `com.shuyu.gsy.sessioncheck` and the same output directory. Run one backend at a time. The runner does not install Android system images or emulators.

- `--install` replaces the installed test app. Omit it to test the matching installed build. Repeat `--serial` to run multiple phones in parallel. Repeat `--scenario` to limit the run. See [fixtures](fixtures/README.md) for supported scenarios. Pass `-PgsyConsumerRepository="$PWD/build/verification-maven17"` to Gradle to consume locally published artifacts.
- The runner starts loopback fixtures on temporary host ports. Existing reverse mappings are preserved and only owned mappings are removed. The result must match the run ID, backend and scenario. The offline isolation test expects a missing file rather than an arbitrary playback error.
- A successful run exits with `0`. Failed checks exit with `1`. Invalid Ali licensing produces `BLOCKED` in the CSV and exit code `2`. Invalid CLI syntax also exits with `2`. Skipped scenarios are never counted as passes.
- Run `python3 -B tests/verify-feed.py --serial "$SERIAL"` with the debuggable Demo installed. This restarts the Demo and checks rendered surfaces, pause, press-and-hold speed, five preloaded handoffs, direction reversal and lifecycle recovery. Add `--package com.shuyu.gsy.demo17` for the separate test package.

### Ali test license

The [vendor app](https://help.aliyun.com/zh/apsara-video-sdk/demo-for-mediabox-sdk) and [Android sample](https://github.com/MediaBox-Demos/AliPlayer-Android) illustrate vendor behavior. Your own APK needs a matching license. See [trial conditions](https://help.aliyun.com/zh/vod/developer-reference/obtain-the-player-sdk-license) and [integration instructions](https://help.aliyun.com/zh/vod/developer-reference/access-to-license).

For the Ali test host only, pass `-PsessionBackend=ali -PsessionAliConfig=/absolute/path/to/private-host`. Use a dedicated external directory containing just an `AndroidManifest.xml` overlay with the appropriate application metadata and an `assets/` directory with the referenced certificate. Keep the values out of the CLI, repository, logs and shared properties. The private test APK and intermediate files will include the authorization material. Do not distribute them. Public AARs and the default Demo do not read that directory.
