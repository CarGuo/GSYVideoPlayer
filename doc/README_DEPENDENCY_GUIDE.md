# 维护 17 的 README 依赖示例

[中文首页](../README_CN.md) · [English README](../README.md) · [20 个模块](DEPENDENCIES.md#artifacts) · [英文依赖表](DEPENDENCIES_EN.md#artifacts) · [迁移说明](MIGRATION_17.md)

## 更新顺序

1. 核对根目录 [gradle.properties](../gradle.properties) 的 `PROJ_VERSION` 及各模块的 `PROJ_ARTIFACTID`。两份首页都保留整包、分包、可选扩展、ABI、变更说明和迁移入口。
2. 对已有用户，仍在发布的模块沿用原渠道和 artifactId，仅更新版本。17.0.0 移除了 `gsyvideoplayer-armv5` 与 `gsyvideoplayer-x86`。在链接的依赖表中列出受影响设备。
3. 分别核对渠道。Maven Central 使用 `io.github.carguo`，GitHub Packages 使用 `com.shuyu`，版本均为 `17.0.0`。JitPack 的多模块模板使用 `com.github.CarGuo.GSYVideoPlayer` 和 `v17.0.0`。标签构建及实际依赖解析通过后，才能标注 JitPack 可用。
4. 发布前，中英文首页的安装示例保持已发布的 16.0.0。17.0.0 的接入示例放在[模块依赖](DEPENDENCIES.md#install)中，标明发布后使用。发布后按渠道核对 POM 和 AAR 的实际可用性，再同步更新两份首页的版本、ABI 表和升级说明。保留 GitHub Packages 的读取配置。新接入项目可参考[仓库设置](DEPENDENCIES.md#repositories)配置本机属性或环境变量。

## 分包示例

以下为 17.0.0 发布后在 Maven Central 使用 Java 控件、IJK arm64 和按需扩展的组合。整包 `gsyvideoplayer` 已包含 Exo2 和 `ex_so`，不能再叠加独立 ABI。

```groovy
dependencies {
    implementation 'io.github.carguo:gsyvideoplayer-java:17.0.0'
    runtimeOnly 'io.github.carguo:gsyvideoplayer-arm64:17.0.0'
    // implementation 'io.github.carguo:gsyvideoplayer-exo2:17.0.0'
    // implementation 'io.github.carguo:gsyvideoplayer-aliplay:17.0.0'
    // implementation 'io.github.carguo:gsyvideoplayer-compose:17.0.0'
    // implementation 'io.github.carguo:gsyvideoplayer-cast:17.0.0'
}
```

## 发布前核对

- 按[双渠道发布说明](DUAL_CHANNEL_PUBLISH.md)生成两套 POM 和 Gradle 模块元数据。比对 group、版本和传递依赖。Compose 的无版本依赖需要由 POM 中的 BOM 管理。
- 在采用上述分包组合的宿主运行 `./gradlew :app:dependencies --configuration releaseRuntimeClasspath`。仅选 Java 和 IJK 时不应携带 Media3 或 RTMP。投屏依赖限于选用 cast 的组合。
- 核对实际安装包中的 ABI 和重复库，再按 [Release 与 R8 验证](R8_ANALYZER_REPORT.md)检查混淆消费端。普通用户的依赖示例无需本地仓库或发布参数。
