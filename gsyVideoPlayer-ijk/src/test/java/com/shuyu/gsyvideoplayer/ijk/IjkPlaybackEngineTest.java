package com.shuyu.gsyvideoplayer.ijk;

import android.os.Looper;
import android.os.Bundle;
import java.io.File;
import java.util.Collections;
import static tv.danmaku.ijk.media.player.IjkMediaPlayer.OnNativeInvokeListener.*;
import com.shuyu.gsyvideoplayer.core.DecoderPreference;
import com.shuyu.gsyvideoplayer.player.GSYIjkMediaCodecSelector;
import com.shuyu.gsyvideoplayer.core.PlaybackEngine;
import com.shuyu.gsyvideoplayer.core.PlaybackController;
import com.shuyu.gsyvideoplayer.core.FeedEngineFactory;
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
        volatile int starts;
        volatile long tlsVerify, renderWait = -1, audioDisabled, seek = -1;
        volatile long mediaCodec = -1, autoFallback = -1;
        volatile int type = IjkMediaPlayer.FFP_PROPV_DECODER_AVCODEC, infoReads, typeReads;
        volatile String overlay, implementation = " h264";
        volatile android.view.Surface output;
        volatile String caFile, url;
        volatile float speed, outputFps;
        volatile float appliedSpeed;
        @Implementation protected float getVideoOutputFramesPerSecond() { return outputFps; }
        @Implementation protected static void loadLibrariesOnce(IjkLibLoader loader) {}
        @Implementation protected void native_setup(Object weak) {
            ReflectionHelpers.setField(real, "mNativeMediaPlayer", 1L);
        }
        @Implementation protected void _setOption(int category, String name, long value) {
            if ("tls_verify".equals(name)) tlsVerify = value;
            if ("mediacodec".equals(name)) mediaCodec = value;
            if ("mediacodec-auto-fallback".equals(name)) autoFallback = value;
            if ("render-wait-start".equals(name)) renderWait = value;
            if ("an".equals(name)) audioDisabled = value;
            if ("start-on-prepared".equals(name)) auto = value;
            if ("soundtouch".equals(name)) soundTouch = value;
            if ("enable-accurate-seek".equals(name)) accurate = value;
        }
        @Implementation protected void _setOption(int category, String name, String value) {
            if ("ca_file".equals(name)) caFile = value;
            if ("overlay-format".equals(name)) overlay = value;
        }
        @Implementation protected void _setDataSource(String path, String[] keys, String[] values) { url = path; }
        @Implementation protected void _prepareAsync() { active = this; }
        @Implementation protected void _setVideoSurface(android.view.Surface value) { output = value; }
        @Implementation protected void seekTo(long ms) {
            seek = ms;
            if (playing || renderWait == 1) event(4, 0, 0);
        }
        @Implementation protected int getVideoDecoder() {
            typeReads++;
            return type;
        }
        @Implementation protected tv.danmaku.ijk.media.player.MediaInfo getMediaInfo() {
            infoReads++;
            tv.danmaku.ijk.media.player.MediaInfo info = new tv.danmaku.ijk.media.player.MediaInfo();
            info.mVideoDecoder = type == IjkMediaPlayer.FFP_PROPV_DECODER_MEDIACODEC ? "MediaCodec" : "avcodec";
            info.mVideoDecoderImpl = implementation;
            return info;
        }
        @Implementation protected void _start() { starts++; playing = true; }
        @Implementation protected void _pause() { playing = false; }
        @Implementation protected void _release() { released = true; }
        @Implementation protected void setSpeed(float value) { speed = value; }
        @Implementation protected float getSpeed(float ignored) { return appliedSpeed; }
        @Implementation protected boolean isPlaying() { return playing; }
        @Implementation protected long getDuration() { return 5000; }

        void prepared() {
            if (auto != 0) playing = true;
            event(1, 0, 0);
        }

        void event(int event, int a, int b) {
            ReflectionHelpers.callStaticMethod(IjkMediaPlayer.class, "postEventFromNative",
                from(Object.class, new WeakReference<>(real)), from(int.class, event), from(int.class, a),
                from(int.class, b), from(Object.class, null));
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

    @Test public void hardwarePreferenceReportsTheRenderedDecoderAndDetectsFallbackWithoutPollingMetadata()
            throws Exception {
        IjkPlaybackEngine engine = IjkPlaybackEngine.withDecoderPreference(RuntimeEnvironment.getApplication(),
                DecoderPreference.PREFER_HARDWARE);
        try {
            Native.active = null;
            engine.select(new PlaybackItem("clip", "file:///movie.mp4"), 0, false);
            await(() -> Native.active != null);
            Native player = Native.active;
            assertEquals("fcc-_es2", player.overlay);
            assertTrue(ReflectionHelpers.getField(player.real, "mOnMediaCodecSelectListener")
                    instanceof GSYIjkMediaCodecSelector);
            assertEquals(1, player.mediaCodec);
            assertEquals(1, player.autoFallback);
            player.type = IjkMediaPlayer.FFP_PROPV_DECODER_MEDIACODEC;
            player.implementation = " c2.vendor.avc.decoder";
            player.prepared();
            // Both ready and the initial transport sync sample the paused decoder.
            await(() -> player.typeReads >= 2 && "MediaCodec/c2.vendor.avc.decoder".equals(engine.getVideoDecoderName()));
            int reads = player.typeReads;
            player.event(200, IjkMediaPlayer.MEDIA_INFO_AUDIO_SEEK_RENDERING_START, 0);
            await(() -> player.typeReads > reads);
            assertEquals(1, player.infoReads);
            player.implementation = " h264";
            player.type = IjkMediaPlayer.FFP_PROPV_DECODER_AVCODEC;
            player.event(200, IjkMediaPlayer.MEDIA_INFO_VIDEO_RENDERING_START, 0);
            await(() -> "avcodec/h264".equals(engine.getVideoDecoderName()));
            assertEquals(2, player.infoReads);
        } finally { engine.release(); }
    }

    @Test public void typeChangeRefreshesMetadataWhenNoRenderingEventIsDelivered() throws Exception {
        IjkPlaybackEngine engine = IjkPlaybackEngine.withDecoderPreference(RuntimeEnvironment.getApplication(),
                DecoderPreference.PREFER_HARDWARE);
        try {
            Native.active = null;
            engine.select(new PlaybackItem("clip", "file:///movie.mp4"), 0, false);
            await(() -> Native.active != null);
            Native player = Native.active;
            player.type = IjkMediaPlayer.FFP_PROPV_DECODER_MEDIACODEC;
            player.implementation = " c2.vendor.avc.decoder";
            player.prepared();
            await(() -> "MediaCodec/c2.vendor.avc.decoder".equals(engine.getVideoDecoderName()));
            player.implementation = " h264";
            player.type = IjkMediaPlayer.FFP_PROPV_DECODER_AVCODEC;
            player.event(200, IjkMediaPlayer.MEDIA_INFO_VIDEO_SEEK_RENDERING_START, 0);
            await(() -> "avcodec/h264".equals(engine.getVideoDecoderName()));
            assertEquals(2, player.infoReads);
        } finally { engine.release(); }
    }

    @Test public void softwarePreferenceUsesReleasableOutputAndNeverEnablesHardware() throws Exception {
        IjkPlaybackEngine engine = IjkPlaybackEngine.withDecoderPreference(RuntimeEnvironment.getApplication(),
                DecoderPreference.PREFER_SOFTWARE);
        try {
            Native.active = null;
            engine.select(new PlaybackItem("clip", "file:///movie.mp4"), 0, false);
            await(() -> Native.active != null);
            assertEquals("fcc-_es2", Native.active.overlay);
            assertEquals(0, Native.active.mediaCodec);
            assertEquals(0, Native.active.autoFallback);
        } finally { engine.release(); }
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

    @Test public void pausedSeekWithLateOutputCompletesAndReportsDisplayPixelsOnce() throws Exception {
        android.graphics.SurfaceTexture texture = new android.graphics.SurfaceTexture(0);
        android.view.Surface surface = new android.view.Surface(texture);
        IjkPlaybackEngine engine = new IjkPlaybackEngine(RuntimeEnvironment.getApplication());
        boolean[] sought = {false};
        int[] frames = {0};
        int[] width = {0};
        engine.setListener(new PlaybackEngine.Listener() {
            @Override public void onFirstFrame(PlaybackItem item) { frames[0]++; }
            @Override public void onSeekComplete(PlaybackItem item) { sought[0] = true; }
            @Override public void onVideoSizeChanged(PlaybackItem item, int w, int h) { width[0] = w; }
            @Override public void onError(PlaybackItem item, Throwable cause, boolean preload) {
                throw new AssertionError(cause);
            }
        });
        PlaybackItem clip = new PlaybackItem("clip", "file:///movie.mp4");
        try {
            Native.active = null;
            engine.select(clip, 0, false);
            await(() -> Native.active != null);
            Native nativePlayer = Native.active;
            assertEquals(1, nativePlayer.renderWait);
            assertEquals(0, nativePlayer.audioDisabled);
            engine.setSurface(surface);
            await(() -> nativePlayer.output == surface);
            engine.seekTo(2200);
            nativePlayer.prepared();
            nativePlayer.event(5, 720, 480);
            nativePlayer.event(10001, 8, 9);
            await(() -> sought[0] && width[0] == 640);
            assertEquals(2200, nativePlayer.seek);
            assertFalse(nativePlayer.playing);
            assertEquals(1, engine.getVideoSarNum());
            assertEquals(1, engine.getVideoSarDen());
            assertEquals("avcodec/h264", engine.getVideoDecoderName());
            engine.stop();
            assertEquals("", engine.getVideoDecoderName());
            engine.setSurface(null);
            engine.selectStandby(clip, 1);
            await(() -> Native.active != nativePlayer);
            Native standby = Native.active;
            assertEquals(1, standby.renderWait);
            assertEquals(0, standby.auto);
            standby.prepared();
            await(() -> engine.getDuration() == 5000);
            assertFalse(standby.playing);
            int reads = standby.infoReads;
            standby.event(200, IjkMediaPlayer.MEDIA_INFO_VIDEO_RENDERING_START, 0);
            await(() -> standby.infoReads > reads);
            sought[0] = false;
            engine.setSurface(surface);
            engine.seekTo(3100);
            await(() -> sought[0]);
            assertEquals(3100, standby.seek);
            assertFalse(standby.playing);
            assertEquals(0, frames[0]);
            standby.outputFps = 24f;
            engine.setPlayWhenReady(true);
            await(() -> frames[0] == 1);
        } finally {
            engine.release();
            await(() -> Native.active == null || Native.active.released);
            surface.release();
            texture.release();
        }
    }

    @Test public void videoOnlyOpensWithoutAnAudioStreamEvenWhenUnmuted() throws Exception {
        IjkPlaybackEngine engine = IjkPlaybackEngine.videoOnly(RuntimeEnvironment.getApplication());
        try {
            Native.active = null;
            engine.setMuted(false);
            engine.select(new PlaybackItem("clip", "file:///movie.mp4"), 0, false);
            await(() -> Native.active != null);
            assertEquals(1, Native.active.audioDisabled);
        } finally { engine.release(); }
    }

    @Test public void nativeFailureRetainsBothDiagnosticCodes() throws Exception {
        IjkPlaybackEngine engine = new IjkPlaybackEngine(RuntimeEnvironment.getApplication());
        try (PlaybackController controller = new PlaybackController(engine)) {
            Native.active = null;
            controller.setMediaItem(new PlaybackItem("clip", "file:///movie.mp4"));
            await(() -> Native.active != null);
            Native.active.event(100, -10000, -1010);
            await(() -> controller.state().error != null);
            assertEquals(-10000, controller.getPlaybackSnapshot().errorWhat);
            assertEquals(-1010, controller.getPlaybackSnapshot().errorExtra);
        }
    }

    @Test public void promotedStandbySeeksWhilePausedWithoutStartingOrReopening() throws Exception {
        android.graphics.SurfaceTexture texture = new android.graphics.SurfaceTexture(0);
        android.view.Surface output = new android.view.Surface(texture);
        PlaybackEngine feed = new FeedEngineFactory(IjkPlaybackEngine::new)
            .create(RuntimeEnvironment.getApplication());
        PlaybackItem first = new PlaybackItem("first", "file:///first.mp4");
        PlaybackItem second = new PlaybackItem("second", "file:///second.mp4");
        try (PlaybackController controller = new PlaybackController(feed, java.util.Arrays.asList(first, second))) {
            Native.active = null;
            controller.setPreloadDurationMs(1200);
            controller.setSurface(output);
            controller.setForeground(true);
            controller.play();
            await(() -> Native.active != null);
            Native playing = Native.active;
            playing.prepared();
            await(() -> playing.playing);
            playing.event(200, IjkMediaPlayer.MEDIA_INFO_VIDEO_RENDERING_START, 0);
            await(() -> Native.active != playing);
            Native standby = Native.active;
            assertNull(standby.output);
            standby.prepared();
            await(() -> controller.state().preloaded);
            controller.select(1);
            controller.pause();
            controller.seekTo(1750);
            await(() -> controller.state().ready && !controller.state().seeking);
            assertSame(standby, Native.active);
            assertEquals(1750, standby.seek);
            assertEquals(0, standby.starts);
            assertSame(output, standby.output);
            assertTrue(controller.state().warmSelection);
            assertNull(controller.state().seekError);
            controller.detachSurface(output);
            assertNull(standby.output);
        } finally {
            output.release();
            texture.release();
        }
    }

    @Test public void outputRateFollowsPlayedAudioAndDoesNotLeakIntoNextSelection() throws Exception {
        IjkPlaybackEngine engine = new IjkPlaybackEngine(RuntimeEnvironment.getApplication());
        try {
            Native.active = null;
            engine.select(new PlaybackItem("first", "file:///first.mp4"), 0, false);
            await(() -> Native.active != null);
            Native player = Native.active;
            assertTrue(Float.isNaN(engine.getAppliedPlaybackSpeed()));
            player.appliedSpeed = 1f;
            player.prepared();
            engine.setPlayWhenReady(true);
            await(() -> engine.isPlaying() && engine.getAppliedPlaybackSpeed() == 1f);
            engine.setSpeed(2f);
            await(() -> player.speed == 2f);
            assertEquals(1f, engine.getAppliedPlaybackSpeed(), 0f);
            player.appliedSpeed = 2f;
            // Advance Robolectric's clock past the decoder's 200 ms metrics tick.
            Shadows.shadowOf(Looper.getMainLooper()).idleFor(250, TimeUnit.MILLISECONDS);
            await(() -> engine.getAppliedPlaybackSpeed() == 2f);
            engine.setSpeed(1f);
            await(() -> player.speed == 1f);
            assertEquals(2f, engine.getAppliedPlaybackSpeed(), 0f);
            player.appliedSpeed = 1f;
            Shadows.shadowOf(Looper.getMainLooper()).idleFor(250, TimeUnit.MILLISECONDS);
            await(() -> engine.getAppliedPlaybackSpeed() == 1f);
            engine.select(new PlaybackItem("next", "file:///next.mp4"), 1, false);
            assertTrue(Float.isNaN(engine.getAppliedPlaybackSpeed()));
        } finally { engine.release(); }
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
