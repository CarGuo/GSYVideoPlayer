# RTSP 与会话回归 · RTSP and session regressions

17 的生命周期测试跟随模块运行。协议和解码使用独立的 [R8 真机宿主](../session-consumer/README.md)。旧版主机脚本仅适用于[之前的检出版本](https://github.com/CarGuo/GSYVideoPlayer/tree/v16.0.0/tests/rtsp-session)。

In 17, session regressions run in their owning modules. Use the [standalone R8 test host](../session-consumer/README.md) for actual transport and decoding. The [former host runner](https://github.com/CarGuo/GSYVideoPlayer/tree/v16.0.0/tests/rtsp-session) requires the old checkout.

```sh
./gradlew -Pandroid.builder.sdkDownload=false :gsyVideoPlayer-core:testDebugUnitTest \
  :gsyVideoPlayer-system:testDebugUnitTest :gsyVideoPlayer-java:testDebugUnitTest
./gradlew -Pandroid.builder.sdkDownload=false -PsessionBackend=system :session-consumer:assembleRelease
python3 -B tests/session-consumer/run_device.py --backend system --scenario rtsp_udp --serial "$SERIAL" --install
```

对 IJK 和 Media3 使用对应的 `sessionBackend` 和 `--backend`，并将场景改为 `rtsp`。每次切换都要重新安装测试包。

For IJK or Media3, use `ijk` or `media3` for both backend arguments and run `--scenario rtsp`. Install the matching test APK after each rebuild.
