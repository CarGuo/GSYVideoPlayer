package com.shuyu.gsyvideoplayer.ui;

import android.graphics.SurfaceTexture;
import android.os.Looper;
import android.view.Surface;

import com.shuyu.gsyvideoplayer.core.PlaybackController;
import com.shuyu.gsyvideoplayer.core.PlaybackEngine;
import com.shuyu.gsyvideoplayer.core.PlaybackItem;

import org.junit.After;
import org.junit.Before;
import org.junit.Test;
import org.junit.runner.RunWith;
import org.robolectric.RobolectricTestRunner;
import org.robolectric.Shadows;
import org.robolectric.annotation.Config;
import org.robolectric.annotation.LooperMode;

import java.time.Duration;
import java.util.Arrays;
import java.util.Collections;

import static org.junit.Assert.*;

@RunWith(RobolectricTestRunner.class)
@Config(sdk = 33)
@LooperMode(LooperMode.Mode.PAUSED)
public class AdScheduleTest implements AdSchedule.Listener {
    private final PlaybackItem content = new PlaybackItem("movie", "file:///movie.mp4");
    private final PlaybackItem first = new PlaybackItem("intro", "file:///intro.mp4");
    private final PlaybackItem middle = new PlaybackItem("break", "file:///break.mp4");
    private final SurfaceTexture texture = new SurfaceTexture(0);
    private final Surface surface = new Surface(texture);
    private final Engine engine = new Engine();
    private final PlaybackController session = new PlaybackController(engine);
    private AdSchedule schedule;
    private Throwable failed;

    @Before public void setup() {
        session.setSurface(surface);
        session.setForeground(true);
        schedule = new AdSchedule(session, content, Arrays.asList(
            new AdSchedule.Ad(first, 0, 4000, 1500),
            new AdSchedule.Ad(middle, 8000, 0, -1)
        ), this);
    }

    @Override public void onChange(AdSchedule state) {}
    @Override public void onAdFailure(int index, Throwable error) { failed = error; }

    @After public void cleanup() {
        session.close();
        surface.release();
        texture.release();
    }

    private void tick() {
        Shadows.shadowOf(Looper.getMainLooper()).idleFor(Duration.ofMillis(110));
    }

    @Test public void skipUsesMediaTimeAndMidrollResumesExactInterruptedPositionOnce() {
        schedule.start();
        assertSame(first, engine.current);
        session.pause();
        Shadows.shadowOf(Looper.getMainLooper()).idleFor(Duration.ofSeconds(5));
        assertFalse(schedule.skip());
        session.play();
        engine.position = 1500;
        tick();
        assertTrue(schedule.skip());
        assertSame(content, engine.current);
        engine.position = 8087;
        tick();
        assertSame(middle, engine.current);
        assertEquals(8087, schedule.getContentPositionMs());
        assertFalse(schedule.skip());
        engine.listener.onEnded(middle);
        tick();
        assertSame(content, engine.current);
        assertEquals(8087, engine.position);
        session.seekTo(1);
        tick();
        session.seekTo(9100);
        tick();
        assertSame(content, engine.current);
        assertEquals(4, engine.selections);
    }

    @Test public void adFailureRestoresContentWithoutLosingUserPauseOrMute() {
        session.pause();
        session.setMuted(true);
        schedule.start(8900, 1, 1290);
        assertSame(middle, engine.current);
        assertEquals(1290, engine.position);
        Throwable error = new IllegalStateException("decoder");
        engine.listener.onError(middle, error, false);
        tick();
        assertSame(error, failed);
        assertNull(session.state().error);
        assertSame(content, engine.current);
        assertEquals(8900, engine.position);
        assertFalse(session.state().requested);
        assertTrue(session.state().muted);
    }

    @Test public void retryPreservesPlayheadAndMidrollWhileReplayStartsANewSchedule() {
        schedule.start(3400, 1, -1);
        engine.position = 5790;
        tick();
        // Native failures can retire the decoder before notifying the controller.
        engine.position = 0;
        engine.listener.onError(content, new IllegalStateException("network"), false);
        session.play();
        assertEquals(5790, schedule.getContentPositionMs());
        tick();
        assertSame(content, engine.current);
        assertEquals(5790, engine.position);
        assertEquals(1, schedule.getNextAdIndex());
        engine.position = 8088;
        tick();
        assertSame(middle, engine.current);
        engine.listener.onEnded(middle);
        tick();
        assertSame(content, engine.current);
        assertEquals(8088, engine.position);
        engine.listener.onEnded(content);
        session.play();
        tick();
        assertSame(first, engine.current);
        assertEquals(0, schedule.getNextAdIndex());
        assertEquals(0, schedule.getContentPositionMs());
    }

    @Test public void seekAcrossSeveralMidrollsPlaysOnlyTheLatestAndResumesOnce() {
        schedule.close();
        PlaybackItem later = new PlaybackItem("later", "file:///later.mp4");
        schedule = new AdSchedule(session, content, Arrays.asList(
                new AdSchedule.Ad(first, 2_000, 0, -1),
                new AdSchedule.Ad(middle, 5_000, 0, 0),
                new AdSchedule.Ad(later, 9_000, 0, -1)), this);
        schedule.start();
        session.seekTo(8_700);
        tick();
        assertSame(middle, engine.current);
        assertEquals(1, schedule.getNextAdIndex());
        assertTrue(schedule.skip());
        tick();
        assertSame(content, engine.current);
        assertEquals(8_700, engine.position);
        assertEquals(3, engine.selections);
        engine.position = 9_200;
        tick();
        assertSame(later, engine.current);
    }

    @Test public void immediateSeekAfterRetrySupersedesSavedContentPosition() {
        schedule.start(5_900, 1, -1);
        engine.listener.onError(content, new IllegalStateException("network"), false);
        session.play();
        session.seekTo(1_300);
        tick();
        assertEquals(1_300, engine.position);
        assertEquals(1_300, schedule.getContentPositionMs());
        assertEquals(2, engine.selections);
    }

    @Test public void changingContentAfterAnErrorDoesNotRestoreTheOldSelection() {
        schedule.start(1900, 1, -1);
        engine.listener.onError(content, new IllegalStateException("network"), false);
        PlaybackItem replacement = new PlaybackItem(content.id, content.url);
        session.setMediaItem(replacement);
        tick();
        assertNull(session.capability(AdSchedule.class));
        assertSame(replacement, engine.current);
        assertEquals(0, engine.position);
    }

    @Test public void replacingSourceWinsOverAlreadyQueuedAdCompletion() {
        schedule.start();
        engine.listener.onEnded(first);
        PlaybackItem next = new PlaybackItem("new", "file:///new.mp4");
        session.setMediaItem(next);
        tick();
        assertSame(next, engine.current);
        assertNull(session.capability(AdSchedule.class));
        assertFalse(schedule.skip());
        assertEquals(2, engine.selections);
    }

    @Test public void cutoffAndControllerCloseRetireTimers() {
        schedule.start();
        engine.position = 4020;
        tick();
        assertSame(content, engine.current);
        engine.position = 9800;
        session.close();
        tick();
        assertEquals(2, engine.selections);
        assertFalse(schedule.isPlayingAd());
    }

    @Test public void invalidBreakCannotInstallOrReplaceAnActiveSchedule() {
        assertThrows(IllegalArgumentException.class, () -> new AdSchedule.Ad(first, 0, 1200, 1300));
        assertThrows(IllegalArgumentException.class, () -> new AdSchedule.Ad(
                new PlaybackItem.Builder("live", "file:///live").live(true).build(), 0, 0, -1));
        assertThrows(IllegalStateException.class,
            () -> new AdSchedule(session, content, Collections.emptyList(), this));
        assertSame(schedule, session.capability(AdSchedule.class));
    }

    private static final class Engine implements PlaybackEngine {
        Listener listener;
        PlaybackItem current;
        long position;
        int selections;

        @Override public void select(PlaybackItem item, int index, boolean play) {
            current = item;
            position = 0;
            selections++;
            listener.onReady(item);
        }
        @Override public void setListener(Listener listener) { this.listener = listener; }
        @Override public void seekTo(long ms) { position = ms; listener.onSeekComplete(current); }
        @Override public long getCurrentPosition() { return position; }
        @Override public long getDuration() { return 20_000; }
        @Override public boolean isPlaying() { return false; }
        @Override public void release() {}
        @Override public void stop() {}
        @Override public void setVolume(float left, float right) {}
        @Override public void setSurface(Surface value) {}
        @Override public void setPlayWhenReady(boolean value) {}
        @Override public void setMuted(boolean value) {}
        @Override public void setSpeed(float speed) {}
    }
}
