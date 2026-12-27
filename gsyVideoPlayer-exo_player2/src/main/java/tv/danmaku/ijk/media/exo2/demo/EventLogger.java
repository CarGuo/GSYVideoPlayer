/*
 * Copyright (C) 2016 The Android Open Source Project
 *
 * Licensed under the Apache License, Version 2.0 (the "License");
 * you may not use this file except in compliance with the License.
 * You may obtain a copy of the License at
 *
 *      https://www.apache.org/licenses/LICENSE-2.0
 *
 * Unless required by applicable law or agreed to in writing, software
 * distributed under the License is distributed on an "AS IS" BASIS,
 * WITHOUT WARRANTIES OR CONDITIONS OF ANY KIND, either express or implied.
 * See the License for the specific language governing permissions and
 * limitations under the License.
 */
package tv.danmaku.ijk.media.exo2.demo;

import android.util.Log;

import androidx.annotation.NonNull;
import androidx.media3.common.Format;
import androidx.media3.common.Metadata;
import androidx.media3.common.PlaybackException;
import androidx.media3.common.PlaybackParameters;
import androidx.media3.common.Player;
import androidx.media3.common.Tracks;
import androidx.media3.common.VideoSize;
import androidx.media3.common.text.CueGroup;
import androidx.media3.exoplayer.DecoderCounters;
import androidx.media3.exoplayer.DecoderReuseEvaluation;
import androidx.media3.exoplayer.audio.AudioRendererEventListener;
import androidx.media3.exoplayer.metadata.MetadataOutput;
import androidx.media3.exoplayer.trackselection.MappingTrackSelector;
import androidx.media3.exoplayer.video.VideoRendererEventListener;



@androidx.annotation.OptIn(markerClass = androidx.media3.common.util.UnstableApi.class)
public final class EventLogger implements Player.Listener, MetadataOutput,
    AudioRendererEventListener, VideoRendererEventListener {

    // 17.0.0. Source URLs, metadata and exception text can contain credentials.
    private static final String TAG = "GSYMedia3";
    public EventLogger(MappingTrackSelector selector) {}

    public void onCues(CueGroup cueGroup) {
        Log.d(TAG, "onCues");
    }
    public void onIsLoadingChanged(boolean isLoading) {
        Log.d(TAG, "onIsLoadingChanged");
    }
    public void onPlaybackStateChanged(@Player.State int state) {
        Log.d(TAG, "onPlaybackStateChanged" + " " + state);
    }
    public void onPlayWhenReadyChanged(boolean playWhenReady, int reason) {
        Log.d(TAG, "onPlayWhenReadyChanged" + " " + reason);
    }
    public void onRepeatModeChanged(@Player.RepeatMode int repeatMode) {
        Log.d(TAG, "onRepeatModeChanged");
    }
    public void onShuffleModeEnabledChanged(boolean shuffleModeEnabled) {
        Log.d(TAG, "onShuffleModeEnabledChanged");
    }
    public void onPositionDiscontinuity(Player.PositionInfo oldPosition, Player.PositionInfo newPosition, @Player.DiscontinuityReason int reason) {
        Log.d(TAG, "onPositionDiscontinuity");
    }
    public void onPlaybackParametersChanged(PlaybackParameters playbackParameters) {
        Log.d(TAG, "onPlaybackParametersChanged");
    }
    public void onPlayerError(@NonNull PlaybackException error) {
        Log.d(TAG, "onPlayerError" + " " + error.errorCode);
    }
    public void onTracksChanged(@NonNull Tracks tracks) {
        Log.d(TAG, "onTracksChanged");
    }
    public void onMetadata(Metadata metadata) {
        Log.d(TAG, "onMetadata" + " " + metadata.length());
    }
    public void onAudioEnabled(DecoderCounters counters) {
        Log.d(TAG, "onAudioEnabled");
    }
    public void onAudioDecoderInitialized(String decoderName, long elapsedRealtimeMs,
                                          long initializationDurationMs) {
        Log.d(TAG, "onAudioDecoderInitialized");
    }
    public void onAudioInputFormatChanged(Format format, DecoderReuseEvaluation decoderReuseEvaluation) {
        Log.d(TAG, "onAudioInputFormatChanged");
    }
    public void onAudioDisabled(DecoderCounters counters) {
        Log.d(TAG, "onAudioDisabled");
    }
    public void onAudioSessionIdChanged(int audioSessionId) {
        Log.d(TAG, "onAudioSessionIdChanged");
    }
    public void onVideoEnabled(DecoderCounters counters) {
        Log.d(TAG, "onVideoEnabled");
    }
    public void onVideoDecoderInitialized(String decoderName, long elapsedRealtimeMs,
                                          long initializationDurationMs) {
        Log.d(TAG, "onVideoDecoderInitialized");
    }
    public void onVideoInputFormatChanged(Format format, DecoderReuseEvaluation decoderReuseEvaluation) {
        Log.d(TAG, "onVideoInputFormatChanged");
    }
    public void onVideoDisabled(DecoderCounters counters) {
        Log.d(TAG, "onVideoDisabled");
    }
    public void onDroppedFrames(int count, long elapsed) {
        Log.d(TAG, "onDroppedFrames" + " " + count);
    }
    public void onVideoSizeChanged(VideoSize videoSize) {
        Log.d(TAG, "onVideoSizeChanged" + " " + videoSize.width + "x" + videoSize.height);
    }
    public void onRenderedFirstFrame(Object output, long renderTimeMs) {
        Log.d(TAG, "onRenderedFirstFrame");
    }
    public void onSkipSilenceEnabledChanged(boolean skipSilenceEnabled) {
        Log.d(TAG, "onSkipSilenceEnabledChanged");
    }
}
