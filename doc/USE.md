# 控制器与队列

[English](USE_EN.md) · [项目首页](../README_CN.md) · [文档目录](GSYVIDEO_PLAYER_PROJECT_INFO.md)

## 主线程操作

所有 `PlaybackController` 读写在主线程完成。网络解析、离线检查与文件读取交给后台任务。`setItems` 使用非空队列，第二个参数是起始下标。

```java
PlaybackItem first = new PlaybackItem("a", firstUrl);
PlaybackItem second = new PlaybackItem("b", secondUrl);
session.setItems(java.util.Arrays.asList(first, second), 0);
session.play();
session.select(1);
if (session.state().can(PlaybackController.Command.SEEK)) {
    session.seekTo(6_000L);
}
```

| 操作 | 行为 |
| --- | --- |
| `setMediaItem(item)` | 用一条请求替换整个队列 |
| `setItems(items, index)` | 原子替换队列并选中目标，参数无效时保留当前播放 |
| `select(index)` | 切换到目标条目。已选中且无错误、未结束时重复调用不会重建 |
| `append(items)` | 给现有队列追加条目 |
| `pause()` / `play()` | 修改用户意图。结束或失败后重新播放会创建一次新选择 |
| `stop()` | 取消本次尝试和候选，后续 `play()` 从保留的队列重新选择 |
| `close()` | 结束整个会话，释放引擎和扩展 |

## 请求边界

`PlaybackItem.Builder(id, url)` 可以指定请求头、格式提示、循环、缓存目录和直播标志。凭据、清晰度、账号或资源版本变化时重新创建请求。相同 ID 不能证明是同一账号的同一媒体。

对直播显式设置 `live(true)`。在大列表中区分暂时可见和已停稳的页，停稳后调用 `select`，翻页前的预测交给 [FeedEngineFactory](SHORT_VIDEO.md)。

[状态字段](EVENTS.md) · [切换窗口](WINDOWS.md)
