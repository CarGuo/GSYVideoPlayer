package com.shuyu.gsyvideoplayer;

import android.graphics.SurfaceTexture;
import android.media.MediaPlayer;
import android.os.Looper;
import android.view.Surface;

import com.shuyu.gsyvideoplayer.core.PlaybackController;
import com.shuyu.gsyvideoplayer.core.PlaybackEngine;
import com.shuyu.gsyvideoplayer.core.PlaybackItem;
import com.shuyu.gsyvideoplayer.listener.GSYMediaPlayerListener;
import com.shuyu.gsyvideoplayer.model.VideoOptionModel;

import org.junit.After;
import org.junit.Before;
import org.junit.Test;
import org.junit.runner.RunWith;
import org.robolectric.RobolectricTestRunner;
import org.robolectric.RuntimeEnvironment;
import org.robolectric.annotation.Config;

import java.io.IOException;
import java.time.Duration;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

import static org.junit.Assert.*;
import static org.robolectric.Shadows.shadowOf;

/** 17.0.0. Exercise the published manager through its actual controller and Android main queue. */
@RunWith(RobolectricTestRunner.class)
@Config(sdk = 33, manifest = Config.NONE)
public class ManagerSessionTest {
    static final String FIRST = "rtsp://192.0.2.1:8554/live";
    static final String SECOND = "rtsp://192.0.2.1:9554/live";

    static final class Manager extends GSYVideoBaseManager {
        Manager() {
            init();
            initContext(RuntimeEnvironment.getApplication());
        }
        void open(String url) { prepare(url, null, false, 1f, false, null); }
        void finish() { releaseCurrentPlayback(); }
    }

    static class ViewEvents implements GSYMediaPlayerListener {
        final List<String> calls = new ArrayList<>();
        Runnable prepared, finished;
        void add(String item) {
            assertSame(Looper.getMainLooper(), Looper.myLooper());
            calls.add(item);
        }
        public void onPrepared() { add("prepared"); if (prepared != null) prepared.run(); }
        public void onAutoCompletion() { add("ended"); }
        public void onCompletion() { add("completion"); if (finished != null) finished.run(); }
        public void onBufferingUpdate(int percent) { add("buffer " + percent); }
        public void onSeekComplete() { add("seek"); }
        public void onError(int what, int extra) { add("error " + what + "/" + extra); }
        public void onInfo(int what, int extra) { add("info " + what); }
        public void onVideoSizeChanged() { add("size"); }
        public void onBackFullscreen() {}
        public void onVideoPause() {}
        public void onVideoResume() {}
        public void onVideoResume(boolean seek) {}
    }

    static class Decoder implements PlaybackEngine {
        Listener callback;
        PlaybackItem item;
        Surface output;
        boolean play, muted, ready, synchronous;
        float rate = 1f, gain = 1f;
        long position;
        int releases, stops, selections;
        @Override public void setListener(Listener listener) { callback = listener; }
        @Override public void setSurface(Surface value) { output = value; }
        @Override public void select(PlaybackItem request, int index, boolean value) {
            selections++;
            item = request;
            ready = false;
            play = value;
            if (synchronous) prepared();
        }
        void prepared() { ready = true; callback.onReady(item); }
        @Override public void setPlayWhenReady(boolean value) { play = value; }
        @Override public void setMuted(boolean value) { muted = value; }
        @Override public void setSpeed(float value) { rate = value; }
        @Override public boolean supportsVolume() { return true; }
        @Override public void setVolume(float l, float r) { gain = l; }
        @Override public void seekTo(long ms) { position = ms; }
        @Override public long getCurrentPosition() { return position; }
        @Override public long getDuration() { return 30000; }
        @Override public boolean isPlaying() { return play && ready; }
        @Override public void stop() { stops++; play = false; }
        @Override public void release() { releases++; play = false; }

        void late() {
            callback.onReady(item);
            callback.onVideoSizeChanged(item, 1920, 1080);
            callback.onFirstFrame(item);
            callback.onSeekComplete(item);
            callback.onBuffering(item, true);
            callback.onBuffering(item, false);
            callback.onEnded(item);
            callback.onError(item, new IOException("retired attempt"), false);
        }
    }

    final Manager manager = new Manager();
    final ViewEvents view = new ViewEvents();
    final List<Decoder> players = new ArrayList<>();
    final SurfaceTexture texture = new SurfaceTexture(0);
    final Surface output = new Surface(texture);

    @Before public void before() {
        manager.setListener(view);
        manager.setDisplay(output);
        manager.setEngineFactory(context -> {
            Decoder player = new Decoder();
            players.add(player);
            return player;
        });
        manager.setTimeOut(8000, true);
    }

    @After public void after() {
        manager.releaseMediaPlayer();
        for (Decoder player : players) assertEquals("Each owned decoder released exactly once", 1, player.releases);
        output.release();
        texture.release();
    }

    static void advance(long ms) { shadowOf(Looper.getMainLooper()).idleFor(Duration.ofMillis(ms)); }

    @Test public void oldEntryRetainsRequestAndAllTransportCommandsUseOneSession() {
        Map<String, String> headers = new HashMap<>();
        headers.put("X-Account", "a");
        manager.prepare(FIRST, headers, true, 1.25f, true, null, "mp4");
        headers.put("X-Account", "b");
        Decoder player = players.get(0);
        assertEquals("a", player.item.headers.get("X-Account"));
        assertEquals("mp4", player.item.overrideExtension);
        assertTrue(player.item.looping);
        assertTrue(player.item.cache);
        assertEquals(1.25f, player.rate, 0f);
        assertSame(output, player.output);
        player.prepared();
        assertTrue(manager.isPlaying());
        manager.pause();
        assertFalse(manager.isPlaying());
        manager.setSpeedPlaying(1.5f, true);
        assertEquals(1.5f, player.rate, 0f);
        manager.seekTo(5640);
        assertTrue(manager.getPlaybackSnapshot().seeking);
        player.callback.onSeekComplete(player.item);
        assertFalse(manager.getPlaybackSnapshot().seeking);
        assertEquals(5640, manager.getCurrentPosition());
        assertEquals(30000, manager.getDuration());
        manager.start();
        assertTrue(manager.isPlaying());
        manager.stop();
        assertFalse(manager.isPlaying());
        assertEquals(1, player.stops);
        manager.start();
        assertEquals(2, player.selections);
        assertSame(player, manager.getController().capability(Decoder.class));
        player.prepared();
        assertTrue(manager.isPlaying());
        assertEquals(Arrays.asList("prepared", "seek", "prepared"), view.calls);
    }

    @Test public void bufferingRenderedSizeSeekAndEndArriveOnceInOrder() {
        manager.open(FIRST);
        Decoder p = players.get(0);
        p.prepared();
        p.prepared();
        p.callback.onVideoSizeChanged(p.item, 1920, 1080);
        p.callback.onFirstFrame(p.item);
        p.callback.onFirstFrame(p.item);
        p.callback.onBuffering(p.item, true);
        p.callback.onBuffering(p.item, false);
        manager.seekTo(2350);
        p.callback.onSeekComplete(p.item);
        p.callback.onSeekComplete(p.item);
        p.callback.onEnded(p.item);
        p.callback.onEnded(p.item);
        assertEquals(1920, manager.getCurrentVideoWidth());
        assertEquals(1080, manager.getCurrentVideoHeight());
        assertEquals(Arrays.asList("prepared", "size", "info " + MediaPlayer.MEDIA_INFO_VIDEO_RENDERING_START,
            "info 701", "info 702", "seek", "ended"), view.calls);
    }

    @Test public void portSwitchFencesPreviousCallbacksAndStartsFullNewDeadline() {
        manager.open(FIRST);
        advance(6000);
        Decoder first = players.get(0);
        manager.onCacheAvailable(null, FIRST, 78);
        manager.open(SECOND);
        ViewEvents next = new ViewEvents();
        manager.setListener(next);
        first.late();
        advance(7999);
        assertTrue(next.calls.isEmpty());
        assertEquals(0, manager.getBufferedPercentage());
        assertEquals(0, manager.getVideoWidth());
        advance(1);
        assertEquals(Collections.singletonList("error -192/-192"), next.calls);
        assertEquals(1, first.releases);
        assertEquals(1, players.get(1).stops);
    }

    @Test public void rapidRepeatedAddressesNeverReviveAnOldWatchdog() {
        for (int i = 0; i < 100; i++) {
            advance(10);
            manager.open(i % 2 == 0 ? FIRST : SECOND);
            if (i > 0) players.get(i - 1).late();
        }
        advance(7999);
        assertTrue(view.calls.isEmpty());
        advance(1);
        assertEquals(Collections.singletonList("error -192/-192"), view.calls);
    }

    @Test public void bufferingAfterReadyRearmsWithoutDuplicatingStartNotification() {
        manager.open(FIRST);
        Decoder player = players.get(0);
        player.prepared();
        advance(12000);
        player.callback.onBuffering(player.item, true);
        advance(3000);
        player.callback.onBuffering(player.item, true);
        advance(7999);
        assertEquals(Arrays.asList("prepared", "info 701"), view.calls);
        advance(1);
        assertEquals(Arrays.asList("prepared", "info 701", "error -192/-192"), view.calls);
        player.late();
        advance(10000);
        assertEquals(3, view.calls.size());
    }

    @Test public void pauseAndDisableEachCancelThePendingDeadline() {
        manager.open(FIRST);
        manager.pause();
        advance(9000);
        manager.start();
        advance(7999);
        manager.setTimeOut(8000, false);
        advance(9000);
        players.get(0).prepared();
        assertEquals(Collections.singletonList("prepared"), view.calls);
    }

    @Test public void queuedCacheAndLateDecoderEventsCannotOutliveRelease() {
        manager.open(FIRST);
        Decoder old = players.get(0);
        manager.onCacheAvailable(null, FIRST, 73);
        int[] acknowledgements = {0};
        manager.releaseMediaPlayer(success -> {
            assertTrue(success);
            assertNull(manager.getController());
            acknowledgements[0]++;
        });
        old.late();
        advance(9000);
        assertEquals(1, acknowledgements[0]);
        assertTrue(view.calls.isEmpty());
        assertEquals(0, manager.getBufferedPercentage());
        assertTrue(output.isValid());
    }

    @Test public void aQueuedCommandFromAnotherThreadKeepsPrepareReleasePrepareOrder() throws Exception {
        Thread worker = new Thread(() -> {
            manager.open(FIRST);
            manager.releaseMediaPlayer();
            manager.open(SECOND);
        });
        worker.start();
        worker.join();
        advance(0);
        Decoder last = players.get(players.size() - 1);
        assertEquals(SECOND, last.item.url);
        assertEquals(0, last.releases);
        for (int i = 0; i < players.size() - 1; i++) assertEquals(1, players.get(i).releases);
        manager.setDisplay(output);
        last.prepared();
        advance(9000);
        assertEquals(Collections.singletonList("prepared"), view.calls);
    }

    @Test public void preparedCallbackMayReleaseSynchronouslyDuringSelection() {
        Decoder player = new Decoder();
        player.synchronous = true;
        manager.setEngineFactory(context -> player);
        view.prepared = manager::releaseMediaPlayer;
        manager.open(FIRST);
        advance(9000);
        assertNull(manager.getController());
        assertEquals(1, player.releases);
        assertEquals(Collections.singletonList("prepared"), view.calls);
    }

    @Test public void completionMayStartANewSessionWithoutTheOldReleaseClosingIt() {
        manager.open(FIRST);
        view.finished = () -> manager.open(SECOND);
        manager.finish();
        assertEquals(1, players.get(0).releases);
        assertEquals(0, players.get(1).releases);
        assertEquals(SECOND, manager.getController().getCurrentItem().url);
    }

    @Test public void redirectedCallbacksGoToCurrentFullscreenListenerOnly() {
        manager.open(FIRST);
        Decoder decoder = players.get(0);
        ViewEvents fullscreen = new ViewEvents();
        manager.setLastListener(view);
        manager.setListener(fullscreen);
        decoder.prepared();
        decoder.callback.onFirstFrame(decoder.item);
        assertSame(view, manager.lastListener());
        assertTrue(view.calls.isEmpty());
        assertEquals(Arrays.asList("prepared", "info 3"), fullscreen.calls);
    }

    @Test public void borrowedSessionDetachesOnlyOurOutputAndIsNeverClosed() {
        Decoder player = new Decoder();
        try (PlaybackController borrowed = new PlaybackController(player)) {
            borrowed.setMediaItem(new PlaybackItem("id", FIRST));
            manager.bindController(borrowed);
            manager.setDisplay(output);
            manager.start();
            player.prepared();
            assertTrue(borrowed.isPlaying());
            manager.releaseMediaPlayer();
            assertFalse(borrowed.isReleased());
            assertFalse(borrowed.state().foreground);
            assertNull(player.output);
            assertTrue(output.isValid());
        }
        assertEquals(1, player.releases);
    }

    @Test public void oldSurfaceReleaseCannotDetachAnotherWindow() {
        manager.open(FIRST);
        Decoder player = players.get(0);
        player.prepared();
        SurfaceTexture nextTexture = new SurfaceTexture(0);
        Surface next = new Surface(nextTexture);
        try {
            manager.setDisplay(next);
            manager.releaseSurface(output);
            assertSame(next, player.output);
            assertTrue(manager.isPlaying());
            manager.releaseSurface(next);
            assertFalse(manager.isPlaying());
            assertTrue(next.isValid());
        } finally {
            next.release();
            nextTexture.release();
        }
    }

    @Test public void focusAndHostReleaseRespectPauseAndIndependentMutePreferences() {
        manager.setNeedMute(true);
        manager.open(FIRST);
        Decoder player = players.get(0);
        player.prepared();
        assertTrue(player.muted);
        manager.setSessionMuted(true);
        manager.setNeedMute(false);
        assertTrue(player.muted);
        manager.setSessionMuted(false);
        assertFalse(player.muted);
        manager.setPlaybackSuppressed(PlaybackSnapshot.Suppression.HOST, true);
        manager.setPlaybackSuppressed(PlaybackSnapshot.Suppression.AUDIO_FOCUS, true);
        manager.setPlaybackSuppressed(PlaybackSnapshot.Suppression.HOST, false);
        assertFalse(player.play);
        manager.pause();
        manager.setPlaybackSuppressed(PlaybackSnapshot.Suppression.AUDIO_FOCUS, false);
        assertFalse(player.play);
        manager.start();
        assertTrue(player.play);
    }

    @Test public void configuredOptionValuesAreCopiedBeforeAsyncPreparation() {
        VideoOptionModel value = new VideoOptionModel(1, "timeout", 234);
        manager.setOptionModelList(Collections.singletonList(value));
        value.setValueInt(0);
        assertEquals(234, manager.getOptionModelList().get(0).getValueInt());
    }

    @Test public void constructorFailureReleasesUnboundEngineAndReportsOnce() {
        Decoder decoder = new Decoder() {
            @Override public void setListener(Listener value) { throw new IllegalStateException("no listener"); }
        };
        manager.setEngineFactory(app -> decoder);
        manager.open(FIRST);
        assertNull(manager.getController());
        assertEquals(1, decoder.releases);
        assertEquals(java.util.Collections.singletonList("error -1/0"), view.calls);
        view.calls.clear();
        manager.setEngineFactory(app -> { throw new IllegalArgumentException("bad config"); });
        manager.open(FIRST);
        assertNull(manager.getController());
        assertEquals(java.util.Collections.singletonList("error -1/0"), view.calls);
    }
}
