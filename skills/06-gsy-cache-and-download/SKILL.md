---
name: gsy-cache-and-download
description: 根据播放请求选择渐进式代理、Media3 缓存或完整离线下载，核对隔离和清理。
when_to_use: 降低回看流量、处理签名地址、下载点播、切换账号，或验证断网播放。
inputs:
  - name: url
    description: 网络视频地址（http/https）
    required: true
  - name: cache_dir
    description: 当前请求使用的缓存目录，需与离线检查和回放时一致
    required: false
outputs:
  - 可复核的缓存策略、独立的下载状态与断网播放结果。
references:
  - file: gsyVideoPlayer-core/src/main/java/com/shuyu/gsyvideoplayer/core/OfflineMediaStore.java
  - file: gsyVideoPlayer-proxy_cache/src/main/java/com/shuyu/gsyvideoplayer/proxy/ProxyOfflineStore.java
  - file: gsyVideoPlayer-media3/src/main/java/com/shuyu/gsyvideoplayer/media3/Media3OfflineStore.java
  - file: doc/CACHE.md
  - file: app/src/main/java/com/example/gsyvideoplayer/session/media/MediaActivity.kt
  - file: app/src/main/java/com/example/gsyvideoplayer/session/media/MediaSupport.kt
---

# 流式缓存、下载与严格离线

## 明确需求

| 目标 | 17 接口 | 验证信号 |
| --- | --- | --- |
| 减少下条视频等待 | `setPreloadDurationMs` | 候选已准备且被选中，新纹理出画 |
| 减少回看流量 | `PlaybackItem.Builder.cache(true)`，标准控件可用 `setCacheWithPlay(true)` | 同一请求的网络字节和磁盘命中 |
| 无网播放 | [OfflineMediaStore](../../gsyVideoPlayer-core/src/main/java/com/shuyu/gsyvideoplayer/core/OfflineMediaStore.java) 与 `offlineOnly(true)` | 检查为 `READY`，断网成功，缺失时明确失败 |

系统、IJK 和 Ali 使用 [ProxyOfflineStore](../../gsyVideoPlayer-proxy_cache/src/main/java/com/shuyu/gsyvideoplayer/proxy/ProxyOfflineStore.java) 处理支持的渐进式 HTTP(S) 点播。HLS、DASH 清单和直播不走该代理。Media3 通过 [Media3OfflineStore](../../gsyVideoPlayer-media3/src/main/java/com/shuyu/gsyvideoplayer/media3/Media3OfflineStore.java) 管理下载与流缓存。无后缀地址按真实来源填写 `overrideExtension`，先用 `supports(item)` 确认。IJK 的 `withVerifiedHttps` 直连路径绕开代理和磁盘缓存。

## 下载并验证

下例中的 `store` 与当前内核对应，`headers` 和 `folder` 属于同一个请求。在工作线程执行文件和网络操作，把进度回传给页面。

```kotlin
val source = PlaybackItem.Builder(id, url).headers(headers).cacheDir(folder).cache(true).build()
require(store.supports(source))
val signal = android.os.CancellationSignal()
store.download(context, source, signal) { bytes, total ->
    // total 小于零时显示已下载字节数。
}
check(store.inspect(context, source) == OfflineMediaStore.Status.READY)
val local = PlaybackItem.Builder(id, url).headers(headers).cacheDir(folder)
    .offlineOnly(true).build()
```

1. 每次下载使用独立的 `CancellationSignal`。取消后重新检查 `MISSING`、`PARTIAL` 或 `READY`。下载完成不代表已获得内容授权或解码支持。
2. 回主线程提交 `local`。断网验证播放、拖动和重新打开，检查缺失资源不会回源。
3. 换账号、请求头、目录或来源后重新检查。日志里不输出签名参数或鉴权头。停止使用该请求并取消下载后，在后台按请求调用 `store.remove(context, source)`。
4. 旧管理器的缓存检查要同时匹配目录、地址与头部。不要把全局默认缓存当成独立内核的缓存状态。

参阅 [存储指南](../../doc/CACHE.md)、[下载与离线页面](../../app/src/main/java/com/example/gsyvideoplayer/session/media/MediaActivity.kt)、[媒体辅助逻辑](../../app/src/main/java/com/example/gsyvideoplayer/session/media/MediaSupport.kt)。
