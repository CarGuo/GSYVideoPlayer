package com.shuyu.gsyvideoplayer;

import android.content.Context;
import android.graphics.SurfaceTexture;
import android.os.Looper;
import android.view.Surface;
import com.shuyu.gsyvideoplayer.cache.ICacheManager;
import com.shuyu.gsyvideoplayer.video.base.GSYVideoViewBridge;
import java.io.BufferedInputStream;
import java.io.ByteArrayInputStream;
import java.io.File;
import java.util.Collections;
import java.util.Map;
import java.util.concurrent.TimeUnit;

import org.junit.After;
import org.junit.Before;
import org.junit.Test;
import org.junit.runner.RunWith;
import org.robolectric.RobolectricTestRunner;
import org.robolectric.RuntimeEnvironment;
import org.robolectric.annotation.Config;
import tv.danmaku.ijk.media.player.IMediaPlayer;

import static org.junit.Assert.*;
import static org.robolectric.Shadows.shadowOf;

/** 17.0.0. Use the v15/16 interface descriptors rather than binding to the concrete manager. */
@RunWith(RobolectricTestRunner.class)
@Config(sdk = 33, manifest = Config.NONE)
public class LegacyViewBridgeTest {
    private static final String URL = "https://example.org/one.mp4";
    private final Context app = RuntimeEnvironment.getApplication();
    private final File directory = app.getCacheDir();
    private final SurfaceTexture texture = new SurfaceTexture(0);
    private final Surface output = new Surface(texture);
    private final ManagerSessionTest.ViewEvents events = new ManagerSessionTest.ViewEvents();
    private final Cache cache = new Cache();
    private final GSYVideoBaseManager owner = new GSYVideoBaseManager() {
        @Override protected ICacheManager getCacheManager() { return cache; }
    };
    private final GSYVideoViewBridge bridge = owner;

    private static final class Cache implements ICacheManager {
        String saved = URL;
        File cleared;
        int releases;
        @Override public void doCacheLogic(Context context, IMediaPlayer player, String url,
                                            Map<String, String> headers, File path) {
            throw new AssertionError("The test driver does not open network sources");
        }
        @Override public boolean cachePreview(Context context, File dir, String url) {
            return url.equals(saved);
        }
        @Override public void clearCache(Context context, File dir, String url) {
            if (url.equals(saved)) {
                saved = null;
                cleared = dir;
            }
        }
        @Override public void release() { releases++; }
        @Override public boolean hadCached() { return saved != null; }
        @Override public void setCacheAvailableListener(ICacheAvailableListener listener) {}
    }

    @Before public void create() {
        owner.init();
        owner.initContext(app);
        owner.setPlaybackFactories(ManagerPluginTest.Plugin.class, null);
        bridge.setListener(events);
        bridge.setDisplay(output);
    }

    @After public void close() {
        bridge.releaseMediaPlayer();
        idle();
        output.release();
        texture.release();
    }

    private static void idle() { shadowOf(Looper.getMainLooper()).idle(); }

    private ManagerPluginTest.Plugin prepared() throws Exception {
        long end = System.nanoTime() + TimeUnit.SECONDS.toNanos(5);
        while (System.nanoTime() < end) {
            idle();
            if (bridge.isPlaying()) return (ManagerPluginTest.Plugin) bridge.getPlayer();
            Thread.sleep(2);
        }
        throw new AssertionError("Bridge failed to start " + events.calls);
    }

    @Test public void windowCallbacksPlaybackAndMeasurementsBelongToTheCurrentDriver() throws Exception {
        ManagerSessionTest.ViewEvents last = new ManagerSessionTest.ViewEvents();
        bridge.setLastListener(last);
        bridge.setPlayTag("list");
        bridge.setPlayPosition(8);
        bridge.setLastState(3);
        assertSame(events, bridge.listener());
        assertSame(last, bridge.lastListener());
        assertEquals("list", bridge.getPlayTag());
        assertEquals(8, bridge.getPlayPosition());
        assertEquals(3, bridge.getLastState());
        bridge.setCurrentVideoWidth(1920);
        bridge.setCurrentVideoHeight(1080);
        assertEquals(1920, bridge.getCurrentVideoWidth());
        assertEquals(1080, bridge.getCurrentVideoHeight());
        bridge.prepare(URL, null, false, 1f, false, null);
        ManagerPluginTest.Plugin plugin = prepared();
        assertEquals(URL, plugin.model.getUrl());
        assertSame(output, plugin.target);
        assertTrue(events.calls.contains("prepared"));
        assertTrue(last.calls.isEmpty());
        assertEquals(720, bridge.getVideoWidth());
        assertEquals(480, bridge.getVideoHeight());
        assertEquals(8, bridge.getVideoSarNum());
        assertEquals(9, bridge.getVideoSarDen());
        assertEquals(IMediaPlayer.MEDIA_INFO_VIDEO_ROTATION_CHANGED, bridge.getRotateInfoFlag());
        assertEquals(12, bridge.getBufferedPercentage());
        assertEquals(16000L, bridge.getNetSpeed());
        assertEquals(60000L, bridge.getDuration());
        assertTrue(bridge.isSurfaceSupportLockCanvas());
        bridge.pause();
        idle();
        assertFalse(plugin.playing);
        bridge.setSpeed(1.5f, false);
        idle();
        assertEquals(1.5f, plugin.rate, 0f);
        assertFalse(plugin.runningSpeed);
        assertFalse(plugin.soundTouch);
        bridge.seekTo(2500L);
        idle();
        assertEquals(2500L, bridge.getCurrentPosition());
        bridge.start();
        idle();
        assertTrue(plugin.playing);
        bridge.setSpeedPlaying(2f, true);
        idle();
        assertTrue(plugin.runningSpeed);
        assertTrue(plugin.soundTouch);
        assertEquals(2f, plugin.rate, 0f);
        bridge.releaseSurface(output);
        idle();
        assertNull(plugin.target);
        bridge.stop();
        idle();
        assertFalse(bridge.isPlaying());
        bridge.releaseMediaPlayer();
        idle();
        assertEquals(1, plugin.releases);
        assertNull(bridge.getPlayer());
        assertNull(owner.getController());
    }

    @Test public void urlHeadersAndTargetedClearUseTheSelectedCache() throws Exception {
        assertTrue(bridge.cachePreview(app, directory, URL));
        bridge.prepare(URL, Collections.singletonMap("X-Row","2"), true, 1f, true, directory, "mp4");
        ManagerPluginTest.Plugin plugin = prepared();
        assertEquals("2", plugin.model.getMapHeadData().get("X-Row"));
        assertEquals("mp4", plugin.model.getOverrideExtension());
        assertEquals(directory, plugin.model.getCachePath());
        assertTrue(bridge.isCacheFile());
        bridge.clearCache(app, directory, URL + ".other");
        assertTrue(bridge.cachePreview(app, directory, URL));
        bridge.clearCache(app, directory, URL);
        assertSame(directory, cache.cleared);
        assertFalse(bridge.cachePreview(app, directory, URL));
        assertFalse(bridge.isCacheFile());
        bridge.releaseMediaPlayer();
        idle();
        assertEquals(1, cache.releases);
    }

    @Test public void streamOverloadsPreserveTheCallerSourceAndResetFormatPerSelection() throws Exception {
        try (BufferedInputStream first = new BufferedInputStream(new ByteArrayInputStream(new byte[]{1}));
             BufferedInputStream next = new BufferedInputStream(new ByteArrayInputStream(new byte[]{2}))) {
            bridge.prepare(first, null, false, 1f, false, null, "mp4");
            ManagerPluginTest.Plugin original = prepared();
            assertSame(first, original.model.getVideoBufferedInputStream());
            assertEquals("mp4", original.model.getOverrideExtension());
            bridge.prepare(next, null, false, 1f, false, null);
            ManagerPluginTest.Plugin replacement = prepared();
            assertNotSame(original,replacement);
            assertEquals(1, original.releases);
            assertSame(next, replacement.model.getVideoBufferedInputStream());
            assertNull(replacement.model.getOverrideExtension());
        }
    }
}
