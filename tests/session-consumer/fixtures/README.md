# 17.0.0 播放测试源 · Local playback fixtures

[内核选择](../../../doc/ENGINES_17.md) · [Engine guide](../../../doc/ENGINES_17_EN.md) · [CheckActivity](../src/main/java/com/shuyu/gsy/sessioncheck/CheckActivity.java)

从仓库根目录运行。仅使用本机已有的 Python 3.9+、FFmpeg 和[示例视频](../../../app/src/main/res/raw/test.mp4)。在 macOS 上用 FFmpeg 8.0.1 验证，需要 libx264、HLS、DASH 封装和 RTMP 监听功能。脚本只绑定 IPv4 回环地址，无需证书、外部媒体或设备权限。

Run from the repository root with Python 3.9+ and an existing FFmpeg build. Tested on macOS with FFmpeg 8.0.1 including libx264, HLS and DASH muxing, and RTMP listen support. All sources use the bundled clip and bind to IPv4 loopback only.

```sh
# 随机端口自检，完成后退出 · Self-check on temporary ports
python3 -B tests/session-consumer/fixtures/serve.py --check

# 启动服务，看到 READY 后运行消费端。Ctrl+C 停止并回收临时分片。
# Wait for READY before testing the app. Ctrl+C stops the server and cleans up.
python3 -B tests/session-consumer/fixtures/serve.py
```

| 消费端场景 · Scenario | 设备 TCP → 主机 TCP · Device → host | 内容 · Media |
| --- | --- | --- |
| `mp4`, `cache`, `cancel`, `redirect`, `offline` | 18747 → 29747 | `/test.mp4` · `/redirect.mp4` (302) · HTTP Range |
| `hls`, `live` | 18747 → 29747 | `/hls/index.m3u8` · `/live/index.m3u8` (5 rolling segments) |
| `dash` | 18747 → 29747 | `/dash/index.mpd` (VOD) |
| `rtmp` | 18746 → 29746 | `/live/test` · H.264 + AAC |
| `rtsp` | 18745 → 29745 | `/live` · interleaved TCP · H.264 + PCMU |
| `rtsp_udp`, `local`, `tracks` | 设备内部 · On device | [UDP fixture](../src/main/java/com/shuyu/gsy/sessioncheck/UdpFixture.java) · packaged MP4 |

`cache` 首轮完整播放后，用普通 `cache(true)` 重播。源站逐次统计该次测试的 GET、HEAD 和 Range 请求，重播画面和进度出现后，增量必须为零。随后再验严格离线重播。

`tracks` 必须观察到同一 ID 的第二条音轨处于选中状态，再执行暂停、定位、变速、切源、停止和重播。`offline` 每次使用新的 run 编号，完整播放后验证同一账号离线命中、更换请求头后拒绝读取。默认测试包只允许访问环回地址上的明文 HTTP。

For `cache`, replay with ordinary caching after one complete play. The origin must receive zero new requests for the trial through the first rendered frames and playback progress. Then repeat in strict offline mode.

For `tracks`, the selected second audio track must retain its ID before the transport checks run. For `offline`, pass a fresh run ID. After complete playback the same account must play offline, while different headers must be rejected. The app permits cleartext HTTP only on loopback.

在已安装独立消费端的测试设备上，按需配置相应端口。以下示例假定仅连接了一台测试设备。结束后只撤销本次添加的转发。

With one connected device and the standalone consumer installed, forward the ports required by the scenarios. Remove only the mappings created for this run.

```sh
adb reverse tcp:18745 tcp:29745
adb reverse tcp:18746 tcp:29746
adb reverse tcp:18747 tcp:29747
adb shell am start -n com.shuyu.gsy.sessioncheck/.CheckActivity --es scenario live --ei run 1
adb logcat -s GSY17Check

# 测试结束后 · After testing
adb reverse --remove tcp:18745
adb reverse --remove tcp:18746
adb reverse --remove tcp:18747
```

**RTSP 限制**　adb reverse 只能转发 TCP。主机对 UDP SETUP 返回 461，客户端需重试 TCP。实测两台设备的 System 都未重试，请使用独立的 `rtsp_udp` 场景验证系统播放器的 UDP 能力，分开记录两种结果。仅在主机播放时可传 `--device-rtsp-port 0`，让 SDP 相关地址使用主机端口。

**RTSP limitation**　The host rejects UDP SETUP with 461 because adb reverse only carries TCP. System did not retry over TCP on either tested device. Use `rtsp_udp` to test the device's UDP path and record the two results separately. Use `--device-rtsp-port 0` for host-only playback.

**自检范围**　校验 HTTP 302、206、416，解码 RTSP、RTMP 和 HLS，检查直播窗口序号增长。DASH 自检读取 MPD 并分别解码首个音视频分片。FFmpeg 带通用 DASH 解复用器时还会直接打开 MPD。Android 解码、定位、切源和缓存需在消费端另验。

**Self-check scope**　Checks HTTP 302, 206 and 416, decodes RTSP, RTMP and HLS, and checks live sequence advancement. It reads the MPD and decodes the first audio and video fragments. It also opens the MPD directly when FFmpeg includes the DASH demuxer. Verify Android decoding, seeking, switching and caching separately in the app.
