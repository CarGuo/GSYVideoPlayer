package com.shuyu.gsyvideoplayer.ijk;

import android.os.Looper;
import android.os.Bundle;
import java.io.File;
import java.util.Collections;
import static tv.danmaku.ijk.media.player.IjkMediaPlayer.OnNativeInvokeListener.*;
import com.shuyu.gsyvideoplayer.core.PlaybackEngine;
import com.shuyu.gsyvideoplayer.core.PlaybackItem;
import org.junit.Test;
import org.junit.runner.RunWith;
import org.robolectric.RobolectricTestRunner;
import org.robolectric.RuntimeEnvironment;
import org.robolectric.Shadows;
import org.robolectric.annotation.Config;
import org.robolectric.annotation.Implementation;
import org.robolectric.annotation.Implements;
import org.robolectric.annotation.RealObject;
import org.robolectric.util.ReflectionHelpers;
import java.lang.ref.WeakReference;
import java.util.concurrent.TimeUnit;
import java.util.function.BooleanSupplier;
import tv.danmaku.ijk.media.player.IjkLibLoader;
import tv.danmaku.ijk.media.player.IjkMediaPlayer;
import static org.junit.Assert.*;
import static org.robolectric.util.ReflectionHelpers.ClassParameter.from;

@RunWith(RobolectricTestRunner.class)
@Config(sdk = 33, instrumentedPackages = "tv.danmaku.ijk.media.player",
    shadows = IjkPlaybackEngineTest.Native.class)
public class IjkPlaybackEngineTest {
    // Own the real Java event queue. Substitute JNI only.
    @Implements(value = IjkMediaPlayer.class, isInAndroidSdk = false)
    public static class Native {
        static volatile Native active;
        @RealObject IjkMediaPlayer real;
        volatile long auto = 1, soundTouch, accurate;
        volatile boolean playing, released;
        volatile long tlsVerify;
        volatile String caFile, url;
        volatile float speed;
        @Implementation protected static void loadLibrariesOnce(IjkLibLoader loader) {}
        @Implementation protected void native_setup(Object weak) {
            ReflectionHelpers.setField(real, "mNativeMediaPlayer", 1L);
        }
        @Implementation protected void _setOption(int category, String name, long value) {
            if ("tls_verify".equals(name)) tlsVerify = value;
            if ("start-on-prepared".equals(name)) auto = value;
            if ("soundtouch".equals(name)) soundTouch = value;
            if ("enable-accurate-seek".equals(name)) accurate = value;
        }
        @Implementation protected void _setOption(int category, String name, String value) {
            if ("ca_file".equals(name)) caFile = value;
        }
        @Implementation protected void _setDataSource(String path, String[] keys, String[] values) { url = path; }
        @Implementation protected void _prepareAsync() { active = this; }
        @Implementation protected void _start() { playing = true; }
        @Implementation protected void _pause() { playing = false; }
        @Implementation protected void _release() { released = true; }
        @Implementation protected void setSpeed(float value) { speed = value; }
        @Implementation protected boolean isPlaying() { return playing; }
        @Implementation protected long getDuration() { return 5000; }

        void prepared() {
            if (auto != 0) playing = true;
            ReflectionHelpers.callStaticMethod(IjkMediaPlayer.class, "postEventFromNative",
                from(Object.class, new WeakReference<>(real)), from(int.class, 1), from(int.class, 0),
                from(int.class, 0), from(Object.class, null));
        }
    }

    private static void await(BooleanSupplier done) throws Exception {
        long limit = System.nanoTime() + TimeUnit.SECONDS.toNanos(8);
        do {
            Shadows.shadowOf(Looper.getMainLooper()).idle();
            if (done.getAsBoolean()) return;
            Thread.sleep(2);
        } while (System.nanoTime() < limit);
        fail("IJK event timeout");
    }

    @Test public void onlyOneRecoveryPerPlayerAndNoneForExplicitRanges() {
        Bundle args = new Bundle();
        IjkPlaybackEngine.HttpRecovery normal = new IjkPlaybackEngine.HttpRecovery(Collections.emptyMap());
        args.putInt(ARG_RETRY_COUNTER, 0);
        assertTrue(normal.onNativeInvoke(CTRL_WILL_HTTP_OPEN, args));
        args.putInt(ARG_RETRY_COUNTER, 1);
        assertTrue(normal.onNativeInvoke(CTRL_WILL_HTTP_OPEN, args));
        assertFalse(normal.onNativeInvoke(CTRL_WILL_HTTP_OPEN, args));
        IjkPlaybackEngine.HttpRecovery ranged =
            new IjkPlaybackEngine.HttpRecovery(Collections.singletonMap("rAnGe", "bytes=10-"));
        assertFalse(ranged.onNativeInvoke(CTRL_WILL_HTTP_OPEN, args));
    }

    @Test public void verifiedHttpsSendsOptionsAndOriginalUrlDirectlyToIJK() throws Exception {
        // The shadow only records option routing. It does not perform a TLS handshake.
        File pem = File.createTempFile("routing", ".pem");
        IjkPlaybackEngine engine = IjkPlaybackEngine.withVerifiedHttps(RuntimeEnvironment.getApplication(), pem);
        try {
            Native.active = null;
            String url = "https://example.invalid/clip.mp4";
            engine.select(new PlaybackItem.Builder("one", url).cache(true).build(), 0, false);
            await(() -> Native.active != null);
            assertEquals(1, Native.active.tlsVerify);
            assertEquals(pem.getAbsolutePath(), Native.active.caFile);
            assertEquals(url, Native.active.url);
        } finally {
            engine.release();
            pem.delete();
        }
    }

    @Test public void firstStartIsExplicitAndSpeedSurvivesDecoderReplacement() throws Exception {
        IjkPlaybackEngine engine = new IjkPlaybackEngine(RuntimeEnvironment.getApplication());
        engine.setListener(new PlaybackEngine.Listener() {
            @Override public void onError(PlaybackItem item, Throwable cause, boolean preload) {
                throw new AssertionError(cause);
            }
        });
        PlaybackItem item = new PlaybackItem("clip", "file:///movie.mp4");
        try {
            engine.setSpeed(1.5f);
            Native.active = null;
            for (int index = 0; index < 2; index++) {
                Native previous = Native.active;
                engine.select(item, index, false);
                await(() -> Native.active != previous);
                Native player = Native.active;
                if (previous != null) assertTrue(previous.released);
                assertEquals(0, player.auto);
                assertEquals(1, player.soundTouch);
                assertEquals(1, player.accurate);
                player.prepared();
                await(() -> engine.getDuration() == 5000);
                assertFalse(player.playing);
                assertEquals(1.5f, player.speed, 0);
                engine.setPlayWhenReady(true);
                await(engine::isPlaying);
            }
        } finally { engine.release(); }
        await(() -> Native.active.released);
    }
}
