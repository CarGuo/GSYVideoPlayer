# 17 · Demo 片源与协议测试 / Demo sources and protocol tests

[中文](#cn) · [English](#en) · [View](JAVA_TEST_PLAYBOOK.md) · [Compose](COMPOSE_TEST_PLAYBOOK.md) · [16.0.0 原片源清单 / Original registry](https://github.com/CarGuo/GSYVideoPlayer/blob/v16.0.0/doc/VIDEO_URLS.md)

<a id="cn"></a>

## 在 Demo 中选片

在「标准 View 播放器」或「原生 Compose 播放器」点「播放内容」。当前菜单由 [SessionDemoActivity.Sample](../app/src/main/java/com/example/gsyvideoplayer/session/SessionDemoActivity.kt) 定义。网络地址以 [DemoVideoUrls](../app/src/main/java/com/example/gsyvideoplayer/utils/DemoVideoUrls.java) 中的常量为准。以下记录源码配置，公网地址随时可能变化。

| 选项 / Sample | 资源 / Source | 用途 / Check |
| --- | --- | --- |
| 本地横屏、竖屏 / Landscape, portrait | `test.mp4` · `test4.mp4` | 首帧、比例、定位 / First frame, aspect ratio, seek |
| 纯音频 / Audio | `test3.mp3` | 音频就绪与时间推进 / Audio readiness and progress |
| 双音轨 / Dual audio | `dual_audio_test.mp4` | 两条 AAC 测试信号，切轨后核对选择 / Switch AAC tracks |
| 在线 MP4 / MP4_BBB | [mov_bbb.mp4](https://www.w3schools.com/html/mov_bbb.mp4) | 渐进式点播 / Progressive VOD |
| 在线 HLS / HLS_MUX | [x36xhzz.m3u8](https://test-streams.mux.dev/x36xhzz/x36xhzz.m3u8) | HLS 点播 / HLS VOD |
| 在线 DASH / DASH_ENVIVIO | [manifest.mpd](https://dash.akamaized.net/envivio/EnvivioDash3/manifest.mpd) | 菜单仅在 Media3 下提供 / Media3 menu only |

- [本地资源](../app/src/main/res/raw)还包括 `demo_subtitle.srt` 和 `demo_subtitle_vtt.vtt`。在[字幕示例](SUBTITLE_CN.md)中核对暂停、偏移和定位。
- [竖滑页](SHORT_VIDEO.md)默认用 `test5.mp4`、`test.mp4`、`test1.mp4`、`test4.mp4` 轮换显示 20 页。自己的 HTTP(S) 列表每行一个地址，直播和点播分组，直播组开启「直播列表」。
- [自选来源](../app/src/main/java/com/example/gsyvideoplayer/session/media/MediaActivity.kt)适合验证业务媒体。不要将账号、签名 URL、令牌或请求头写入源码、截图和日志。选择测试源前核对[内核和授权条件](ENGINES_17.md)。

## 重现直播、协议和缓存问题

公网样片不能固定复现错误。需要可控的 MP4 Range、重定向、HLS 点播与滚动直播、DASH、RTSP 或 RTMP 时，使用[回环片源](../tests/session-consumer/fixtures/README.md)。在仓库根目录运行以下自检，只用现有 Python 与 FFmpeg，无需手机。

```sh
python3 -B tests/session-consumer/fixtures/serve.py --check
```

自检只验证片源服务。再用[独立测试宿主](../tests/session-consumer/README.md)按内核执行播放，另用[弱网脚本](../tests/r8-consumer/DEVICE.md)验证断流和恢复。记录内核、场景、机型、网络条件、首帧和实际进度。离线场景核对同账号命中、缺失时失败和换账号拒绝读取。

<a id="en"></a>

## Choose a source

Open **Media** in Standard View or native Compose. The table lists the entries wired into the selector. Public endpoints can change. DASH is only offered for Media3. For external subtitles, test the bundled SRT and WebVTT files in the [subtitle example](SUBTITLE_EN.md).

The [feed](SHORT_VIDEO_EN.md) cycles through four local clips over 20 pages. Enter one HTTP(S) URL per line for a custom list. Keep live and VOD sources in separate lists and enable live mode for the live list. Keep credentials, signed URLs and headers out of logs, screenshots and source control.

Run the command above to check [loopback fixtures](../tests/session-consumer/fixtures/README.md) with Python and FFmpeg. Then use the [standalone host](../tests/session-consumer/README.md) to test actual playback for each engine. Distinguish HLS VOD from a rolling live playlist and verify that offline data cannot be read under another account. Record source type, engine, device, network, first frame and progress separately.
