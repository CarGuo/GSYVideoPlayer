# Maven Central 发布快速开始

> 接入 17 源码见[模块依赖](DEPENDENCIES.md)。版本号由源码决定，提交、标签和实际发布是独立操作。各渠道任务与工作流见[双渠道发布说明](DUAL_CHANNEL_PUBLISH.md)。

## 1. 配置凭据与签名

在仓库 Actions Secrets 中配置：

| Secret | 内容 |
| --- | --- |
| `MAVEN_CENTRAL_USERNAME` | Central Portal User Token 的 username |
| `MAVEN_CENTRAL_PASSWORD` | 同一 User Token 的 password |
| `GPG_PRIVATE_KEY` | base64 编码的 ASCII-armored 私钥 |
| `GPG_PASSPHRASE` | 私钥口令 |

Namespace `io.github.carguo` 须由发布账号持有。导出和签名说明见 [完整指南](MAVEN_CENTRAL_PUBLISH.md)。

## 2. 核对模块与版本

17 的 [20 个发布模块](DEPENDENCIES.md#artifacts)同时应用 [GitHub 发布脚本](../gradle/publish.gradle) 与 [Central 发布脚本](../gradle/maven-central-publish.gradle)。根目录 `PROJ_VERSION=17.0.0`，各模块的 `PROJ_ARTIFACTID` 决定发布名。手动工作流的 `version` 必须与所选 ref 的 `PROJ_VERSION` 一致。

```sh
./gradlew -Pandroid.builder.sdkDownload=false -PPUBLISH_TARGET=mavenCentral \
    generateMetadataFileForMavenCentralPublication generatePomFileForMavenCentralPublication verifyCastDependencyIsolation
```

检查各模块 `build/publications/mavenCentral/` 下的 `pom-default.xml` 和 `module.json`。内部依赖要使用 `io.github.carguo` 和相同版本。投屏依赖仅由 `gsyvideoplayer-cast` 引入。

## 3. 发布新版本

完成[本地验证](R8_ANALYZER_REPORT.md)并提交版本修改后，对已验证的提交创建与版本匹配的新标签。推送 `v*` 标签会同时触发 [Release](../.github/workflows/release.yml) 和 [Publish to Maven Central](../.github/workflows/publish-maven-central.yml)。

Central 的实际任务为：

```sh
./gradlew publishMavenCentralPublicationToSonatypeRepository closeAndReleaseSonatypeStagingRepository -PPUBLISH_TARGET=mavenCentral
```

该命令会真实上传。本地核对使用第 2 步的元数据任务。检查上传、close/release、Portal 状态及公开 POM/AAR 下载结果，不能只看总结步骤的成功文字。

## 更多资料

[完整指南](MAVEN_CENTRAL_PUBLISH.md) · [双渠道配置](DUAL_CHANNEL_PUBLISH.md) · [依赖接入](DEPENDENCIES.md) · [v14.0.0 历史发布核对](V14_RELEASE_REVIEW.md)
