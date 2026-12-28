# 双渠道发布配置指南（17 源码）

> 两个渠道共享版本，由 `PUBLISH_TARGET` 分别选择 publication。同一次 Gradle 调用不会创建两个 publication。实际配置见 [publish.gradle](../gradle/publish.gradle)、[maven-central-publish.gradle](../gradle/maven-central-publish.gradle) 和 [根构建配置](../build.gradle)。

| 渠道 | GROUP ID | PUBLISH_TARGET | Publication |
| --- | --- | --- | --- |
| GitHub Packages | `com.shuyu` | `github`（默认） | `release` |
| Maven Central | `io.github.carguo` | `mavenCentral` | `mavenCentral` |

版本以根目录的 [gradle.properties](../gradle.properties) 为准，17 源码使用 `PROJ_VERSION=17.0.0`，各模块 artifactId 以自身 `gradle.properties` 为准。模块同时应用两个脚本；目标属性决定本次创建哪一个 publication 和内部依赖坐标。跨渠道发布任务有禁用守卫，不能省略 Maven Central 的目标参数。

## 本地核对

分两次生成 [20 个模块](DEPENDENCIES.md#artifacts)的本地产物、POM 和 Gradle 元数据，以下命令不上传远端。

```sh
./gradlew -Pandroid.builder.sdkDownload=false -PPUBLISH_TARGET=github \
    generateMetadataFileForReleasePublication generatePomFileForReleasePublication verifyCastDependencyIsolation
./gradlew -Pandroid.builder.sdkDownload=false -PPUBLISH_TARGET=mavenCentral \
    generateMetadataFileForMavenCentralPublication generatePomFileForMavenCentralPublication verifyCastDependencyIsolation
```

Maven Central 签名使用 `GPG_PRIVATE_KEY`（base64 ASCII-armored 私钥）和 `GPG_PASSPHRASE` 两个环境变量；凭据配置见 [完整指南](MAVEN_CENTRAL_PUBLISH.md)。检查所有模块版本一致，内部坐标使用对应 group，默认 java/整包没有 jUPnP/Jetty，只有可选 cast 包含这些依赖。

## 发布验证与签名

标签发布与 Central 工作流先调用同一提交的 CI。`verifyCastDependencyIsolation` 检查 core、整包和 cast 的 POM。[tests/verify-release.sh](../tests/verify-release.sh) 还会运行单元测试、Lint、双渠道元数据校验和混淆消费端构建。本地发布目录为 `build/verification-maven17`，详见 [R8 验证](R8_ANALYZER_REPORT.md)。

Demo 本地 Release 默认输出 app-release-unsigned.apk。需要签名时从安全环境注入 GSY_SIGNING_FILE、GSY_STORE_PASSWORD、GSY_KEY_ALIAS、GSY_KEY_PASSWORD。标签构建默认读取 `release.jks`，如已设置 `GSY_SIGNING_KEY_BASE64` 则使用临时目录下解码的签名文件。仓库 Secrets 还需配置 `GSY_STORE_PASSWORD`、`GSY_KEY_ALIAS` 和 `GSY_KEY_PASSWORD`。缺少配置时签名步骤会失败，不能把未签名 APK 当作正式版本。不要将密码、证书或测试私钥写入源码。库的 Maven 签名与 APK 签名分别管理。

## 实际上传任务

GitHub Packages 使用 `GITHUB_ACTOR` / `GITHUB_TOKEN`：

```sh
./gradlew publishReleasePublicationToGsyvideoplayerRepository -PPUBLISH_TARGET=github
```

Maven Central 使用 Portal User Token 及 GPG 环境变量：

```sh
./gradlew publishMavenCentralPublicationToSonatypeRepository closeAndReleaseSonatypeStagingRepository -PPUBLISH_TARGET=mavenCentral
```

本项目通过 Gradle Nexus Publish Plugin 2.0.0 管理 staging 创建、关闭与 release，配置的是 Central Portal OSSRH Staging API。参考 [Sonatype 官方兼容指南](https://central.sonatype.org/publish/publish-portal-ossrh-staging-api/)。只有上传成功或 Gradle 命令成功，不等于用户已能从公开仓库下载；检查 staging/Portal 状态与最终 POM/AAR。

## tag 与工作流

向 `master`、`dev` 推送或提交拉取请求时，[CI](../.github/workflows/ci.yml) 按 `paths-ignore` 过滤变更。仅修改 Markdown、图片或 `CMakeLists.txt` 也会触发检查。推送分支不会发布版本。

推送 `v*` 标签后，[Release](../.github/workflows/release.yml) 和 [Publish to Maven Central](../.github/workflows/publish-maven-central.yml) 使用 JDK 21，分别对标签指向的提交重跑 CI。检查通过后，签名 APK 与 GitHub Release、GitHub Packages、Maven Central 分别执行。请逐项确认结果，再按 [README 依赖维护指南](README_DEPENDENCY_GUIDE.md) 更新首页。

为新版本先修改 `PROJ_VERSION`、核对对应提交，再创建与版本一致的 annotated tag：

```sh
# 替换为尚未发布的新版本；已发布的标签不重新创建或覆盖。
release_tag="v<new-version>"
git tag -a "$release_tag" -m "$release_tag"
git push origin "$release_tag"
```

手动触发 Central 工作流时，`version` 必须与所选 ref 的 `PROJ_VERSION` 一致。版本不匹配时工作流会失败。

## 使用方

下例为 17.0.0 发布后的 Maven Central 写法。确认公开仓库可下载后再升级，完整组合见[模块依赖](DEPENDENCIES.md)。

```groovy
repositories { mavenCentral() }
dependencies {
    implementation 'io.github.carguo:gsyvideoplayer:17.0.0'
    // 可选投屏：API 26
    implementation 'io.github.carguo:gsyvideoplayer-cast:17.0.0'
}
```

GitHub Packages 改用 `com.shuyu` 并配置个人 `read:packages` 凭据。不要在同一应用同时引入两组相同播放器模块，避免重复类/so。ABI 和模块组合见 [DEPENDENCIES.md](DEPENDENCIES.md)，v14.0.0 历史发布流水线与产物身份见 [V14_RELEASE_REVIEW.md](V14_RELEASE_REVIEW.md)。
