# Session lifecycle host regression tests

The default invocation runs 48 frozen lifecycle cases and 40 [playback session
cases](PlaybackSessionTest.java) against the production manager. The additional
checks cover ownership of player and cache configuration, Looper handoff,
timeout cancellation, playback snapshots, recovery and terminal events.
See the [development record](../../doc/DEVELOPMENT.md) for the separate Android
build and physical device results.

Passing an explicit manager source selects the 48 historical cases only.
The manager at `9d37a8f` passed all 48. The original baseline at
`33070dab1ddebb4c516a40a2cc58af78e49dd252` passed 4 and failed 44.
Both were rechecked against the reference sources in this checkout.

## Run against a checkout

Requirements: Python 3 and a JDK exposing `jdk.compiler` (JDK 9 or later).
The recorded runs used Java 21 with Java source/target 8. An Android SDK,
Gradle, emulator, server and network access are not needed.

From the repository root:

```sh
python3 tests/rtsp-session/run_host_tests.py
```

By default the runner locates the checkout relative to this directory and tests
its production manager. A different complete manager can be supplied as a
positional argument; `--project-root` selects the checkout providing the current
reference sources. For example, compare the baseline without changing the
checked-out production file:

```sh
baseline_dir=$(mktemp -d)
git show 33070dab1ddebb4c516a40a2cc58af78e49dd252:gsyVideoPlayer-java/src/main/java/com/shuyu/gsyvideoplayer/GSYVideoBaseManager.java > "$baseline_dir/GSYVideoBaseManager.java"
python3 tests/rtsp-session/run_host_tests.py "$baseline_dir/GSYVideoBaseManager.java" --project-root . --label baseline
# Expected: nonzero exit, 4 pass and 44 fail
python3 tests/rtsp-session/run_host_tests.py --project-root . --label current
# Expected: zero exit, 48 frozen cases and 40 session cases pass
```

Each invocation creates a new isolated temporary build directory and removes it
on exit. To retain generated stubs/classes for inspection, pass
`--output /tmp/gsy-rtsp-host-results`; the runner creates a unique subdirectory
there, avoiding stale classes or overlap between concurrent runs. No production
source is edited, and no existing output directory is cleared.

## What is compiled

The entire supplied manager is copied byte-for-byte and compiled without
rewriting or extracting its methods. `SessionLifecycleTest.java` is unchanged
from the frozen 48-test fixture (SHA-256
`69fc34c087a2cae3fb4c4ed1f88323f868a1df6a5f5e455c4fc77b9a363d7160`).

These reference files are read directly from the selected checkout under
`gsyVideoPlayer-java/src/main/java/com/shuyu/gsyvideoplayer`, with
`gsyVideoPlayer-base` supported as the fallback module:

- `PlaybackSession.java` and `PlaybackSnapshot.java`
- `video/base/GSYVideoViewBridge.java`
- `listener/GSYMediaPlayerListener.java`
- `model/GSYModel.java`
- `model/VideoOptionModel.java`
- `player/IPlayerManager.java`
- `player/BasePlayerManager.java`
- `player/IPlayerInitSuccessListener.java`
- `cache/ICacheManager.java` and `cache/CachePreparation.java`

Android Handler/Looper and player dependencies are host-only stubs with explicit
queue ordering and manually controlled time. Injected preparation-failure stack
traces are expected fixture inputs. Source/target 8 checks Java compilation; it
does not verify the Android API surface or actual thread contention.

## Regression coverage

- A replaced at 6 seconds by B on the same synthetic IP and a different port:
  the old 8-second watchdog must not error B; B receives its full own deadline
- Old-player and already-queued callbacks checked at receipt and dispatch,
  including prepared, completion, buffering, seek, error, info and size events
- Repeated buffering starts, timeout disablement and obsolete dequeued timers
- New seeks both before an earlier native acknowledgement and before main-thread
  dispatch, including identical targets, rejected requests and decoder retry
- Replay while completion and buffering events are still queued
- Custom Looper shutdown before and after posting, delayed cleanup on the owning
  thread, chained handoffs, release acknowledgements and interrupted cache work
- 100 rapid port revisits; release and prepare/release/prepare ordering
- Synchronous and queued preparation failures, stale/current smart fallback,
  same-session fullscreen listener transfer and input-stream preparation

For a custom HandlerThread, call `releaseMediaPlayer(callback)` and wait for
a successful main-thread callback before quitting the thread. An eight-second
delivery check detects dropped or stalled owner tasks even with playback
timeouts disabled. A dead owner cannot safely release a thread-bound engine.
The manager drops its references and reports a failed release, or reports
`MEDIA_ERROR_LOOPER_UNAVAILABLE` in the error extra for an affected session.
A stalled owner retains the release barrier until it can resume cleanup.

The synthetic URLs never cause network access. The suite does not establish
RTSP protocol handling, native-library compatibility, Android AudioTrack or
MediaCodec behavior, physical-device playback, audible quality, A/V sync, ARM
runtime or 16 KiB page runtime support. Keep these host counts separate from
emulator, native build and device qualification results.
