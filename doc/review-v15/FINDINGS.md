# v15 问题索引与回归入口

[原始评审清单和当时的代码位置](https://github.com/CarGuo/GSYVideoPlayer/blob/v16.0.0/doc/review-v15/FINDINGS.md)保留在版本标签中。按主题复查 17 时，优先查看下表。历史结论不能当成本次真机结果。

| 原评审范围 | 当前实现与验收 |
| --- | --- |
| S · 生命周期、回调、所有权 | [控制器与队列](../USE.md) · [事件](../EVENTS.md) · [管理器](../MANAGER_API.md) |
| E · 内核、扩展、错误 | [内核能力](../ENGINES_17.md) · [扩展](../EXTENSIONS.md) |
| N · 网络、缓存、下载 | [缓存与账户隔离](../CACHE.md) · [独立协议验证](../../tests/session-consumer/README.md) |
| R · 输出与渲染 | [显示配置](../DISPLAY.md) · [画面效果](../EFFECTS.md) |
| U · 交互、字幕、窗口 | [控件](../WIDGET.md) · [Compose](../COMPOSE_USE.md) · [字幕](../SUBTITLE_CN.md) |
| T · 切源、投屏 | [竖滑切换](../SHORT_VIDEO.md) · [投屏](../CAST_TEST_PLAYBOOK.md) |

[验收场景](../REGRESSION_17.md) · [Regression checks](../REGRESSION_17_EN.md)
