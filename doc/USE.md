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

## 已有页面怎样升级

1. **整包与 Builder**　沿用原来的 [依赖渠道](DEPENDENCIES.md) 和布局。在 `Activity` 中初始化一次播放器，配置完再调用 `startPlayLogic()`。重新绑定列表时用媒体 ID 与当前位置判断归属。自定义标题、封面、触摸和全屏按钮仍由标准控件管理。
2. **共享管理器**　在首次播放前用 `PlayerFactory` 和 `CacheFactory` 选择默认组合。同一进程有多个业务场景时，可在目标管理器调用 `setPlaybackFactories(...)` 单独配置。切换媒体时传完整请求头，自定义播放器需要遵守创建、准备、回调和释放的线程约定。
3. **独立会话**　页面使用 `setEngineFactory` 让控件创建会话，或用 `setController` 借用已有会话。二者选一种。列表、详情和画中画移交同一个控制器，页面持有者结束时才 `close()`。

```java
StandardGSYVideoPlayer player = findViewById(R.id.video);
new GSYVideoOptionBuilder()
    .setUrl(url)
    .setVideoTitle(title)
    .setCacheWithPlay(true)
    .setIsTouchWiget(true)
    .setNeedLockFull(true)
    .build(player);
player.startPlayLogic();
```

用整包接入 Media3 点播时，在创建上述控件前配置以下两行。改用系统播放器或 IJK 时，同步改回 `ProxyCacheManager`。需要离线保证时按[缓存说明](CACHE.md)验证下载和断网命中。

```java
PlayerFactory.setPlayManager(Exo2PlayerManager.class);
CacheFactory.setCacheManager(ExoPlayerCacheManager.class);
```

[全屏与生命周期](WIDGET.md) · [Compose 两种接入](COMPOSE_USE.md) · [列表自动播放与详情](../app/src/main/java/com/example/gsyvideoplayer/session/ListDetailActivity.kt) · [显示比例和解码](DISPLAY.md)
