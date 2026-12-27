# v15 架构评审与 17 对照

原评审是历史记录，保留对应版本便于复查。当时基于管理器、监听器和窗口所有权提出的改造建议，现已整理成独立的接入与验收文档。

| 资料 | 适用范围 |
| --- | --- |
| [当时的评审与重构计划](https://github.com/CarGuo/GSYVideoPlayer/blob/v16.0.0/doc/review-v15/README.md) | 核对 v15 的原始约束和评审理由 |
| [问题索引](FINDINGS.md) | 从原问题找到当前实现和回归检查 |
| [性能验证方法](VALIDATION.md) | 区分首帧、进度、卡顿和资源释放的证据 |
| [现行架构](../ARCHITECTURE.md) · [Architecture](../ARCHITECTURE_EN.md) | 查 17 的控制器、内核与扩展职责 |
| [迁移指南](../MIGRATION_17.md) · [Migration](../MIGRATION_17_EN.md) | 使用原坐标升级并核对不兼容项 |
