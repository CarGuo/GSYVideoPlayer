# Maven Central 自动发布（17.0.0 源码）

推送 `v*` 标签后，GitHub Release / GitHub Packages 和 Maven Central 分别执行工作流，均校验标签与根目录 `gradle.properties` 的 `PROJ_VERSION` 一致。17.0.0 的 [20 个模块](doc/DEPENDENCIES.md#artifacts) 共用版本号。下表列出发布后的依赖示例，实际可用性以各仓库为准。

| 渠道 | 依赖示例 |
| --- | --- |
| GitHub Packages | `com.shuyu:gsyvideoplayer:17.0.0` |
| Maven Central | `io.github.carguo:gsyvideoplayer:17.0.0` |

- [双渠道配置与准确命令](doc/DUAL_CHANNEL_PUBLISH.md)
- [快速开始](doc/QUICK_START_MAVEN_CENTRAL.md)
- [凭据、签名、staging 与故障排查](doc/MAVEN_CENTRAL_PUBLISH.md)
- [v14.0.0 历史提交、发布产物与验证记录](doc/V14_RELEASE_REVIEW.md)

## 必要配置

现有发布模块同时应用 `gradle/publish.gradle` 和 `gradle/maven-central-publish.gradle`。GitHub Packages 使用工作流的 `GITHUB_TOKEN`；Maven Central 配置 `MAVEN_CENTRAL_USERNAME`、`MAVEN_CENTRAL_PASSWORD`、`GPG_PRIVATE_KEY`、`GPG_PASSPHRASE` 四个 Secrets，凭据应为 Central Portal User Token。

## 本地验证

```sh
./gradlew -Pandroid.builder.sdkDownload=false -PPUBLISH_TARGET=github \
    generateMetadataFileForReleasePublication generatePomFileForReleasePublication verifyCastDependencyIsolation
./gradlew -Pandroid.builder.sdkDownload=false -PPUBLISH_TARGET=mavenCentral \
    generateMetadataFileForMavenCentralPublication generatePomFileForMavenCentralPublication verifyCastDependencyIsolation
```

这些命令只生成本地产物和元数据。完整验证见 [开发与测试](doc/DEVELOPMENT.md)。实际上传和关闭 staging 时按双渠道指南显式指定目标。

## 发布结果确认

打新 tag 前核对版本与提交；已发布的标签不覆盖。检查两条工作流各自的最终结果、GitHub APK、Central staging/Portal 状态和公开 POM/AAR。流水线上传成功不能代替公开仓库可下载确认。
