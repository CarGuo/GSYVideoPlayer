package com.shuyu.gsyvideoplayer.core;

import android.app.Application;
import android.graphics.SurfaceTexture;
import android.media.AudioManager;
import android.os.Looper;
import android.view.Surface;

import com.shuyu.gsyvideoplayer.PlaybackSnapshot.Phase;
import com.shuyu.gsyvideoplayer.PlaybackSnapshot.Suppression;
import com.shuyu.gsyvideoplayer.PlaybackSnapshot.Wait;

import org.junit.After;
import org.junit.Test;
import org.junit.runner.RunWith;
import org.robolectric.RobolectricTestRunner;
import org.robolectric.RuntimeEnvironment;
import org.robolectric.annotation.Config;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;

import static com.shuyu.gsyvideoplayer.core.PlaybackController.Command.*;
import static org.junit.Assert.*;
import static org.robolectric.Shadows.shadowOf;

/** 17.0.0. A backend implementing just the 16 API must survive 17 controller commands. */
@RunWith(RobolectricTestRunner.class)
@Config(sdk = 33, application = Application.class, manifest = Config.NONE)
public class Engine16CompatibilityTest {
    private final PlaybackItem a = new PlaybackItem("a", "https://example.invalid/one");
    private final PlaybackItem b = new PlaybackItem("b", "https://example.invalid/two");
    private final SurfaceTexture texture = new SurfaceTexture(0);
    private final Surface surface = new Surface(texture);
    private final Application app = RuntimeEnvironment.getApplication();
    private PlaybackController queue;

    private void open(PlaybackEngine engine) {
        queue = new PlaybackController(engine, Arrays.asList(a, b));
        queue.setSurface(surface);
        queue.setForeground(true);
        queue.setPlayWhenReady(true);
        queue.select(0);
    }

    @After public void close() {
        if (queue != null) queue.close();
        surface.release();
        texture.release();
    }

    @Test public void legacyStopRevokesOutputRetiresSamplingAndReselectsWithoutReleasing() {
        Engine16 backend = new Engine16();
        open(backend);
        List<PlaybackController.State> updates = new ArrayList<>();
        PlaybackController.Observer observer = updates::add;
        queue.setObserver(observer);
        backend.events.onReady(a);
        backend.events.onFirstFrame(a);
        assertSame(a, backend.current);
        assertSame(surface, backend.surface);
        assertTrue(queue.isPlaying());
        queue.setSpeed(1.25f);
        assertEquals(1.25f, backend.speed, 0f);
        queue.seekTo(2000);
        assertEquals(2000, queue.getCurrentPosition());
        assertEquals(2000, queue.getStreamPositionMs());
        assertEquals(30000, queue.getDuration());
        long initial = queue.state().sessionId;
        queue.stop();
        queue.stop();
        assertFalse(backend.playing);
        assertTrue(updates.get(updates.size() - 1).stopped);
        assertFalse(queue.isPlaying());
        assertEquals(0, queue.getCurrentPosition());
        assertEquals(0, queue.getStreamPositionMs());
        assertEquals(0, queue.getDuration());
        assertNull(queue.getPlaybackSnapshot());
        assertFalse(queue.state().can(STOP));
        assertTrue(queue.state().can(PLAY));
        assertEquals(0, backend.releases);
        int stopped = updates.size();
        backend.events.onReady(a);
        backend.events.onFirstFrame(a);
        backend.events.onError(a, new IllegalStateException(), false);
        backend.events.onEnded(a);
        assertEquals(stopped, updates.size());
        queue.play();
        assertSame(a, backend.current);
        assertEquals(2, backend.selections);
        assertNotEquals(initial, queue.state().sessionId);
        assertTrue(queue.isPlaying());
        queue.close();
        assertEquals(1, backend.releases);
        assertNull(backend.surface);
    }

    @Test public void stopCancelsLegacyPreloadExactlyOnceAndRejectsItsLateCompletion() {
        Engine16.Preloader legacy = new Engine16.Preloader();
        open(legacy);
        queue.setPreloadDurationMs(1500);
        legacy.events.onReady(a);
        legacy.events.onFirstFrame(a);
        assertSame(b, legacy.candidate);
        legacy.events.onPreloaded(b);
        assertTrue(queue.state().preloaded);
        queue.stop();
        assertFalse(legacy.playing);
        assertNull(legacy.candidate);
        assertEquals(1, legacy.cancellations);
        legacy.events.onPreloaded(b);
        assertFalse(queue.state().preloaded);
        assertEquals(-1, queue.state().preloadIndex);
    }

    @Test public void muteOnlyEnginesPauseForDuckAndNeverAcknowledgeAdjustableGain() {
        Engine16 legacy = new Engine16();
        open(legacy);
        assertTrue(queue.state().can(MUTE));
        assertFalse(queue.state().can(CHANGE_VOLUME));
        assertThrows(UnsupportedOperationException.class, () -> queue.setVolume(.5f, .8f));
        assertThrows(UnsupportedOperationException.class, () -> legacy.setVolume(.5f, .8f));
        queue.setMuted(true);
        assertTrue(legacy.muted);
        queue.setMuted(false);
        assertFalse(legacy.muted);
        new AudioFocusBinding(app, queue).setPauseWhenDucked(false);
        AudioManager audio = (AudioManager) app.getSystemService(Application.AUDIO_SERVICE);
        AudioManager.OnAudioFocusChangeListener focus = shadowOf(audio).getLastAudioFocusRequest().listener;
        assertTrue(legacy.playing);
        focus.onAudioFocusChange(AudioManager.AUDIOFOCUS_LOSS_TRANSIENT_CAN_DUCK);
        shadowOf(Looper.getMainLooper()).idle();
        assertTrue(queue.state().requested);
        assertFalse(legacy.playing);
        focus.onAudioFocusChange(AudioManager.AUDIOFOCUS_GAIN);
        shadowOf(Looper.getMainLooper()).idle();
        assertTrue(legacy.playing);
        assertEquals(1, legacy.selections);
    }

    @Test public void mutedCandidateCanBePromotedWithoutAUnitGainCommand() {
        List<Engine16> slots = new ArrayList<>();
        PreloadingEngine feed = new FeedEngineFactory(ctx -> {
            Engine16 backend = new Engine16();
            slots.add(backend);
            return backend;
        }).create(app);
        open(feed);
        queue.setPreloadDurationMs(1500);
        Engine16 first = slots.get(0);
        first.events.onReady(a);
        first.events.onFirstFrame(a);
        Engine16 next = slots.get(1);
        assertTrue(next.muted);
        assertFalse(next.playing);
        assertNull(next.surface);
        next.events.onReady(b);
        queue.select(1);
        assertTrue(queue.state().warmSelection);
        assertNull(queue.state().error);
        assertEquals(1, first.releases);
        assertSame(surface, next.surface);
        assertFalse(next.muted);
        assertTrue(next.playing);
        assertEquals(1, next.selections);
        queue.stop();
        assertFalse(next.playing);
    }

    @Test public void readyOnlyListenersTolerateOmittedEventsAndKeepThePreparedItem() {
        Engine16.ReadyListener observer = new Engine16.ReadyListener();
        PlaybackEngine.Listener events = observer;
        events.onReady(a);
        events.onFirstFrame(a);
        events.onPreloaded(b);
        events.onError(b, new IllegalStateException(), true);
        events.onEnded(a);
        assertSame(a, observer.prepared);
    }

    @Test public void publishedSnapshotNamesStillRoundTripThroughSavedState() {
        assertArrayEquals(new Phase[]{Phase.PREPARING, Phase.READY, Phase.ENDED, Phase.ERROR,
                Phase.STOPPED}, Phase.values());
        assertArrayEquals(new Wait[]{Wait.NONE, Wait.PREPARE, Wait.BUFFER, Wait.SEEK}, Wait.values());
        assertArrayEquals(new Suppression[]{Suppression.PRELOAD, Suppression.HOST,
                Suppression.AUDIO_FOCUS, Suppression.AD}, Suppression.values());
        for (Phase p : Phase.values()) assertSame(p, Phase.valueOf(p.name()));
        for (Wait w : Wait.values()) assertSame(w, Wait.valueOf(w.name()));
        for (Suppression s : Suppression.values()) assertSame(s, Suppression.valueOf(s.name()));
    }
}
