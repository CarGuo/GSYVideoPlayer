---
name: gsy-cache-and-download
description: 边播边缓（AndroidVideoCache 代理）、自定义缓存目录、清理缓存、离线下载至完整文件。
when_to_use: 需要"边看边攒"离线可播；或空间敏感需要限量清理；或做真下载入库（不是缓存代理）。
inputs:
  - name: url
    description: 网络视频地址（http/https）
    required: true
  - name: cache_dir
    description: 缓存目录（默认 gsy-proxy-v2（Exo 流缓存 exo-v2，离线下载 filesDir/gsy-download-v2））
    required: false
outputs:
  - 区分播放缓存、经验证的离线副本和独立 MP4 导出。
references:
  - file: gsyVideoPlayer-java/src/main/java/com/shuyu/gsyvideoplayer/cache/ProxyCacheManager.java
  - file: gsyVideoPlayer-java/src/main/java/com/shuyu/gsyvideoplayer/cache/CacheFactory.java
  - file: gsyVideoPlayer-base/src/main/java/com/shuyu/gsyvideoplayer/cache/ICacheManager.java
  - file: app/src/main/java/com/example/gsyvideoplayer/DetailDownloadPlayer.java
  - file: app/src/main/java/com/example/gsyvideoplayer/DetailDownloadExoPlayer.java
---

# gsy-cache-and-download

## 概念

- 代理使用本机 HTTP 服务缓存可寻址文件。URL 和有效请求头共同决定身份。远距离直读要核对原强 ETag 和已知长度。订阅复用健康写入器，失败后等在途请求结束再重建。
- Media3 分开管理 `exo-v2` 播放缓存和 `gsy-download-v2` 保留下载。播放完成不保证离线可用。
- 已发布的 `16.0.0` 上直播 HLS 请设置 `setCacheWithPlay(false)` 避免复用旧清单；v16 后开发中源码引入 `Media3DataSourceRouter`，在线播放的清单和 HLS AES 密钥（`DATA_TYPE_DRM`）直接回源不进入 `exo-v2`。

## 开启缓存

方式 1：`setUp(url, true, title)` 第二参数 `cacheWithPlay=true`。

方式 2：`GSYVideoOptionBuilder`：
- `setCacheWithPlay(true)`
- `setCachePath(File)`（可选）

## 自定义缓存目录

```java
File dir = new File(getExternalFilesDir(null), "videoCache");
builder.setCachePath(dir);
```

若使用不同 `CacheManager`（例如 Exo），传给 `CacheFactory.setCacheManager(...)` 前记得也走 `setCachePath` 或自定义 `ICacheManager` 实现。

## `ICacheManager` API

见 [ICacheManager](../../gsyVideoPlayer-base/src/main/java/com/shuyu/gsyvideoplayer/cache/ICacheManager.java)。核心方法：

| 方法 | 说明 |
|---|---|
| `doCacheLogic(Context, IMediaPlayer, String url, Map<String,String> headers, File cachePath)` | 播放前介入，把 url 换为代理 url |
| `clearCache(Context, File cachePath, String url)` | 按后端清理可确认归属的缓存，传 `null` 选择该后端的全部条目 |
| `hadCached()` | 当前播放是否已"命中"缓存（100% 完成） |
| `setCacheAvailableListener(ICacheAvailableListener)` | 缓存进度回调 |
| `release()` | 释放代理 |

## 16.0.0 查询与清理

- 主线程 `cachePreview` 查询内存，冷目录返回未命中。用 `probeCacheAsync` 预热。关闭缓存或只拿到分片清单时仍需移动网络确认。
- `GSYVideoManager.instance().clearAllDefaultCache(context)` 在主线程调用时异步执行，只委托当前后端。未知文件、符号链接和未确认归属的旧目录保留。独立下载通过 `CacheHelper.removeDownload` 或 `clearDownloads` 管理。

## 离线下载

1. 固定 URL 和本次请求头，按对应后端执行下载。播放进度和 `onAutoComplete` 都不能证明文件完整。
2. 对 Media3 下载在后台用 `CacheHelper.inspect` 核对字节可读性。DRM 授权另行核对。
3. 导出独立 MP4 使用 `Media3CacheExportUtils.export(context, url, cacheDir, headers, file, false, callback)` 禁止回源。允许联网且缺块时会从头下载，避免拼接两个版本。

Demo：[DetailDownloadPlayer](../../app/src/main/java/com/example/gsyvideoplayer/DetailDownloadPlayer.java)（IJK）与 [DetailDownloadExoPlayer](../../app/src/main/java/com/example/gsyvideoplayer/DetailDownloadExoPlayer.java)（Exo）。

## 不缓存的场景

以下情况不走单文件 HTTP 代理。
- 直播 / RTMP / RTSP（连续无尽流）；
- HLS m3u8（代理逻辑对分片不友好，建议 Exo 内核 + Exo cache）；
- DASH / SmoothStreaming；
- DRM 或私有加密。

## 常见坑

- **代理端口被占**：`HttpProxyCacheServer` 首次启动失败会 fallback 到原始 url，缓存不生效。多进程时可能出现，建议仅主进程用。
- **缓存目录跨用户**：`context.cacheDir` 是 per-user；用外部存储需要动态权限。
- 签名参数可能改变资源身份。不要移除鉴权参数来复用缓存。
- **HTTP header 变更失效**：headers 参与代理请求生成，但16.0.0 起缓存按请求头 SHA-256 作用域隔离；变更鉴权头或 UA 会重新拉取。旧版 `ProxyCacheUserAgentHeadersInjector.mMapHeadData` 已 `@Deprecated` 断开，请改用每请求 `setMapHeadData(...)`。
