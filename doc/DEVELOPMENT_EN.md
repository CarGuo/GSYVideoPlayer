# Testing and release checks

[中文](DEVELOPMENT.md) · [Project](../README.md) · [API and examples](GSYVIDEO_PLAYER_PROJECT_INFO_EN.md)

[View and Java](JAVA_TEST_PLAYBOOK.md#en) · [Compose and feed](COMPOSE_TEST_PLAYBOOK.md#en) · [Demo sources](VIDEO_URLS.md#en)

## Start with a local build

Use an installed Android SDK, JDK, adb, Python and FFmpeg. `verify-release.sh` uses an isolated build directory to verify publication metadata, minified consumers, tests and artifacts. It does not release a version. Run physical-device tests separately.

```sh
bash tests/verify-release.sh -Pandroid.builder.sdkDownload=false
```

## Check 15 and 16 callers

Use a separate Maven repository with all 15 reference AARs for each of 15.0.0 and 16.0.0. With `GSY_API_BASELINE` set, the script checks public and protected declarations before packaging consumers and writes `build/api-report.csv`. Only local runs can omit the baseline. Doing so skips the declaration, field and command linkage checks. GitHub Actions requires the baseline directory. Preserve Kotlin overloads visible on the JVM, including single-argument methods referenced by existing binaries. Follow the signature check with [behavior tests for existing callers](MIGRATION_17_EN.md).

```sh
REFERENCE_REPO="$(mktemp -d)"
bash tests/fetch-api-baseline.sh "$REFERENCE_REPO"
GSY_API_BASELINE="$REFERENCE_REPO" GSY_LEGACY_GRADLE=gradle \
  bash tests/verify-release.sh -Pandroid.builder.sdkDownload=false
```

The published 15.0.0 AAR predates PlayerCommand. The 16.0.0 AAR predates the standalone PlaybackEngine. The linkage test compiles subclasses against the two releases and also compiles extensions against the [post-16 interfaces](../tests/engine-linkage/post16). It runs them against the 17 AARs. The interface snapshots are test inputs only.

[CI](../.github/workflows/ci.yml) uses JDK 21 and a separate Gradle 8.14 installation. Set `REFERENCE_REPO` to an isolated temporary directory. The [fetcher](../tests/fetch-api-baseline.sh) retrieves the published AARs from Maven Central and reuses files with a matching SHA-256 digest. Set `GSY_LEGACY_GRADLE` to the Gradle 8.14 executable or its name on PATH. It builds the [Kotlin 1.9.20 and AGP 8.13.1 host](../tests/kotlin-legacy-host/build.gradle) in Release mode. The main build still uses its wrapper. Omitting this variable skips the host locally and fails verification in GitHub Actions.

With a baseline, the release check also verifies field access, constants and mutability in `build/api-fields.csv`. The [execution guide](../tests/api-coverage/README.md) separates JVM calls, clients compiled against previous releases and device observations. The playback lab checks GL pixels, RTMP receive and publish paths, and the IJK audio clock with two tracks. Run its IJK case immediately after starting playback to cover SoundTouch changes before the device buffer is primed. Repeat ordinary starts separately in the Java smoke host.

## Choose a device test app

- The [standalone host](../tests/session-consumer/README.md) contains one engine per build. Local fixtures and loopback services exercise VOD, live playback, cancellation, redirects, tracks, cache and account isolation. System tests RTSP over UDP. IJK and Media3 test RTSP and RTMP. Media3 adds DASH. Ali requires a license for the test application.
- The [Demo](DEMO_COVERAGE_17_EN.md) exercises real interactions. Run the commands below on a phone with the Debug Demo installed. Supply a device in `SERIAL` and repeat `--serial` for more devices. The scripts restart the selected Demo.

```sh
adb devices
python3 -B tests/verify-feed.py --serial "$SERIAL" --engine MEDIA3
python3 -B tests/verify-effects.py --serial "$SERIAL" --engine MEDIA3
python3 -B tests/verify-media.py --serial "$SERIAL" --engine MEDIA3
python3 -B tests/verify-library.py --serial "$SERIAL" --engine MEDIA3
python3 -B tests/verify-showcase.py --serial "$SERIAL" --engine MEDIA3 --pip
```

`verify-feed.py` compares first-frame and texture events, pause and resume, press-and-hold speed, consecutive handoffs, direction changes and background cancellation. `verify-effects.py` compares paused pixels, comment timing, ad skipping and content resumption. `verify-media.py` checks sources, subtitles, tracks, decoder preferences and caching. `verify-library.py` checks lists, concurrent sessions, compact windows, TV, foldables, web and casting discovery without sending media to nearby receivers. The commands show one Media3 run. Repeat with `SYSTEM`, `IJK` and a licensed `ALI`.

The feed test measures media time against the device clock for at least 2,200 ms at 2× and 1,400 ms at 1×. On IJK the test also checks that the output rate reaches the requested speed within 1,200 ms and stays there throughout the measurement. A seek, buffering event, backwards jump or selection change during sampling fails the test.

Run [showcase checks](../tests/verify-showcase.py) separately with `--mode widget`, `--mode list`, `--mode compose` or `--mode toolkit`. Scrolling selects a clip after the list settles. Visiting the details page and returning must preserve the session, selection and progress. Add `--pip` for system picture-in-picture. Compose switches between `GSYComposePlayer` and `GSYVideoPlayerView` and checks visible frames. The toolkit covers WebVTT, SRT, disabling captions, thumbnail previews during scrubbing, negative colors, JPEG and GIF. It uses `run-as` to read the two exports from the Debug Demo cache, decodes them in memory and requires distinct animation frames.

### Additional checks for maintainers

- With [Playback Lab](../tests/r8-consumer/DEVICE.md) installed, run `python3 -B tests/r8-consumer/run-audio.py --serial "$SERIAL"`. Pass `--package` for an application ID with a suffix. The test plays the two bundled audio tracks. It checks nonzero PCM, pulse spacing, app gain, mute and AudioTrack playback head progress in Media3. For IJK, Android and Ali it checks AudioFlinger consumption of both tracks by the test process. Use an option such as `--engine IJK` to select a single engine. It leaves system volume unchanged and records no audio. This cannot measure acoustic output from speakers or a Bluetooth device.

- Run [minified Java and Compose clients](../tests/r8-consumer/DEVICE.md) separately. Check release callbacks, output IDs, real pixels and position after seeking. A Demo run does not cover an existing binary client.
- [IJK audio priming](../tests/verify-ijk-priming.py) requires a patched IJK source tree containing `ijkmedia/` and a C compiler. The command below checks the native drain conditions before and after flushing the transform. Verify audible playback and progress on hardware separately.

```sh
python3 -B tests/verify-ijk-priming.py --source-root "$IJK_SOURCE_ROOT"
```

## Interpret results

Report failures, blocked licenses, unavailable hardware, unexecuted scenarios and passes separately. Local clips cannot establish network latency. A simulated receiver cannot establish TV compatibility. After checking ELF and APK alignment, inspect the device with `adb shell getconf PAGE_SIZE`. A pass on 4096-byte pages cannot establish operation on 16384-byte pages.

## Test projects

[Regression scenarios](REGRESSION_17_EN.md) · [Isolated consumer](../tests/session-consumer/README.md) · [R8 on devices](../tests/r8-consumer/DEVICE.md) · [API migration](MIGRATION_17_EN.md)
