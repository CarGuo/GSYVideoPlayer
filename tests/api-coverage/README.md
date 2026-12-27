# 17.0.0 旧 API 运行记录

单测通过能确认断言成立。这里用 JVM 探针另行核实每条旧 JVM 签名是否实际执行，包含行覆盖工具通常会略过的 Kotlin 数据类方法。探针只供本地 JVM 和 Robolectric 单测使用，不打包进 SDK 或 APK。

## 运行

在仓库根目录执行。准备好 `tests/verify-api.py --csv` 生成的完整签名表和本地 17.0.0 Maven 目录。需要 JDK 17 以上、Python 3，以及 Gradle 缓存中的 ASM 9.x，也可以用 `ASM_JAR` 指定本地 jar。

```bash
export GSY_PROBE_DIR="$(mktemp -d)"
bash tests/api-coverage/build.sh "$GSY_PROBE_DIR" "$API_CSV" "$MAVEN_CANDIDATE"
cat > "$GSY_PROBE_DIR/probe.gradle" <<'GRADLE'
def dir = new File(System.getenv('GSY_PROBE_DIR')).canonicalFile
allprojects {
    tasks.withType(org.gradle.api.tasks.testing.Test).configureEach {
        jvmArgs "-javaagent:${dir}/api-probe.jar=${dir}/results"
        outputs.upToDateWhen { false }
        outputs.doNotCacheIf('Collect method executions in a fresh JVM') { true }
    }
}
GRADLE
./gradlew -I "$GSY_PROBE_DIR/probe.gradle" :gsyVideoPlayer-compose:testDebugUnitTest
```

可替换最后一行的测试任务。直接运行 JUnitCore 时把 `"-javaagent:$GSY_PROBE_DIR/api-probe.jar=$GSY_PROBE_DIR/results"` 传入测试 JVM。每轮请用空目录，避免混入前一次的结果。

## 核对结果

每个测试 JVM 退出时写一份 `results/hits-<pid>.tsv`。Robolectric 的多个类加载器向同一份记录去重写入。仅记录类型、JVM 类名、方法名和描述符，不收集参数值。读取时要同时匹配类名、方法名和描述符。

| 类型 | 证据 |
| --- | --- |
| N | 17.0.0 起只记录方法正常返回。抛异常退出不计入，旧 E 文件必须重新采集。 |
| I | 通过接口调用并正常返回 |
| V / S / P | 通过虚方法、静态方法或特殊调用并正常返回，可核实旧类名下继承的方法 |
| ! | 字节码转换异常，后面两列是类名和异常类型 |

加载类或解析到继承关系不会产生调用记录。核对继承时请区分旧类上的调用点和父类的方法体。调用点只采集指定项目包中的字节码。单测失败、测试进程异常退出、缺少输出文件或出现 `!` 时应先排查，再做统计。调用记录不能证明每个参数组合或实机解码都通过，仍需对应的行为断言和设备测试。

## 组合 JVM、旧字节码和真机记录

每组都使用新目录。先运行带参考库的 [发布检查](../../doc/DEVELOPMENT.md)，把 `API_CSV` 指向 `build/api-report.csv`，把 `MAVEN_CANDIDATE` 指向 `build/verification-maven17`。JVM 部分使用上面的脚本运行 `testDebugUnitTest`，包括 app 和所有带单测的播放器模块。以下命令只对旧客户端编译和执行过程启用探针。将 `ANDROID_JAR` 指向已安装平台的 android.jar，将 `IJK_AAR` 指向本地 gsyijkjava 1.0.0 AAR。

```sh
P="$GSY_PROBE_DIR"
JAVA_TOOL_OPTIONS="-javaagent:$P/api-probe.jar=$P/link" \
  python3 -B tests/verify-command-linkage.py --baseline "$REFERENCE_REPO" \
  --candidate "$MAVEN_CANDIDATE" --android-jar "$ANDROID_JAR" --ijk-aar "$IJK_AAR"

python3 -B tests/api-coverage/report.py --api "$API_CSV" --jvm "$P/results" --link "$P/link" \
  --output "$P/methods.csv" --remaining "$P/device.tsv"
./gradlew -Pandroid.builder.sdkDownload=false -PgsyPlaybackLab \
  -PgsyDeviceTargets="$P/device.tsv" :r8-playback-lab:assembleDebug
```

`device.tsv` 每行用制表符分隔 JVM 类名、方法名和描述符。可附加待复查的方法。设备探针只应用到显式指定此参数的 Debug 实验应用。它只记录方法标识并去重，避免连续绘制时日志被系统限流。只在专用测试设备安装本轮实验包。下列命令会冷启动该包、对本地片源进行播放操作，并用 FFmpeg、FFprobe 和临时 adb reverse 端口验证 RTMP。需要已安装的工具和可用的回环端口。

```sh
python3 -B tests/api-coverage/run-device.py --serial "$SERIAL" --output "$P/phone.tsv" --ijk-runs 5
python3 -B tests/api-coverage/report.py --api "$API_CSV" --jvm "$P/results" --link "$P/link" \
  --device phone "$P/phone.tsv" --output "$P/combined.csv" --remaining "$P/unobserved.tsv"
```

使用自定义包名时给 run-device.py 增加 `--package`。单独运行未插桩的混淆实验包时省略 `--output`。输出中 `R` 表示真机调用正常返回，包含 JNI 调用。报告中的 `First evidence` 仅用于去重，其他列保留每一组的记录。类与字段由 verify-api.py 和 verify-field-contract.py 单独核对。单个方法被调用，无法证明其全部取值、时序、厂商设备和失败分支均正确。

- RenderLabActivity 读取真实帧，验证 EGL、外部纹理、帧缓冲、着色器、滤镜和多通道绘制。
- RtmpContractActivity 使用 RtmpClient 拉流和暂停恢复，分别通过 RtmpClient、RTMPMuxer 推流并在接收端检查 H.264 和 AAC。RTMPMuxer 是发布器，其 read 只检查关闭后的返回及缓冲区边界，不能当成拉流证据。
- IjkContractActivity 直接调用旧 IJK 管理器，在开始播放后显式切换 SoundTouch，检查双音轨、输出解绑、暂停、定位、进度、停止和释放。用无探针的 Java 兼容宿主启动 SmokeActivity 时，可额外传入 `--ei ijkClockRounds 50` 测试普通起播。每轮同时核对首帧、播放状态、画面与管理器位置。
