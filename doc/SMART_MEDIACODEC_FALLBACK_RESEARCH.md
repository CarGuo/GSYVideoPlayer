# 17 解码偏好和失败处理

[内核能力](ENGINES_17.md) · [解码器清单](DECODERS.md) · [原生库](BUILD_SO.md)

`DecoderPreference.DEFAULT` 使用内核默认值。`PREFER_HARDWARE` 和 `PREFER_SOFTWARE` 仅表达偏好。Media3、IJK、Ali 提供 `withDecoderPreference` 工厂，系统 MediaPlayer 由平台决定。Demo 的 [MediaSupport](../app/src/main/java/com/example/gsyvideoplayer/session/media/MediaSupport.kt) 将可用选项映射到指定内核。

首次失败时先分类。许可拒绝、鉴权失败、缺失文件和网络错误不能通过更改解码器修复。只有确定为解码问题，才考虑由应用策略重新创建引擎并切换偏好。

验证时记录当前媒体、请求代次、真实选择的解码器、视频尺寸、首帧时间和错误码。重新创建引擎前保存静音、暂停意图及可恢复的位置。禁止无限重试。按来源、设备和编码分别验证，不能凭偏好标志认定硬解码已经成功。
