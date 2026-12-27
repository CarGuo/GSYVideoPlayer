# Testing and release checks

[中文](DEVELOPMENT.md) · [Project](../README.md) · [API and examples](GSYVIDEO_PLAYER_PROJECT_INFO_EN.md)

## Start with a local build

Use an installed Android SDK, JDK, adb, Python and FFmpeg. `verify-release.sh` uses an isolated local Maven repository to verify publication metadata, minified consumers, tests and artifacts. It does not release a version. Run physical-device tests separately.

```sh
bash tests/verify-release.sh -Pandroid.builder.sdkDownload=false
```

## Check 15 and 16 callers

Use a separate Maven repository with all 15 reference AARs for each of 15.0.0 and 16.0.0. With `GSY_API_BASELINE` set, the script checks public and protected declarations before packaging consumers and writes `build/api-report.csv`. Without a reference repository this check is skipped. Preserve Kotlin overloads visible on the JVM, including single-argument methods referenced by existing binaries. Follow the signature check with [behavior tests for existing callers](MIGRATION_17_EN.md).

```sh
GSY_API_BASELINE="$REFERENCE_REPO" bash tests/verify-release.sh -Pandroid.builder.sdkDownload=false
```

The release check also verifies field access, constants and mutability in `build/api-fields.csv`. The [execution guide](../tests/api-coverage/README.md) separates JVM calls, clients compiled against previous releases and device observations. The playback lab checks GL pixels, RTMP receive and publish paths, and the IJK audio clock with two tracks. Run its IJK case immediately after starting playback to cover SoundTouch changes before the device buffer is primed. Repeat ordinary starts separately in the Java smoke host.

## Two device apps

- The [standalone host](../tests/session-consumer/README.md) contains one engine per build. Local fixtures and loopback services exercise VOD, live playback, cancellation, redirects, tracks, cache and account isolation. System tests RTSP over UDP. IJK and Media3 test RTSP and RTMP. Media3 adds DASH. Ali requires a license for the test application.
- The [Demo](DEMO_COVERAGE_17_EN.md) exercises real interactions. Run the commands below on a phone with the Debug Demo installed. Supply a device in `SERIAL` and repeat `--serial` for more devices. The scripts restart the selected Demo.

```sh
adb devices
python3 -B tests/verify-feed.py --serial "$SERIAL" --engine MEDIA3
python3 -B tests/verify-effects.py --serial "$SERIAL" --engine MEDIA3
python3 -B tests/verify-media.py --serial "$SERIAL" --engine MEDIA3
python3 -B tests/verify-library.py --serial "$SERIAL" --engine MEDIA3
```

`verify-feed.py` compares first-frame and texture events, pause and resume, press-and-hold speed, consecutive handoffs, direction changes and background cancellation. `verify-effects.py` compares paused pixels, comment timing, ad skipping and content resumption. `verify-media.py` checks sources, subtitles, tracks, decoder preferences and caching. `verify-library.py` checks lists, concurrent sessions, compact windows, TV, foldables, web and casting discovery without sending media to nearby receivers. The commands show one Media3 run. Repeat with `SYSTEM`, `IJK` and a licensed `ALI`.

## Interpret results

Report failures, blocked licenses, unavailable hardware, unexecuted scenarios and passes separately. Local clips cannot establish network latency. A simulated receiver cannot establish TV compatibility. After checking ELF and APK alignment, inspect the device with `adb shell getconf PAGE_SIZE`. A pass on 4096-byte pages cannot establish operation on 16384-byte pages.

## Test projects

[Regression scenarios](REGRESSION_17_EN.md) · [Isolated consumer](../tests/session-consumer/README.md) · [R8 on devices](../tests/r8-consumer/DEVICE.md) · [API migration](MIGRATION_17_EN.md)
