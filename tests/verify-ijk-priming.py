#!/usr/bin/env python3
"""17.0.0. Exercise the patched ff_ffplay.c gate using IJK's actual PCM tracker."""
import argparse
from pathlib import Path
import re
import subprocess
import tempfile

PATCH = Path(__file__).resolve().parents[1] / "third_party/gsy-ijk/patches/ijk.patch"


def extract_gate(source):
    definitions = re.findall(
        r"^static int audio_output_priming\(VideoState \*is\)\s*\{.*?^\}",
        source, flags=re.MULTILINE | re.DOTALL)
    if len(definitions) != 1:
        raise SystemExit("Expected exactly one audio_output_priming definition in ff_ffplay.c")
    gate = definitions[0]
    # A stale checkout must not validate a different patch with the same function name.
    patched = "\n".join(line[1:] for line in PATCH.read_text().splitlines()
                        if line.startswith(("+", " ")))
    if gate not in patched:
        raise SystemExit("The source gate differs from third_party/gsy-ijk/patches/ijk.patch")
    decoder = re.search(r"^static int audio_decode_frame\(FFPlayer \*ffp\)\s*\{.*?^\}",
                        source, flags=re.MULTILINE | re.DOTALL)
    if not decoder:
        raise SystemExit("Missing audio_decode_frame in ff_ffplay.c")
    # Both decisions must use the same polarity. The second one covers the
    # case where the first real PCM arrives from the old transform's tail.
    guards = (
        "if (!audio_output_priming(is)) is->audio_transform_draining = 3;",
        "if (reason == 3 && !audio_output_priming(is)) { "
        "audio_transform_pending(is, 1); is->audio_engine_drained = 1;",
    )
    for text in (decoder.group(), patched):
        normalized = " ".join(text.split())
        if not all(guard in normalized for guard in guards):
            raise SystemExit("Missing priming check before drain or after flushing the transform tail")
    return gate


HARNESS = r"""
#include <stdio.h>
#include <stdlib.h>
#include "ijksdl_audio_playback.h"

typedef struct {
    struct { SDL_AudioPlaybackTracker *source_aout; } audclk;
    struct { int serial; } audioq;
    struct { int frame_size; } audio_tgt;
    int audio_hw_buf_size;
} VideoState;

static int SDL_AoutGetPlaybackPosition(SDL_AudioPlaybackTracker *tracker,
                                       SDL_AudioPlaybackSnapshot *out) {
    return SDL_AudioPlaybackTracker_GetSnapshot(tracker, out);
}

#include "priming.inc"

#define CHECK(expr) do { if (!(expr)) { \
    fprintf(stderr, "FAIL %s (line %d)\n", #expr, __LINE__); exit(1); \
} } while (0)

static void verify(VideoState *is, const char *label, int expected) {
    int actual = audio_output_priming(is);
    if (actual != expected) {
        fprintf(stderr, "FAIL %s expected %d got %d\n", label, expected, actual);
        exit(1);
    }
    printf("PASS %s\n", label);
}

static void accept_pcm(SDL_AudioPlaybackTracker *t, int frames) {
    // Unknown timestamps still count as real audio. The physical frame count
    // is independent of the media clock and of a software tempo change.
    CHECK(SDL_AudioPlaybackTracker_AcceptRate(t, frames, 1, NAN, NAN,
        1.25 / 48000, 1.25) == SDL_AUDIO_PLAYBACK_OK);
}

int main(void) {
    SDL_AudioPlaybackSpan spans[8];
    SDL_AudioPlaybackTracker t;
    VideoState state = { .audioq.serial = 3, .audio_hw_buf_size = 8192,
                         .audio_tgt.frame_size = 2 };
    verify(&state, "no AudioTrack", 0);
    CHECK(SDL_AudioPlaybackTracker_Init(&t, spans, 8) == SDL_AUDIO_PLAYBACK_OK);
    state.audclk.source_aout = &t;
    CHECK(SDL_AudioPlaybackTracker_Reset(&t, 3, 1) == SDL_AUDIO_PLAYBACK_OK);
    CHECK(SDL_AudioPlaybackTracker_Observe(&t, 0) == SDL_AUDIO_PLAYBACK_OK);
    verify(&state, "empty before transform flush", 0);
    accept_pcm(&t, 1024);
    verify(&state, "real tail after flush, 1024/0", 1);
    CHECK(SDL_AudioPlaybackTracker_Observe(&t, 128) == SDL_AUDIO_PLAYBACK_OK);
    verify(&state, "short playback head, 1024/128", 1);
    state.audioq.serial++;
    verify(&state, "previous seek generation", 0);
    state.audioq.serial--;
    CHECK(SDL_AudioPlaybackTracker_Observe(&t, 1024) == SDL_AUDIO_PLAYBACK_OK);
    verify(&state, "fully consumed short input", 0);

    CHECK(SDL_AudioPlaybackTracker_Reset(&t, 3, 2) == SDL_AUDIO_PLAYBACK_OK);
    CHECK(SDL_AudioPlaybackTracker_Accept(&t, 1024, 0, NAN, NAN) == SDL_AUDIO_PLAYBACK_OK);
    CHECK(SDL_AudioPlaybackTracker_Observe(&t, 128) == SDL_AUDIO_PLAYBACK_OK);
    verify(&state, "synthetic only", 0);
    accept_pcm(&t, 1536);
    verify(&state, "real PCM follows synthetic startup", 1);

    // Same byte capacity, different frame sizes. Queued PCM must remain at the
    // boundary so an empty queue cannot accidentally satisfy either assertion.
    for (int bytes = 2; bytes <= 4; bytes *= 2) {
        state.audio_tgt.frame_size = bytes;
        int capacity = state.audio_hw_buf_size / bytes;
        CHECK(SDL_AudioPlaybackTracker_Reset(&t, 3, bytes + 2) == SDL_AUDIO_PLAYBACK_OK);
        accept_pcm(&t, capacity + 1024);
        CHECK(SDL_AudioPlaybackTracker_Observe(&t, capacity - 1) == SDL_AUDIO_PLAYBACK_OK);
        verify(&state, bytes == 2 ? "mono one frame short" : "stereo one frame short", 1);
        CHECK(SDL_AudioPlaybackTracker_Observe(&t, capacity) == SDL_AUDIO_PLAYBACK_OK);
        verify(&state, bytes == 2 ? "mono one buffer played" : "stereo one buffer played", 0);
    }
    return 0;
}
"""


def main():
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument("--source-root", required=True, type=Path,
                        help="Patched IJK checkout containing ijkmedia/")
    media = parser.parse_args().source_root.resolve() / "ijkmedia"
    gate = extract_gate((media / "ijkplayer/ff_ffplay.c").read_text())
    with tempfile.TemporaryDirectory(prefix="ijk-priming-") as tmp:
        work = Path(tmp)
        (work / "priming.inc").write_text(gate + "\n")
        (work / "check.c").write_text(HARNESS)
        subprocess.run(["cc", "-std=c11", "-Wall", "-Wextra", "-Werror", "-I", media / "ijksdl",
                        "check.c", "-lm", "-o", "check"], cwd=work, check=True)
        subprocess.run([work / "check"], cwd=work, check=True)


if __name__ == "__main__":
    main()
