#!/usr/bin/env bash
# Post-15.0.0. Both release workflows call the same tests on their own checkout.
set -euo pipefail
cd "$(dirname "$0")/.."
python3 tests/verify-demo-routes.py
python3 -B tests/test-verify-api.py
python3 -B tests/r8-consumer/test-run-audio.py

# Source builds use the same settings as production. No repository upload or release key is required.
# Isolate Maven Local so the checkout cannot replace a developer's installed release.
repo="$PWD/build/verification-maven17"
./gradlew "$@" -Dmaven.repo.local="$repo" -PPUBLISH_TARGET=github publishToMavenLocal \
  :app:assembleDebug :app:assembleRelease :app:bundleRelease :r8-consumer:assembleRelease \
  :gsyVideoPlayer-core:test :gsyVideoPlayer-core:writeEngineTestClasspath :gsyVideoPlayer-media3:test :gsyVideoPlayer-system:test :gsyVideoPlayer-ijk:test \
  :gsyVideoPlayer-ali:test :gsyVideoPlayer-ui:test :gsyVideoPlayer-ui-compose:test \
  :gsyVideoPlayer-core:lintRelease :gsyVideoPlayer-media3:lintRelease :gsyVideoPlayer-system:lintRelease \
  :gsyVideoPlayer-ijk:lintRelease :gsyVideoPlayer-ali:lintRelease :gsyVideoPlayer-ui:lintRelease \
  :gsyVideoPlayer-ui-compose:lintRelease \
  :gsyVideoPlayer-exo_player2:test :gsyVideoPlayer-aliplay:test :gsyVideoPlayer-java:test :gsyVideoPlayer-proxy_cache:test \
  :gsyVideoPlayer-cast:test :gsyVideoPlayer-compose:test :app:testDebugUnitTest :app:testReleaseUnitTest \
  :gsyVideoPlayer-base:lintRelease :gsyVideoPlayer-java:lintRelease \
  :gsyVideoPlayer-exo_player2:lintRelease :gsyVideoPlayer-aliplay:lintRelease :gsyVideoPlayer-cast:lintRelease :gsyVideoPlayer-proxy_cache:lintRelease \
  :gsyVideoPlayer-compose:lintRelease :app:lintRelease :r8-consumer:lintRelease \
  verifyCastDependencyIsolation generateMetadataFileForReleasePublication generatePomFileForReleasePublication
# 17.0.0. Kotlin internal members may have public JVM descriptors. Compare the
# actual AARs before building consumers when the immutable 15/16 inputs exist.
if [[ "${GITHUB_ACTIONS:-}" == true ]]; then
  : "${GSY_API_BASELINE:?CI requires both published API baselines}"
  : "${GSY_LEGACY_GRADLE:?CI requires Gradle 8 for kotlin-legacy-host}"
fi
if [[ -n "${GSY_API_BASELINE:-}" ]]; then
  python3 -B tests/verify-api.py --baseline "$GSY_API_BASELINE" --candidate "$repo" --csv build/api-report.csv
  # 17.0.0. A protected field may still resolve but reject an existing package peer.
  python3 -B tests/verify-field-contract.py --baseline "$GSY_API_BASELINE" --candidate "$repo" --csv build/api-fields.csv
  ijk=("${GRADLE_USER_HOME:-$HOME/.gradle}"/caches/modules-2/files-2.1/io.github.carguo/gsyijkjava/1.0.0/*/gsyijkjava-1.0.0.aar)
  # API 33 was resolved by the core tests. Use that same local Robolectric jar.
  sdk=("$HOME"/.m2/repository/org/robolectric/android-all-instrumented/13-*/android-all-instrumented-13-*.jar)
  [[ -f "${sdk[0]}" ]] || { echo 'Missing Robolectric API 33 dependency' >&2; exit 1; }
  python3 -B tests/verify-command-linkage.py --baseline "$GSY_API_BASELINE" --candidate "$repo" \
    --engine-test-classpath gsyVideoPlayer-core/build/engine-runtime.txt --robolectric-dir "$(dirname "${sdk[0]}")" \
    --ijk-aar "${ijk[0]}" --android-jar "${ANDROID_HOME:-${ANDROID_SDK_ROOT:-}}/platforms/android-36/android.jar"
fi
if [[ -n "${GSY_LEGACY_GRADLE:-}" ]]; then
  "$GSY_LEGACY_GRADLE" "$@" -p tests/kotlin-legacy-host -PgsyConsumerRepository="$repo" :assembleRelease
fi
./gradlew "$@" -PPUBLISH_TARGET=mavenCentral verifyCastDependencyIsolation \
  generateMetadataFileForMavenCentralPublication generatePomFileForMavenCentralPublication
./gradlew "$@" -PgsyConsumerRepository="$repo" :r8-consumer:assembleRelease :r8-consumer:bundleRelease \
  :r8-consumer:dependencyInsight --configuration releaseRuntimeClasspath --dependency org.jetbrains.kotlin:kotlin-stdlib \
  :r8-consumer:verifyKotlinConsumerMatrix :r8-consumer:verifyKotlinHost
for host in aggregate-compose compose; do
  ./gradlew "$@" -PgsyConsumerRepository="$repo" -PgsyKotlinHost="$host" :r8-consumer:verifyKotlinHost
done
# 16.0.0: A compiler snippet alone cannot cover the Compose plugin, AndroidView or R8.
./gradlew "$@" -PgsyConsumerRepository="$repo" -PgsyKotlinHost=aggregate-compose -PgsyComposeSmoke \
  :r8-compose-smoke:assembleRelease :r8-compose-smoke:bundleRelease :r8-compose-smoke:lintRelease
# Check all three consumers after the final build, including incremental reruns.
./gradlew "$@" -PgsyConsumerRepository="$repo" -PgsyPlaybackLab \
  :r8-playback-lab:assembleRelease :r8-playback-lab:bundleRelease \
  :r8-playback-lab:assembleReleaseAndroidTest :r8-playback-lab:lintRelease
# 17.0.0. Link each standalone engine with the same minified host from published metadata.
for engine in system ijk media3 ali; do
  ./gradlew "$@" -PgsyConsumerRepository="$repo" -PsessionBackend="$engine" \
    :session-consumer:assembleRelease :session-consumer:lintRelease
  python3 -B tests/verify-artifacts.py --standalone "$engine"
done
python3 tests/verify-artifacts.py
