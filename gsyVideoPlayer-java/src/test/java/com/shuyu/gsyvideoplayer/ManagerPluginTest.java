package com.shuyu.gsyvideoplayer;

import android.content.Context;
import android.graphics.SurfaceTexture;
import android.os.Looper;
import android.os.Message;
import android.view.Surface;

import com.shuyu.gsyvideoplayer.cache.ICacheManager;
import com.shuyu.gsyvideoplayer.model.GSYModel;
import com.shuyu.gsyvideoplayer.model.VideoOptionModel;
import com.shuyu.gsyvideoplayer.player.BasePlayerManager;
import com.shuyu.gsyvideoplayer.player.IPlayerManager;

import org.junit.After;
import org.junit.Before;
import org.junit.Test;
import org.junit.runner.RunWith;
import org.robolectric.RobolectricTestRunner;
import org.robolectric.annotation.Config;

import java.io.BufferedInputStream;
import java.io.ByteArrayInputStream;
import java.lang.reflect.Proxy;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.concurrent.TimeUnit;
import java.util.function.BooleanSupplier;

import tv.danmaku.ijk.media.player.IMediaPlayer;

import static org.junit.Assert.*;
import static org.robolectric.Shadows.shadowOf;

/** 17.0.0. A custom published IPlayerManager must work without an SDK-specific factory. */
@RunWith(RobolectricTestRunner.class)
@Config(sdk = 33, manifest = Config.NONE)
public class ManagerPluginTest {
    private final ManagerSessionTest.Manager manager = new ManagerSessionTest.Manager();
    private final ManagerSessionTest.ViewEvents events = new ManagerSessionTest.ViewEvents();
    private final SurfaceTexture texture = new SurfaceTexture(0);
    private final Surface surface = new Surface(texture);

    public static final class Plugin implements IPlayerManager {
        final Map<String, Object> callbacks = new HashMap<>();
        final IMediaPlayer raw = (IMediaPlayer) Proxy.newProxyInstance(IMediaPlayer.class.getClassLoader(),
            new Class<?>[]{IMediaPlayer.class}, (self, method, args) -> {
                String name = method.getName();
                if (name.startsWith("setOn")) {
                    callbacks.put(name, args[0]);
                    return null;
                }
                switch (name) {
                    case "prepareAsync":
                        ((IMediaPlayer.OnPreparedListener) callbacks.get("setOnPreparedListener"))
                            .onPrepared((IMediaPlayer) self);
                        return null;
                    case "getVideoWidth": return 720;
                    case "getVideoHeight": return 480;
                    case "toString": return "TestPlugin";
                    default: throw new AssertionError(name);
                }
            });
        GSYModel model;
        Surface target;
        int releases;
        boolean failRelease, soundTouch, runningSpeed;
        int speedCalls;
        float rate;
        long position;
        boolean playing;
        @Override public Looper requiredLooper() { return Looper.getMainLooper(); }
        @Override public IMediaPlayer getMediaPlayer() { return raw; }
        @Override public void initVideoPlayer(Context app, Message message, List<VideoOptionModel> options,
                                               ICacheManager cache) {
            assertSame(requiredLooper(), Looper.myLooper());
            model = (GSYModel) message.obj;
        }
        @Override public void showDisplay(Message message) { target = (Surface) message.obj; }
        @Override public void releaseSurface() { target = null; }
        @Override public void release() {
            releases++;
            if (failRelease) throw new IllegalStateException("release refused");
        }
        @Override public void setNeedMute(boolean value) {}
        @Override public void setVolume(float left, float right) {}
        @Override public int getBufferedPercentage() { return 12; }
        @Override public long getNetSpeed() { return 16000; }
        @Override public void setSpeedPlaying(float speed, boolean soundTouch) {
            runningSpeed = true;
            this.soundTouch = soundTouch;
            speedCalls++;
            rate = speed;
        }
        @Override public boolean isSurfaceSupportLockCanvas() { return true; }
        @Override public void setSpeed(float speed, boolean soundTouch) {
            runningSpeed = false;
            this.soundTouch = soundTouch;
            speedCalls++;
            rate = speed;
        }
        @Override public void start() { playing = true; }
        @Override public void stop() { playing = false; }
        @Override public void pause() { playing = false; }
        @Override public int getVideoWidth() { return 720; }
        @Override public int getVideoHeight() { return 480; }
        @Override public boolean isPlaying() { return playing; }
        @Override public void seekTo(long time) {
            position = time;
            ((IMediaPlayer.OnSeekCompleteListener) callbacks.get("setOnSeekCompleteListener")).onSeekComplete(raw);
        }
        @Override public long getCurrentPosition() { return position; }
        @Override public long getDuration() { return 60000; }
        @Override public int getVideoSarNum() { return 8; }
        @Override public int getVideoSarDen() { return 9; }
        void buffered(int value) {
            ((IMediaPlayer.OnBufferingUpdateListener) callbacks.get("setOnBufferingUpdateListener"))
                .onBufferingUpdate(raw, value);
        }
        void fail(int what, int extra) {
            ((IMediaPlayer.OnErrorListener) callbacks.get("setOnErrorListener")).onError(raw, what, extra);
        }
    }

    public static final class Mixer extends BasePlayerManager.WithVolume {
        private final Plugin driver = new Plugin();
        final java.util.ArrayList<float[]> outputs = new java.util.ArrayList<>();
        private boolean initialized;

        @Override public Looper requiredLooper() { return Looper.getMainLooper(); }
        @Override public IMediaPlayer getMediaPlayer() { return initialized ? driver.raw : null; }
        @Override public void initVideoPlayer(Context app, Message message, List<VideoOptionModel> options,
                                             ICacheManager cache) {
            driver.initVideoPlayer(app, message, options, cache);
            initialized = true;
            initSuccess(driver.model);
        }
        @Override protected void writePlayerVolume(float left, float right) {
            outputs.add(new float[]{left, right});
        }
        @Override public void showDisplay(Message message) { driver.showDisplay(message); }
        @Override public void releaseSurface() { driver.releaseSurface(); }
        @Override public void release() { driver.release(); }
        @Override public int getBufferedPercentage() { return driver.getBufferedPercentage(); }
        @Override public long getNetSpeed() { return driver.getNetSpeed(); }
        @Override public void setSpeedPlaying(float speed, boolean touch) { driver.setSpeedPlaying(speed, touch); }
        @Override public boolean isSurfaceSupportLockCanvas() { return true; }
        @Override public void setSpeed(float speed, boolean touch) { driver.setSpeed(speed, touch); }
        @Override public void start() { driver.start(); }
        @Override public void stop() { driver.stop(); }
        @Override public void pause() { driver.pause(); }
        @Override public int getVideoWidth() { return driver.getVideoWidth(); }
        @Override public int getVideoHeight() { return driver.getVideoHeight(); }
        @Override public boolean isPlaying() { return driver.isPlaying(); }
        @Override public void seekTo(long time) { driver.seekTo(time); }
        @Override public long getCurrentPosition() { return driver.getCurrentPosition(); }
        @Override public long getDuration() { return driver.getDuration(); }
        @Override public int getVideoSarNum() { return driver.getVideoSarNum(); }
        @Override public int getVideoSarDen() { return driver.getVideoSarDen(); }

        void assertOutput(float left, float right) {
            idle();
            assertArrayEquals(new float[]{left, right}, outputs.get(outputs.size() - 1), .00001f);
        }
    }

    @Test public void initializationVolumeSurvivesStartDuckMuteAndControllerVolumeChanges() throws Exception {
        manager.setPlaybackFactories(Mixer.class, null);
        manager.setPlayerInitSuccessListener((player, model) -> manager.getPlayer().setVolume(.4f, .6f));
        manager.open(ManagerSessionTest.FIRST);
        await(manager::isPlaying);
        Mixer mixer = (Mixer) manager.getPlayer();
        mixer.assertOutput(.4f, .6f);
        assertEquals(1, mixer.outputs.size());
        assertTrue(manager.canDuckAudio());
        manager.setAudioDucked(true);
        mixer.assertOutput(.08f, .12f);
        manager.setSessionMuted(true);
        mixer.assertOutput(0f, 0f);
        mixer.setVolume(.5f, .25f);
        mixer.assertOutput(0f, 0f);
        manager.getController().setVolume(.6f, .8f);
        manager.setAudioDucked(false);
        mixer.assertOutput(0f, 0f);
        manager.setSessionMuted(false);
        mixer.assertOutput(.3f, .2f);
    }

    @Test public void mutedInitializationAndHandoffKeepIndependentTargets() throws Exception {
        manager.setPlaybackFactories(Mixer.class, null);
        manager.setNeedMute(true);
        manager.setPlayerInitSuccessListener((player, model) ->
            ((Mixer) manager.getPlayer()).onPlayerVolume(player, .05f, .2f));
        manager.open(ManagerSessionTest.FIRST);
        await(manager::isPlaying);
        Mixer old = (Mixer) manager.getPlayer();
        assertFalse(manager.canDuckAudio());
        old.assertOutput(0f, 0f);
        for (float[] output : old.outputs) assertArrayEquals(new float[]{0f, 0f}, output, 0f);
        ManagerSessionTest.Manager candidate = new ManagerSessionTest.Manager();
        try {
            candidate.setPlaybackFactories(Mixer.class, null);
            candidate.setDisplay(surface);
            candidate.setSessionMuted(true);
            candidate.open(ManagerSessionTest.SECOND);
            await(candidate::isPlaying);
            Mixer next = (Mixer) candidate.getPlayer();
            next.assertOutput(0f, 0f);
            manager.setNeedMute(false);
            manager.setAudioDucked(true);
            old.assertOutput(.01f, .04f);
            candidate.inheritAudioPolicy(manager);
            assertFalse(candidate.isNeedMute());
            next.assertOutput(.01f, .04f);
            assertEquals(2, next.outputs.size());
            manager.releaseMediaPlayer();
            idle();
            old.setVolume(.9f, .9f);
            candidate.setAudioDucked(false);
            next.assertOutput(.05f, .2f);
        } finally {
            candidate.releaseMediaPlayer();
            idle();
        }
    }

    @Before public void before() {
        manager.setPlaybackFactories(Plugin.class, null);
        manager.setListener(events);
        manager.setDisplay(surface);
    }

    @After public void after() {
        manager.releaseMediaPlayer();
        idle();
        surface.release();
        texture.release();
    }

    private static void idle() { shadowOf(Looper.getMainLooper()).idle(); }

    private void await(BooleanSupplier condition) throws Exception {
        long deadline = System.nanoTime() + TimeUnit.SECONDS.toNanos(5);
        do {
            idle();
            if (condition.getAsBoolean()) return;
            Thread.sleep(2);
        } while (System.nanoTime() < deadline);
        fail("Timed out, current events " + events.calls);
    }

    @Test public void explicitCallbacksAreOrderedAndRestrictedToLiveDriver() throws Exception {
        assertTrue(manager.usesControllerCallbacks());
        assertFalse(manager.executePlayerCommand(player -> fail("command without a driver")));
        manager.open(ManagerSessionTest.FIRST);
        await(() -> manager.isPlaying() && events.calls.contains("prepared"));
        Plugin plugin = (Plugin)manager.getPlayer();
        IMediaPlayer raw = plugin.getMediaPlayer();
        List<IPlayerManager> drivers = new java.util.ArrayList<>();
        GSYVideoBaseManager.PlayerCommand record = drivers::add;
        assertTrue(manager.executePlayerCommand(driver -> {
            assertSame(Looper.getMainLooper(), Looper.myLooper());
            record.apply(driver);
        }));
        await(() -> !drivers.isEmpty());
        assertSame(plugin, drivers.get(0));
        events.calls.clear();
        manager.onPrepared(raw);
        manager.onBufferingUpdate(raw, 52);
        assertTrue(manager.onInfo(raw, 200, 7));
        manager.onVideoSizeChanged(raw, 640, 360, 1, 1);
        manager.onSeekComplete(raw);
        assertTrue(manager.onError(raw, 200, 443));
        manager.onCompletion(raw);
        idle();
        assertEquals(java.util.Arrays.asList("prepared", "buffer 52", "info 200", "size", "seek",
                "error 200/443", "ended"), events.calls);
        assertEquals(640, manager.getVideoWidth());
        assertEquals(360, manager.getVideoHeight());
        manager.open(ManagerSessionTest.SECOND);
        await(() -> manager.getPlayer() != plugin && manager.isPlaying());
        manager.onError(raw, 99, 44);
        manager.onVideoSizeChanged(raw, 1, 2, 1, 1);
        idle();
        assertFalse(events.calls.contains("error 99/44"));
        assertEquals(720, manager.getVideoWidth());
    }

    @Test public void callbacksMetricsTransportAndVendorErrorsUseTheSelectedPlugin() throws Exception {
        manager.open(ManagerSessionTest.FIRST);
        await(() -> manager.isPlaying() && events.calls.contains("prepared"));
        Plugin plugin = (Plugin) manager.getPlayer();
        assertSame(surface, plugin.target);
        assertEquals(ManagerSessionTest.FIRST, plugin.model.getUrl());
        assertEquals(720, manager.getVideoWidth());
        assertEquals(480, manager.getVideoHeight());
        assertEquals(8, manager.getVideoSarNum());
        assertEquals(9, manager.getVideoSarDen());
        assertEquals(16000, manager.getNetSpeed());
        assertEquals(12, manager.getBufferedPercentage());
        plugin.buffered(52);
        idle();
        assertTrue(events.calls.contains("buffer 52"));
        manager.pause();
        idle();
        assertFalse(plugin.playing);
        manager.seekTo(1745);
        idle();
        assertEquals(1745, manager.getCurrentPosition());
        assertTrue(events.calls.contains("seek"));
        manager.start();
        idle();
        assertTrue(plugin.playing);
        plugin.fail(200, 443);
        idle();
        assertTrue(events.calls.contains("error 200/443"));
        manager.releaseMediaPlayer();
        idle();
        assertEquals(1, plugin.releases);
        int before = events.calls.size();
        plugin.fail(222, 999);
        plugin.buffered(99);
        idle();
        assertEquals(before, events.calls.size());
    }

    @Test public void callerProvidedStreamKeepsItsIdentityOptionsAndProgress() throws Exception {
        try (BufferedInputStream input = new BufferedInputStream(new ByteArrayInputStream(new byte[]{1, 2}))) {
            Map<String, String> headers = new HashMap<>();
            headers.put("X-Profile", "a");
            manager.prepare(input, headers, false, 1.5f, false, null, "mp4");
            headers.put("X-Profile", "b");
            await(() -> events.calls.contains("prepared"));
            Plugin plugin = (Plugin) manager.getPlayer();
            assertSame(input, plugin.model.getVideoBufferedInputStream());
            assertEquals("a", plugin.model.getMapHeadData().get("X-Profile"));
            assertEquals("mp4", plugin.model.getOverrideExtension());
            assertEquals(1.5f, plugin.model.getSpeed(), 0f);
            plugin.buffered(62);
            idle();
            assertTrue(events.calls.toString(), events.calls.contains("buffer 62"));
            manager.releaseMediaPlayer();
            idle();
            assertEquals(1, plugin.releases);
        }
    }

    @Test public void sameUrlReselectionRejectsLateOriginalCallbacks() throws Exception {
        manager.open(ManagerSessionTest.FIRST);
        await(() -> events.calls.contains("prepared"));
        Plugin first = (Plugin) manager.getPlayer();
        events.calls.clear();
        manager.open(ManagerSessionTest.FIRST);
        await(() -> events.calls.contains("prepared"));
        Plugin second = (Plugin) manager.getPlayer();
        assertNotSame(first, second);
        assertEquals(1, first.releases);
        int before = events.calls.size();
        first.buffered(99);
        first.fail(123, 456);
        idle();
        assertEquals(before, events.calls.size());
        second.buffered(33);
        idle();
        assertTrue(events.calls.contains("buffer 33"));
    }

    @Test public void commandsRunOnDriverLooperAndStaleCommandsAreDiscarded() throws Exception {
        android.os.HandlerThread host = new android.os.HandlerThread("GSY test host");
        host.start();
        try {
            manager.setLooper(host.getLooper());
            manager.open(ManagerSessionTest.FIRST);
            await(() -> events.calls.contains("prepared"));
            Plugin driver = (Plugin) manager.getCurPlayerManager();
            assertSame(driver, manager.getPlayer());
            assertSame(driver, manager.currentPlayerOnOwner());
            List<Object> observed = new java.util.ArrayList<>();
            assertTrue(manager.executePlayerCommand(p -> {
                observed.add(p);
                observed.add(Looper.myLooper());
            }));
            idle();
            assertEquals(java.util.Arrays.asList(driver, driver.requiredLooper()), observed);
            assertTrue(manager.executePlayerCommand(observed::add));
            manager.releaseMediaPlayer();
            idle();
            assertEquals(2, observed.size());
            assertFalse(manager.executePlayerCommand(observed::add));
        } finally { host.quitSafely(); }
    }

    @Test public void releaseResultFollowsNativeDisposalAndReportsFailures() throws Exception {
        for (boolean fail : new boolean[] {false, true}) {
            events.calls.clear();
            manager.open(ManagerSessionTest.FIRST);
            await(() -> events.calls.contains("prepared"));
            Plugin driver = (Plugin) manager.getPlayer();
            driver.failRelease = fail;
            List<Boolean> observed = new java.util.ArrayList<>();
            manager.releaseMediaPlayer(ok -> {
                assertEquals(1, driver.releases);
                assertSame(Looper.getMainLooper(), Looper.myLooper());
                observed.add(ok);
            });
            assertTrue(observed.isEmpty());
            await(() -> !observed.isEmpty());
            assertEquals(java.util.Collections.singletonList(!fail), observed);
        }
    }

    @Test public void rotationInfoAndBothSpeedModesReachTheActualPlugin() throws Exception {
        manager.open(ManagerSessionTest.FIRST);
        await(() -> events.calls.contains("prepared"));
        Plugin driver = (Plugin) manager.getPlayer();
        IMediaPlayer.OnInfoListener info = (IMediaPlayer.OnInfoListener) driver.callbacks.get("setOnInfoListener");
        assertTrue(info.onInfo(driver.raw, IMediaPlayer.MEDIA_INFO_VIDEO_ROTATION_CHANGED, 90));
        idle();
        assertTrue(events.calls.contains("info " + IMediaPlayer.MEDIA_INFO_VIDEO_ROTATION_CHANGED));
        manager.setSpeed(1.5f, false);
        idle();
        assertFalse(driver.runningSpeed);
        assertFalse(driver.soundTouch);
        assertEquals(1.5f, driver.rate, 0);
        manager.setSpeedPlaying(2, true);
        idle();
        assertTrue(driver.runningSpeed);
        assertTrue(driver.soundTouch);
        assertEquals(2, driver.rate, 0);
        manager.setSpeedPlaying(2, false);
        idle();
        assertTrue(driver.runningSpeed);
        assertFalse(driver.soundTouch);
        assertEquals(2, driver.rate, 0);
    }

    @Test public void automaticReadyPreservesEngineAndSameRateExplicitSwitchStillWorks() throws Exception {
        manager.open(ManagerSessionTest.FIRST);
        await(manager::isPlaying);
        Plugin driver = (Plugin) manager.getPlayer();
        assertEquals(0, driver.speedCalls);
        assertNull(driver.model.getSoundTouch());
        manager.getController().setSpeed(1.75f);
        idle();
        assertEquals(1.75f, driver.rate, 0f);
        manager.getController().setSpeed(1f);
        idle();
        assertEquals(1f, driver.rate, 0f);
        assertEquals(2, driver.speedCalls);
        manager.setSpeedPlaying(1f, true);
        idle();
        assertTrue(driver.soundTouch);
        assertEquals(3, driver.speedCalls);
        manager.setSpeed(1f, false);
        idle();
        assertFalse(driver.soundTouch);
        assertEquals(4, driver.speedCalls);
    }

    @Test public void mainLooperDriverDetachesBeforeTextureDestructionReturns() throws Exception {
        manager.open(ManagerSessionTest.FIRST);
        await(() -> manager.isPlaying() && events.calls.contains("prepared"));
        Plugin driver = (Plugin) manager.getPlayer();
        assertSame(surface, driver.target);
        manager.releaseSurface(surface);
        assertNull("Destroying the texture must not leave a decoder writing to it", driver.target);
        manager.setDisplay(surface);
        assertSame(surface, driver.target);
    }
}
