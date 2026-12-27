package com.shuyu.gsyvideoplayer.player;

import android.content.Context;
import android.graphics.SurfaceTexture;
import android.media.MediaPlayer;
import android.os.Handler;
import android.os.Looper;
import android.view.Surface;

import androidx.media3.common.C;
import androidx.media3.common.Format;
import androidx.media3.common.MimeTypes;
import androidx.media3.decoder.DecoderInputBuffer;
import androidx.media3.exoplayer.BaseRenderer;
import androidx.media3.exoplayer.DefaultRenderersFactory;
import androidx.media3.exoplayer.FormatHolder;
import androidx.media3.exoplayer.Renderer;
import androidx.media3.exoplayer.RendererCapabilities;
import androidx.media3.exoplayer.audio.AudioRendererEventListener;
import androidx.media3.exoplayer.metadata.MetadataOutput;
import androidx.media3.exoplayer.text.TextOutput;
import androidx.media3.exoplayer.video.VideoRendererEventListener;

import com.aliyun.player.AliPlayer;
import com.aliyun.player.AliPlayerFactory;
import com.aliyun.player.IPlayer;
import com.shuyu.aliplay.AliPlayerManager;
import com.shuyu.gsyvideoplayer.GSYVideoBaseManager;
import com.shuyu.gsyvideoplayer.cache.ProxyCacheManager;
import com.shuyu.gsyvideoplayer.core.PlaybackController;
import com.shuyu.gsyvideoplayer.core.PlaybackItem;

import org.junit.After;
import org.junit.Test;
import org.junit.runner.RunWith;
import org.robolectric.RobolectricTestRunner;
import org.robolectric.RuntimeEnvironment;
import org.robolectric.Shadows;
import org.robolectric.annotation.Config;
import org.robolectric.annotation.Implementation;
import org.robolectric.annotation.Implements;
import org.robolectric.annotation.RealObject;
import org.robolectric.shadow.api.Shadow;
import org.robolectric.shadows.ShadowMediaPlayer;
import org.robolectric.util.ReflectionHelpers;

import java.io.File;
import java.lang.ref.WeakReference;
import java.lang.reflect.Proxy;
import java.time.Duration;
import java.util.Arrays;

import tv.danmaku.ijk.media.exo2.Exo2PlayerManager;
import tv.danmaku.ijk.media.exo2.ExoPlayerCacheManager;
import tv.danmaku.ijk.media.exo2.IjkExo2MediaPlayer;
import tv.danmaku.ijk.media.player.AndroidMediaPlayer;
import tv.danmaku.ijk.media.player.IjkMediaPlayer;

import static org.junit.Assert.*;
import static org.robolectric.util.ReflectionHelpers.ClassParameter.from;

/**
 * Post-16.0.0. Real player factories, manager, adapters and callback wiring.
 * Native events below are injected at the codec/SDK boundary, never at the controller.
 */
@RunWith(RobolectricTestRunner.class)
@Config(sdk = 33)
public class ManagerPlaybackEngineTest {
    private final Context context = RuntimeEnvironment.getApplication();
    private final SurfaceTexture queue = new SurfaceTexture(0);
    private final Surface output = new Surface(queue);
    private ManagerPlaybackEngine engine;
    private PlaybackController controller;

    private static PlaybackItem item(String id) {
        String url = new File("../app/src/main/res/raw/test4.mp4").toURI().toString();
        return new PlaybackItem(id, url, null, false, null, null, false);
    }

    private void create(Class<? extends IPlayerManager> type) {
        engine = new ManagerPlaybackEngine(context, type,
            type == Exo2PlayerManager.class ? ExoPlayerCacheManager.class : ProxyCacheManager.class);
        controller = new PlaybackController(engine, Arrays.asList(item("A"), item("B")));
        assertFalse(controller.supportsPreload());
        controller.setForeground(true);
        controller.setSurface(output);
    }

    private GSYVideoBaseManager owner() {
        return ReflectionHelpers.getField(engine, "owner");
    }

    private void selectPaused() {
        controller.select(0);
        controller.setPlayWhenReady(false);
        idle();
        assertNull(controller.state().error);
    }

    private void resumeAfterReady() {
        idle();
        assertNull(controller.state().error);
        assertTrue(controller.state().ready);
        assertEquals(-1, controller.state().firstFrameMs);
        controller.setForeground(false);
        controller.setForeground(true);
        controller.setAudioFocus(false);
        controller.setAudioFocus(true);
        assertFalse(engine.isPlaying());
        assertFalse(controller.state().requested);
        controller.setPlayWhenReady(true);
        idle();
        assertTrue(engine.isPlaying());
        assertTrue(controller.isPlaying());
    }

    private void checkFirstFrameAndPause() {
        idle();
        assertTrue(controller.state().firstFrameMs >= 0);
        controller.setPlayWhenReady(false);
        idle();
        assertFalse(engine.isPlaying());
    }

    private static void idle() {
        Shadows.shadowOf(Looper.getMainLooper()).idle();
    }

    @After public void close() {
        if (controller != null) controller.close();
        idle();
        output.release();
        queue.release();
    }

    private static ShadowMediaPlayer platform(ManagerPlaybackEngine engine) {
        GSYVideoBaseManager owner = ReflectionHelpers.getField(engine, "owner");
        AndroidMediaPlayer media = (AndroidMediaPlayer) owner.getPlayer().getMediaPlayer();
        return Shadow.extract(media.getInternalMediaPlayer());
    }

    private ShadowMediaPlayer selectSystem() {
        ShadowMediaPlayer.setMediaInfoProvider(source -> new ShadowMediaPlayer.MediaInfo(12000, 1000));
        create(SystemPlayerManager.class);
        controller.select(0);
        idle();
        return platform(engine);
    }

    @Test public void queuedPreparedCannotRestartAnAlreadyCompletedItem() {
        ShadowMediaPlayer player = selectSystem();
        player.invokePreparedListener();
        player.invokeCompletionListener();
        idle();
        assertTrue(controller.state().ended);
        assertFalse(controller.state().ready);
        assertFalse(engine.isPlaying());
        controller.setPlayWhenReady(true);
        idle();
        ShadowMediaPlayer replay = platform(engine);
        assertNotSame(player, replay);
        replay.invokePreparedListener();
        idle();
        assertTrue(controller.isPlaying());
    }

    @Test public void firstFrameCannotCrossOutputGenerationsOfOneSelection() {
        ShadowMediaPlayer player = selectSystem();
        player.invokePreparedListener();
        idle();
        player.invokeInfoListener(MediaPlayer.MEDIA_INFO_VIDEO_RENDERING_START, 0);
        controller.detachSurface(output);
        controller.setSurface(output);
        idle();
        assertEquals(-1, controller.state().firstFrameMs);
        controller.detachSurface(output);
        player.invokeInfoListener(MediaPlayer.MEDIA_INFO_VIDEO_RENDERING_START, 0);
        idle();
        assertEquals(-1, controller.state().firstFrameMs);
        controller.setSurface(output);
        player.invokeInfoListener(MediaPlayer.MEDIA_INFO_VIDEO_RENDERING_START, 0);
        idle();
        assertTrue(controller.state().firstFrameMs >= 0);
        assertEquals(1, controller.state().selection);
    }

    @Test public void fatalErrorReleasesResourcesAndRetryKeepsTheBorrowedSurface() {
        ShadowMediaPlayer first = selectSystem();
        first.invokePreparedListener();
        first.invokeErrorListener(MediaPlayer.MEDIA_ERROR_UNKNOWN, 100);
        idle();
        assertNotNull(controller.state().error);
        assertNull(owner().getPlayer());
        assertNull(owner().getPlaybackSnapshot());
        assertFalse(controller.state().ready);
        assertTrue(output.isValid());
        controller.select(0);
        idle();
        ShadowMediaPlayer second = platform(engine);
        assertNotSame(first, second);
        assertSame(output, ReflectionHelpers.getField(owner(), "currentSurface"));
        second.invokePreparedListener();
        idle();
        assertTrue(controller.isPlaying());
    }

    @Test public void retryInsideErrorObserverCannotBeReleasedByPreviousSelection() {
        ShadowMediaPlayer first = selectSystem();
        first.invokePreparedListener();
        idle();
        controller.setObserver(state -> {
            if (state.error != null) controller.select(0);
        });
        first.invokeErrorListener(MediaPlayer.MEDIA_ERROR_UNKNOWN, 100);
        idle();
        assertEquals(2, controller.state().selection);
        ShadowMediaPlayer replacement = platform(engine);
        assertNotSame(first, replacement);
        replacement.invokePreparedListener();
        idle();
        assertTrue(controller.isPlaying());
        assertSame(output, ReflectionHelpers.getField(owner(), "currentSurface"));
    }

    @Test public void pausedPrepareKeepsNewestSeekAndARejectedSeekDoesNotReleaseThePlayer() {
        ShadowMediaPlayer player = selectSystem();
        player.setSeekDelay(-1);
        controller.seekTo(1500);
        controller.seekTo(2200);
        controller.setPlayWhenReady(false);
        player.invokePreparedListener();
        idle();
        assertEquals(2200, player.getPendingSeek());
        assertTrue(controller.state().ready);
        assertFalse(engine.isPlaying());
        controller.seekTo(3500);
        controller.seekTo(4800);
        player.invokeSeekCompleteListener();
        idle();
        assertEquals(4800, player.getPendingSeek());
        owner().onError(owner().getPlayer().getMediaPlayer(), -38, 0);
        idle();
        assertNull(controller.state().error);
        assertFalse(owner().getPlaybackSnapshot().seeking);
        assertSame(player, platform(engine));
        assertFalse(engine.isPlaying());
        controller.setPlayWhenReady(true);
        idle();
        assertTrue(controller.isPlaying());
    }

    @Test public void systemIgnoresRetiredFramesAndOwnsOnlyItsOwnPlayer() {
        ShadowMediaPlayer.setMediaInfoProvider(source -> new ShadowMediaPlayer.MediaInfo(12000, 1000));
        create(SystemPlayerManager.class);
        selectPaused();
        ShadowMediaPlayer first = platform(engine);
        first.invokePreparedListener();
        resumeAfterReady();
        first.invokeInfoListener(MediaPlayer.MEDIA_INFO_VIDEO_RENDERING_START, 0);
        checkFirstFrameAndPause();

        SurfaceTexture otherQueue = new SurfaceTexture(0);
        Surface otherOutput = new Surface(otherQueue);
        ManagerPlaybackEngine other = new ManagerPlaybackEngine(context, SystemPlayerManager.class, null);
        try (PlaybackController second = new PlaybackController(other, Arrays.asList(item("A")))) {
            second.setForeground(true);
            second.setSurface(otherOutput);
            second.select(0);
            idle();
            ShadowMediaPlayer independent = platform(other);
            independent.invokePreparedListener();
            idle();
            assertTrue(other.isPlaying());
            assertNotSame(first, independent);
            first.invokeInfoListener(MediaPlayer.MEDIA_INFO_VIDEO_RENDERING_START, 0);
            controller.select(1);
            idle();
            assertEquals(-1, controller.state().firstFrameMs);
            assertFalse(controller.state().ready);
            platform(engine).invokePreparedListener();
            idle();
            assertFalse(engine.isPlaying());
            controller.close();
            idle();
            assertTrue(other.isPlaying());
            assertTrue(output.isValid());
        } finally {
            otherOutput.release();
            otherQueue.release();
        }
    }

    // Keep the real IJK Java event handler. Only the native methods are intercepted.
    @Implements(value = IjkMediaPlayer.class, isInAndroidSdk = false)
    public static class IjkNative {
        @RealObject IjkMediaPlayer real;
        boolean prepared, playing;
        long startOnPrepared = 1;
        float speed = 1f;
        long soundTouch = 0;
        Surface output;

        @Implementation protected static void loadLibrariesOnce(tv.danmaku.ijk.media.player.IjkLibLoader loader) {}
        @Implementation protected void native_setup(Object weak) {
            ReflectionHelpers.setField(real, "mNativeMediaPlayer", 1L);
        }
        @Implementation protected void _setOption(int category, String name, long value) {
            if (category == IjkMediaPlayer.OPT_CATEGORY_PLAYER) {
                if ("start-on-prepared".equals(name)) startOnPrepared = value;
                else if ("soundtouch".equals(name)) soundTouch = value;
            }
        }
        @Implementation protected void _setVideoSurface(Surface value) { output = value; }
        @Implementation protected void _prepareAsync() { prepared = true; }
        @Implementation protected void _start() { playing = true; }
        @Implementation protected void _pause() { playing = false; }
        @Implementation protected void setSpeed(float value) { speed = value; }
        @Implementation protected boolean isPlaying() { return playing; }

        void event(int type, int what) {
            if (type == 1 && startOnPrepared != 0) playing = true; // Native start-on-prepared default.
            ReflectionHelpers.callStaticMethod(IjkMediaPlayer.class, "postEventFromNative",
                from(Object.class, new WeakReference<>(real)), from(int.class, type),
                from(int.class, what), from(int.class, 0), from(Object.class, null));
        }
    }

    @Test @Config(instrumentedPackages = "tv.danmaku.ijk.media.player", shadows = IjkNative.class)
    public void ijkDeliversNativePreparedAndRenderingEvents() {
        create(IjkPlayerManager.class);
        selectPaused();
        IjkNative player = Shadow.extract(owner().getPlayer().getMediaPlayer());
        assertTrue(player.prepared);
        assertEquals(0L, player.startOnPrepared);
        assertSame(output, player.output);
        player.event(1, 0); // MEDIA_PREPARED
        assertFalse(player.playing);
        resumeAfterReady();
        player.event(200, MediaPlayer.MEDIA_INFO_VIDEO_RENDERING_START); // MEDIA_INFO
        checkFirstFrameAndPause();
    }

    @Test @Config(instrumentedPackages = "tv.danmaku.ijk.media.player", shadows = IjkNative.class)
    public void ijkPreservesSoundTouchAcrossItemSwitchesWhenSpeedIsChanged() {
        create(IjkPlayerManager.class);
        controller.setSpeed(1.5f);
        controller.select(0);
        idle();
        IjkNative first = Shadow.extract(owner().getPlayer().getMediaPlayer());
        assertEquals(1.5f, first.speed, 0f);
        assertEquals(1L, first.soundTouch);
        controller.select(1);
        idle();
        IjkNative second = Shadow.extract(owner().getPlayer().getMediaPlayer());
        assertNotSame(first, second);
        assertEquals(1.5f, second.speed, 0f);
        assertEquals(1L, second.soundTouch);
    }

    @Implements(value = AliPlayerFactory.class, isInAndroidSdk = false)
    public static class AliSdk {
        // The factory initializer normally registers the vendor's native extensions.
        @Implementation protected static void __staticInitializer__() {}

        static IPlayer.OnPreparedListener ready;
        static IPlayer.OnRenderingStartListener frame;
        static IPlayer.OnStateChangedListener state;
        static Surface output;
        static boolean prepared;

        @Implementation protected static AliPlayer createAliPlayer(Context context) {
            return (AliPlayer) Proxy.newProxyInstance(AliPlayer.class.getClassLoader(),
                new Class<?>[]{AliPlayer.class}, (proxy, method, args) -> {
                    switch (method.getName()) {
                        case "setSurface": output = (Surface) args[0]; break;
                        case "setOnPreparedListener": ready = (IPlayer.OnPreparedListener) args[0]; break;
                        case "setOnRenderingStartListener": frame = (IPlayer.OnRenderingStartListener) args[0]; break;
                        case "setOnStateChangedListener": state = (IPlayer.OnStateChangedListener) args[0]; break;
                        case "prepare": prepared = true; break;
                        case "start": state.onStateChanged(IPlayer.started); break;
                        case "pause": state.onStateChanged(IPlayer.paused); break;
                    }
                    Class<?> ret = method.getReturnType();
                    if (ret == boolean.class) return false;
                    if (ret == int.class) return 0;
                    if (ret == long.class) return 0L;
                    if (ret == float.class) return 0f;
                    if (ret == double.class) return 0d;
                    return null;
                });
        }
    }

    @Test @Config(shadows = AliSdk.class)
    public void aliDeliversSdkPreparedAndRenderingEvents() {
        create(AliPlayerManager.class);
        selectPaused();
        assertTrue(AliSdk.prepared);
        assertSame(output, AliSdk.output);
        AliSdk.ready.onPrepared();
        resumeAfterReady();
        AliSdk.frame.onRenderingStart();
        checkFirstFrameAndPause();
    }

    @Test public void media3ReadsActualMp4ButCountsOnlyCurrentOutputRendering() throws Exception {
        create(Exo2PlayerManager.class);
        // Read a compressed MP4 sample. No hardware decoder or first-frame signal is simulated here.
        SampleReader reader = new SampleReader();
        owner().setPlayerInitSuccessListener((player, model) ->
            ((IjkExo2MediaPlayer) player).setRendererFactory(new DefaultRenderersFactory(context) {
                @Override public Renderer[] createRenderers(Handler handler, VideoRendererEventListener video,
                        AudioRendererEventListener audio, TextOutput text, MetadataOutput metadata) {
                    return new Renderer[]{reader};
                }
            }));
        selectPaused();
        for (int i = 0; i < 500 && !controller.state().ready && controller.state().error == null; i++) {
            Shadows.shadowOf(Looper.getMainLooper()).idleFor(Duration.ofMillis(10));
            Thread.sleep(5);
        }
        assertNull(controller.state().error);
        assertTrue(reader.bytes > 0);
        assertTrue(controller.getDuration() > 0);
        resumeAfterReady();
        IjkExo2MediaPlayer player = (IjkExo2MediaPlayer) owner().getPlayer().getMediaPlayer();
        // Explicit analytics callbacks exercise output validation separately from the sample read.
        player.onRenderedFirstFrame(null, new Object(), 42);
        idle();
        assertEquals(-1, controller.state().firstFrameMs);
        player.onRenderedFirstFrame(null, output, 43);
        checkFirstFrameAndPause();
    }

    private static final class SampleReader extends BaseRenderer {
        private final DecoderInputBuffer input = new DecoderInputBuffer(DecoderInputBuffer.BUFFER_REPLACEMENT_MODE_NORMAL);
        private final FormatHolder format = new FormatHolder();
        volatile int bytes;
        SampleReader() { super(C.TRACK_TYPE_VIDEO); }
        @Override public String getName() { return "SampleReader"; }
        @Override public int supportsFormat(Format f) {
            return RendererCapabilities.create(MimeTypes.VIDEO_H264.equals(f.sampleMimeType)
                ? C.FORMAT_HANDLED : C.FORMAT_UNSUPPORTED_TYPE);
        }
        @Override public boolean isReady() { return bytes > 0; }
        @Override public boolean isEnded() { return hasReadStreamToEnd(); }
        @Override public void render(long positionUs, long elapsedRealtimeUs) {
            if (bytes > 0) return;
            input.clear();
            int result = readSource(format, input, 0);
            if (result == C.RESULT_FORMAT_READ) result = readSource(format, input, 0);
            if (result == C.RESULT_BUFFER_READ && !input.isEndOfStream() && input.data != null) {
                bytes = input.data.position();
            }
        }
    }
}
