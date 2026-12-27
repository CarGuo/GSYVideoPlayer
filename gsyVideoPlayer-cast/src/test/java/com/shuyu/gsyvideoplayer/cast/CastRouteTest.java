package com.shuyu.gsyvideoplayer.cast;

import static org.junit.Assert.*;
import static org.robolectric.Shadows.shadowOf;

import android.content.Context;
import android.os.Looper;
import android.view.Surface;

import com.shuyu.gsyvideoplayer.core.PlaybackController;
import com.shuyu.gsyvideoplayer.core.PlaybackEngine;
import com.shuyu.gsyvideoplayer.core.PlaybackItem;

import org.junit.After;
import org.junit.Test;
import org.junit.runner.RunWith;
import org.robolectric.RobolectricTestRunner;
import org.robolectric.RuntimeEnvironment;
import org.robolectric.annotation.Config;
import org.robolectric.annotation.LooperMode;

import java.time.Duration;
import java.util.Collections;
import java.util.concurrent.TimeoutException;

@RunWith(RobolectricTestRunner.class)
@Config(sdk = 33, manifest = Config.NONE)
@LooperMode(LooperMode.Mode.PAUSED)
public class CastRouteTest {
    private static final String URL = "https://example.org/movie.mp4";
    private final Context app = RuntimeEnvironment.getApplication();
    private final Local engine = new Local();
    private final Provider provider = new Provider();
    private final Remote tv = provider.tv;
    private final PlaybackController player = create(engine, provider);
    private final CastRoute route = player.capability(CastRoute.class);

    private PlaybackController create(Local local, Provider network) {
        PlaybackController result = new PlaybackController.Builder(app, context -> local)
                .addExtension(CastRoute.extension(app, () -> network)).build();
        result.setMediaItem(new PlaybackItem.Builder("A", URL).mimeType("video/mp4").build());
        result.play();
        return result;
    }

    @After public void tearDown() {
        player.close();
        if (tv.listener != null) tv.listener.onStateChanged(CastState.STOPPED);
    }

    private void connect() {
        route.discover();
        route.connect(provider.device, "Movie");
        assertEquals(CastState.CONNECTING, route.state().transport);
        provider.callback.onConnected(tv);
    }

    @Test public void transfersPositionAndWaitsForStopBeforeResumingPhone() {
        connect();
        assertFalse(player.state().requested);
        assertEquals(3000, tv.media.getStartPositionMs());
        assertEquals(URL, tv.media.getUrl());
        assertEquals("video/mp4", tv.media.getMimeType());
        assertTrue(tv.requested);
        tv.listener.onStateChanged(CastState.PLAYING);
        route.seekTo(6100);
        route.setVolume(.4f);
        assertEquals(6100, tv.seek);
        assertEquals(.4f, tv.volume, 0f);
        tv.listener.onPositionChanged(8900, 30000);
        assertEquals(8900, route.state().positionMs);
        route.disconnect();
        player.play();
        assertTrue(route.state().returning);
        assertFalse(player.state().requested);
        assertEquals(1, tv.stops);
        assertEquals(0, tv.releases);
        tv.listener.onStateChanged(CastState.STOPPED);
        assertTrue(player.state().requested);
        assertEquals(8900, player.getCurrentPosition());
        assertEquals(1, tv.releases);
        assertNull(route.state().device);
    }

    @Test public void pausedPhoneAndRemoteControlsPreserveIntentOnReturn() {
        player.pause();
        connect();
        assertFalse(tv.requested);
        tv.listener.onStateChanged(CastState.PAUSED);
        route.play();
        assertTrue(tv.requested);
        tv.listener.onStateChanged(CastState.PLAYING);
        route.pause();
        assertFalse(tv.requested);
        tv.listener.onStateChanged(CastState.PAUSED);
        route.disconnect();
        tv.listener.onStateChanged(CastState.STOPPED);
        assertFalse(player.state().requested);
    }

    @Test public void rejectsLocalAndAuthenticatedItemsBeforeSendingAnything() {
        assertFalse(CastRoute.canShare(new PlaybackItem("1", "content://media/file")));
        assertFalse(CastRoute.canShare(new PlaybackItem("2", "https://guest@example.org/movie")));
        assertFalse(CastRoute.canShare(new PlaybackItem.Builder("3", URL).offlineOnly(true).build()));
        player.setMediaItem(new PlaybackItem.Builder("4", URL)
                .headers(Collections.singletonMap("Authorization", "fixture")).build());
        route.discover();
        assertThrows(IllegalArgumentException.class, () -> route.connect(provider.device, "movie"));
        assertNull(provider.callback);
        assertTrue(player.state().requested);
    }

    @Test public void staleActivityCannotUnregisterOrDisconnectNewController() {
        connect();
        Provider other = new Provider();
        other.immediate = true;
        try (PlaybackController second = create(new Local(), other)) {
            CastRoute next = second.capability(CastRoute.class);
            next.discover();
            next.connect(other.device, "other");
            assertNotNull(other.tv.media);
            player.close();
            assertEquals(0, provider.stops);
            assertEquals(0, tv.releases);
            tv.listener.onStateChanged(CastState.STOPPED);
            assertEquals(1, tv.releases);
            assertEquals(1, provider.stops);
            assertEquals(0, other.tv.stops);
            assertEquals(0, other.tv.releases);
            assertEquals(0, other.stops);
            assertSame(next, second.capability(CastRoute.class));
            assertSame(other.device, next.state().device);
            next.disconnect();
            other.tv.listener.onStateChanged(CastState.STOPPED);
            assertEquals(1, other.tv.releases);
            next.stopDiscovery();
            assertTrue(next.state().devices.isEmpty());
            assertEquals(1, other.stops);
        }
    }

    @Test public void canceledAndLateCallbacksCannotCastTheReplacementItem() {
        route.discover();
        route.connect(provider.device, "first");
        player.setMediaItem(new PlaybackItem("B", URL));
        provider.callback.onConnected(tv);
        assertNull(tv.media);
        assertEquals(1, tv.releases);
        assertNull(route.state().device);
        assertTrue(player.state().requested);
    }

    @Test public void oldReceiverCannotSeekOrResumeTheReplacementItem() {
        connect();
        SessionListener stale = tv.listener;
        stale.onPositionChanged(16000, 30000);
        player.setMediaItem(new PlaybackItem("B", URL));
        assertTrue(route.state().returning);
        stale.onStateChanged(CastState.STOPPED);
        stale.onError(new IllegalStateException());
        assertFalse(player.state().requested);
        assertNull(route.state().error);
        assertEquals(-1, engine.lastSeek);
    }

    @Test public void delayedDiscoveryReleaseAndReplacementPlayWaitForConfirmedSilence() {
        connect();
        route.stopDiscovery();
        assertEquals(0, provider.stops);
        player.setMediaItem(new PlaybackItem("B", URL));
        player.play();
        assertFalse(player.state().requested);
        assertEquals(1, tv.stops);
        tv.listener.onStateChanged(CastState.STOPPED);
        assertTrue(player.state().requested);
        assertEquals(1, provider.stops);
        assertFalse(route.state().discovering);
        assertEquals(-1, engine.lastSeek);
    }

    @Test public void failedStopAndSilenceCannotStartLocalPlayback() {
        connect();
        tv.listener.onStateChanged(CastState.PLAYING);
        route.disconnect();
        tv.listener.onError(new IllegalStateException("Stop rejected"));
        assertFalse(route.state().returning);
        assertNotNull(route.state().error);
        assertFalse(player.state().requested);
        route.disconnect();
        shadowOf(Looper.getMainLooper()).idleFor(Duration.ofSeconds(23));
        assertTrue(route.state().error instanceof TimeoutException);
        assertFalse(player.state().requested);
        route.detach();
        assertEquals(1, tv.releases);
        assertFalse(player.state().requested);
    }

    @Test public void connectionTimeoutPreservesLocalPlaybackAndRejectsLateReceiver() {
        route.discover();
        route.connect(provider.device, "movie");
        shadowOf(Looper.getMainLooper()).idleFor(Duration.ofSeconds(16));
        provider.callback.onConnected(tv);
        assertTrue(player.state().requested);
        assertTrue(route.state().error instanceof TimeoutException);
        assertEquals(1, tv.releases);
        assertNull(tv.media);
    }

    @Test public void loadRejectionRestoresOriginalPositionAndIntent() {
        connect();
        tv.listener.onError(new IllegalStateException("Rejected"));
        tv.listener.onStateChanged(CastState.ERROR);
        assertNotNull(route.state().error);
        assertNull(route.state().device);
        assertEquals(3000, player.getCurrentPosition());
        assertTrue(player.state().requested);
    }

    @Test public void liveTransfersNeverSeekEitherSide() {
        player.setMediaItem(new PlaybackItem.Builder("live", URL).live(true).build());
        connect();
        assertEquals(0, tv.media.getStartPositionMs());
        tv.listener.onStateChanged(CastState.PLAYING);
        tv.listener.onPositionChanged(9000, 30000);
        assertFalse(route.state().seekable);
        assertThrows(IllegalArgumentException.class, () -> route.seekTo(2000));
        route.disconnect();
        tv.listener.onStateChanged(CastState.STOPPED);
        assertEquals(-1, engine.lastSeek);
    }

    private static final class Provider implements CastProvider {
        final CastDevice device = new CastDevice("1", "TV", "example.org", 0, "test", null);
        final Remote tv = new Remote();
        ConnectCallback callback;
        int stops;
        boolean immediate;
        @Override public String getProtocol() { return "test"; }
        @Override public void startDiscovery(Context context, DiscoveryListener listener) {
            listener.onDeviceListChanged(Collections.singletonList(device));
        }
        @Override public void stopDiscovery() { stops++; }
        @Override public CastSession connect(CastDevice device, ConnectCallback callback) {
            this.callback = callback;
            if (immediate) callback.onConnected(tv);
            return tv;
        }
    }

    private static final class Remote implements CastSession {
        CastMediaInfo media;
        SessionListener listener;
        boolean requested;
        int releases, stops;
        long seek;
        float volume;
        @Override public void setMediaItem(CastMediaInfo media) { setMediaItem(media, true); }

        @Override public void setMediaItem(CastMediaInfo item, boolean play) {
            media = item;
            requested = play;
        }
        @Override public void play() { requested = true; }
        @Override public void pause() { requested = false; }
        @Override public void stop() { stops++; }
        @Override public void seekTo(long ms) { seek = ms; }
        @Override public void setVolume(float value) { volume = value; }
        @Override public void addListener(SessionListener value) { listener = value; }
        @Override public void removeListener(SessionListener value) { if (listener == value) listener = null; }
        @Override public void release() { releases++; }
        @Override public CastState getState() { return CastState.IDLE; }
        @Override public long getPositionMs() { return 0; }
        @Override public long getDurationMs() { return 0; }
    }

    private static final class Local implements PlaybackEngine {
        Listener listener;
        long lastSeek = -1;
        @Override public void setListener(Listener value) { listener = value; }
        @Override public void select(PlaybackItem item, int index, boolean play) { listener.onReady(item); }
        @Override public void stop() {}
        @Override public void release() {}
        @Override public void setVolume(float left, float right) {}
        @Override public void setSurface(Surface value) {}
        @Override public void setPlayWhenReady(boolean play) {}
        @Override public void setMuted(boolean muted) {}
        @Override public void setSpeed(float speed) {}
        @Override public void seekTo(long positionMs) { lastSeek = positionMs; }
        @Override public long getCurrentPosition() { return lastSeek < 0 ? 3000 : lastSeek; }
        @Override public long getDuration() { return 30000; }
        @Override public boolean isPlaying() { return false; }
    }
}
