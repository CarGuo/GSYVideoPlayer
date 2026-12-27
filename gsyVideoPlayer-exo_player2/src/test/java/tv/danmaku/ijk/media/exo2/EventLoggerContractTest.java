package tv.danmaku.ijk.media.exo2;

import androidx.media3.common.C;
import androidx.media3.common.Format;
import androidx.media3.common.MediaItem;
import androidx.media3.common.Metadata;
import androidx.media3.common.PlaybackException;
import androidx.media3.common.PlaybackParameters;
import androidx.media3.common.Player;
import androidx.media3.common.Tracks;
import androidx.media3.common.VideoSize;
import androidx.media3.common.text.Cue;
import androidx.media3.common.text.CueGroup;
import androidx.media3.exoplayer.DecoderCounters;

import org.junit.Test;
import org.junit.runner.RunWith;
import org.robolectric.RobolectricTestRunner;
import org.robolectric.annotation.Config;
import org.robolectric.shadows.ShadowLog;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.List;

import tv.danmaku.ijk.media.exo2.demo.EventLogger;

import static org.junit.Assert.*;

/** 17.0.0. Published callbacks may identify the transition but must not log source or track data. */
@RunWith(RobolectricTestRunner.class)
@Config(sdk = 33, manifest = Config.NONE)
@androidx.annotation.OptIn(markerClass = androidx.media3.common.util.UnstableApi.class)
public class EventLoggerContractTest {
    @Test public void rendererAndTransportDiagnosticsNeverCopyPayloadsOrThrowables() {
        String marker = "private-fixture";
        Format format = new Format.Builder().setLabel(marker).build();
        MediaItem item = MediaItem.fromUri("https://example.invalid/" + marker);
        DecoderCounters counts = new DecoderCounters();
        Player.PositionInfo from = new Player.PositionInfo(null, 0, item, null, 0, 0, 0, C.INDEX_UNSET, C.INDEX_UNSET);
        Player.PositionInfo to = new Player.PositionInfo(null, 0, item, null, 0, 100L, 100L, C.INDEX_UNSET, C.INDEX_UNSET);
        EventLogger logger = new EventLogger(null);
        ShadowLog.clear();
        logger.onCues(new CueGroup(Collections.singletonList(new Cue.Builder().setText(marker).build()), 0L));
        logger.onIsLoadingChanged(true);
        logger.onPlaybackStateChanged(Player.STATE_READY);
        logger.onPlayWhenReadyChanged(true, Player.PLAY_WHEN_READY_CHANGE_REASON_USER_REQUEST);
        logger.onRepeatModeChanged(Player.REPEAT_MODE_ALL);
        logger.onShuffleModeEnabledChanged(true);
        logger.onPositionDiscontinuity(from, to, Player.DISCONTINUITY_REASON_SEEK);
        logger.onPlaybackParametersChanged(PlaybackParameters.DEFAULT);
        logger.onPlayerError(new PlaybackException(marker, new IllegalArgumentException(marker),
            PlaybackException.ERROR_CODE_IO_FILE_NOT_FOUND));
        logger.onTracksChanged(Tracks.EMPTY);
        logger.onMetadata(new Metadata());
        logger.onAudioEnabled(counts);
        logger.onAudioDecoderInitialized(marker, 100L, 20L);
        logger.onAudioInputFormatChanged(format, null);
        logger.onAudioDisabled(counts);
        logger.onAudioSessionIdChanged(37);
        logger.onVideoEnabled(counts);
        logger.onVideoDecoderInitialized(marker, 200L, 40L);
        logger.onVideoInputFormatChanged(format, null);
        logger.onVideoDisabled(counts);
        logger.onDroppedFrames(3, 100L);
        logger.onVideoSizeChanged(new VideoSize(1280, 720));
        logger.onRenderedFirstFrame(marker, 301L);
        logger.onSkipSilenceEnabledChanged(true);
        List<String> messages = new ArrayList<>();
        for (ShadowLog.LogItem log : ShadowLog.getLogsForTag("GSYMedia3")) {
            assertFalse(log.msg.contains(marker));
            assertNull(log.throwable);
            messages.add(log.msg);
        }
        assertEquals(Arrays.asList("onCues", "onIsLoadingChanged", "onPlaybackStateChanged " + Player.STATE_READY,
            "onPlayWhenReadyChanged " + Player.PLAY_WHEN_READY_CHANGE_REASON_USER_REQUEST, "onRepeatModeChanged",
            "onShuffleModeEnabledChanged", "onPositionDiscontinuity", "onPlaybackParametersChanged",
            "onPlayerError " + PlaybackException.ERROR_CODE_IO_FILE_NOT_FOUND, "onTracksChanged", "onMetadata 0",
            "onAudioEnabled", "onAudioDecoderInitialized", "onAudioInputFormatChanged", "onAudioDisabled",
            "onAudioSessionIdChanged", "onVideoEnabled", "onVideoDecoderInitialized", "onVideoInputFormatChanged",
            "onVideoDisabled", "onDroppedFrames 3", "onVideoSizeChanged 1280x720", "onRenderedFirstFrame",
            "onSkipSilenceEnabledChanged"), messages);
    }
}
