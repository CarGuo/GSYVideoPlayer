package com.shuyu.gsyvideoplayer.player;

import android.graphics.SurfaceTexture;
import android.media.AudioManager;
import android.os.Looper;
import android.os.Message;
import android.view.Surface;

import com.shuyu.gsyvideoplayer.GSYVideoBaseManager;
import com.shuyu.gsyvideoplayer.core.PlaybackController;
import com.shuyu.gsyvideoplayer.core.PlaybackItem;
import com.shuyu.gsyvideoplayer.model.GSYModel;
import com.shuyu.gsyvideoplayer.utils.GSYVideoType;
import com.shuyu.gsyvideoplayer.model.VideoOptionModel;

import org.junit.After;
import org.junit.Test;
import org.junit.runner.RunWith;
import org.robolectric.RobolectricTestRunner;
import org.robolectric.RuntimeEnvironment;
import org.robolectric.annotation.Config;
import org.robolectric.annotation.Implementation;
import org.robolectric.annotation.Implements;
import org.robolectric.Shadows;
import org.robolectric.annotation.RealObject;
import org.robolectric.shadow.api.Shadow;
import org.robolectric.util.ReflectionHelpers;

import java.io.BufferedInputStream;
import java.io.ByteArrayInputStream;
import java.io.IOException;
import java.util.ArrayList;
import java.util.Collections;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicReference;
import java.util.function.BooleanSupplier;

import tv.danmaku.ijk.media.player.IMediaPlayer;
import tv.danmaku.ijk.media.player.IjkLibLoader;
import tv.danmaku.ijk.media.player.IjkMediaPlayer;
import tv.danmaku.ijk.media.player.IjkMediaMeta;
import tv.danmaku.ijk.media.player.misc.IMediaDataSource;
import tv.danmaku.ijk.media.player.misc.ITrackInfo;
import tv.danmaku.ijk.media.player.misc.IjkTrackInfo;

import static org.junit.Assert.*;
import static tv.danmaku.ijk.media.player.IjkMediaPlayer.OPT_CATEGORY_FORMAT;
import static tv.danmaku.ijk.media.player.IjkMediaPlayer.OPT_CATEGORY_PLAYER;

/** 17.0.0. Real manager and initialization proxy, with an observable native endpoint. */
@RunWith(RobolectricTestRunner.class)
@Config(sdk = 33, manifest = Config.NONE, shadows = IjkPlayerManagerContractTest.Endpoint.class)
public class IjkPlayerManagerContractTest {
    @Implements(value = IjkMediaPlayer.class, isInAndroidSdk = false)
    public static class Endpoint {
        @RealObject IjkMediaPlayer raw;
        int decoder = IjkMediaPlayer.FFP_PROPV_DECODER_MEDIACODEC;
        @Implementation protected int getVideoDecoder() { return decoder; }
        @Implementation protected void prepareAsync() { ReflectionHelpers.callInstanceMethod(raw, "notifyOnPrepared"); }
        void error(int what, int extra) {
            ReflectionHelpers.callInstanceMethod(raw, "notifyOnError",
                ReflectionHelpers.ClassParameter.from(int.class, what),
                ReflectionHelpers.ClassParameter.from(int.class, extra));
        }
        static int log;
        IjkLibLoader loader;
        int streamType, releases;
        String source;
        Map<String, String> headers;
        IMediaDataSource stream;
        final Map<String, Object> options = new HashMap<>();
        final List<Float> rates = new ArrayList<>();
        Surface output;
        float left = 1, right = 1;
        boolean playing, stopped, loop;
        long position;
        final IjkTrackInfo audio = new IjkTrackInfo(new IjkMediaMeta.IjkStreamMeta(0));
        int selected = -1;

        @Implementation protected void __constructor__() {}
        @Implementation protected void __constructor__(IjkLibLoader loader) { this.loader = loader; }
        @Implementation protected static void native_setLogLevel(int value) { log = value; }
        @Implementation protected void setAudioStreamType(int value) { streamType = value; }
        @Implementation protected void setDataSource(String url, Map<String, String> values) throws IOException {
            if (url == null) throw new IOException("Source unavailable");
            source = url;
            headers = values;
        }
        @Implementation protected void setDataSource(IMediaDataSource value) { stream = value; }
        @Implementation protected void setOption(int category, String name, String value) {
            options.put(category + "/" + name, value);
        }
        @Implementation protected void setOption(int category, String name, long value) {
            options.put(category + "/" + name, value);
        }
        @Implementation protected void setSpeed(float speed) { rates.add(speed); }
        @Implementation protected void setVolume(float l, float r) { left = l; right = r; }
        @Implementation protected void setSurface(Surface surface) { output = surface; }
        @Implementation protected void setLooping(boolean value) { loop = value; }
        @Implementation protected void start() { playing = true; }
        @Implementation protected void pause() { playing = false; }
        @Implementation protected void stop() { playing = false; stopped = true; }
        @Implementation protected void release() { releases++; }
        @Implementation protected boolean isPlaying() { return playing; }
        @Implementation protected void seekTo(long value) {
            position = value;
            ReflectionHelpers.callInstanceMethod(raw, "notifyOnSeekComplete");
        }
        @Implementation protected long getDuration() { return 5_000_000_000L; }
        @Implementation protected long getCurrentPosition() { return position; }
        @Implementation protected long getTcpSpeed() { return 83_456L; }
        @Implementation protected int getVideoWidth() { return 720; }
        @Implementation protected int getVideoHeight() { return 576; }
        @Implementation protected int getVideoSarNum() { return 16; }
        @Implementation protected int getVideoSarDen() { return 15; }
        @Implementation protected IjkTrackInfo[] getTrackInfo() {
            audio.setTrackType(ITrackInfo.MEDIA_TRACK_TYPE_AUDIO);
            return new IjkTrackInfo[]{audio};
        }
        @Implementation protected int getSelectedTrack(int type) {
            return type == ITrackInfo.MEDIA_TRACK_TYPE_AUDIO ? selected : -1;
        }
        @Implementation protected void selectTrack(int index) { selected = index; }
        @Implementation protected void deselectTrack(int index) { if (selected == index) selected = -1; }

        void assertVolume(float l, float r) {
            assertEquals(l, left, .00001f);
            assertEquals(r, right, .00001f);
        }
        Object playerOption(String key) { return options.get(OPT_CATEGORY_PLAYER + "/" + key); }
    }

    private final IjkPlayerManager manager = new IjkPlayerManager();
    private final IjkLibLoader previousLoader = IjkPlayerManager.getIjkLibLoader();
    private final int previousLog = IjkPlayerManager.getLogLevel();
    private final GSYModel model = new GSYModel("https://example.invalid/movie",
        Collections.singletonMap("X-Source", "one"), true, 1.25f, false, null, null);

    @After public void restore() {
        manager.release();
        IjkPlayerManager.setIjkLibLoader(previousLoader);
        IjkPlayerManager.setLogLevel(previousLog);
    }

    private static Message message(Object value) {
        Message message = Message.obtain();
        message.obj = value;
        return message;
    }

    private Endpoint open(GSYModel source, List<VideoOptionModel> options) {
        manager.initVideoPlayer(RuntimeEnvironment.getApplication(), message(source), options, null);
        assertTrue(manager.getMediaPlayer() instanceof IjkMediaPlayer);
        return Shadow.extract(manager.getMediaPlayer());
    }

    @Test public void sharedEglOutputIsTheDefaultUnlessAnApplicationOverridesIt() {
        Endpoint defaults = open(model, Collections.emptyList());
        assertEquals("fcc-_es2", defaults.playerOption("overlay-format"));
        manager.release();
        Endpoint custom = open(model, Collections.singletonList(
                new VideoOptionModel(OPT_CATEGORY_PLAYER, "overlay-format", "fcc-rv32")));
        assertEquals("fcc-rv32", custom.playerOption("overlay-format"));
    }

    @Test public void initializationPreservesTransportOptionsAndAppliesOnlyTheSelectedAudioMode() {
        assertThrows(IllegalArgumentException.class, () -> IjkPlayerManager.verifiedHttpsOptions("  "));
        String trust = "/fixtures/test.pem";
        List<VideoOptionModel> options = IjkPlayerManager.verifiedHttpsOptions(trust);
        options.add(new VideoOptionModel(OPT_CATEGORY_FORMAT, "soundtouch", 9));
        options.add(new VideoOptionModel(OPT_CATEGORY_PLAYER, "soundtouch", 0));
        options.add(new VideoOptionModel(OPT_CATEGORY_PLAYER, "start-on-prepared", 1));
        model.setMediaCodecOptions(true, true);
        model.setSoundTouch(true);
        IjkLibLoader custom = ignored -> {};
        IjkPlayerManager.setIjkLibLoader(custom);
        IjkPlayerManager.setLogLevel(IjkMediaPlayer.IJK_LOG_WARN);
        Endpoint player = open(model, Collections.unmodifiableList(options));
        assertSame(custom, IjkPlayerManager.getIjkLibLoader());
        assertSame(custom, player.loader);
        assertEquals(IjkMediaPlayer.IJK_LOG_WARN, Endpoint.log);
        assertEquals(AudioManager.STREAM_MUSIC, player.streamType);
        assertEquals(model.getUrl(), player.source);
        assertEquals(model.getMapHeadData(), player.headers);
        assertTrue(player.loop);
        assertEquals(1L, player.options.get(OPT_CATEGORY_FORMAT + "/tls_verify"));
        assertEquals(trust, player.options.get(OPT_CATEGORY_FORMAT + "/ca_file"));
        assertEquals(9L, player.options.get(OPT_CATEGORY_FORMAT + "/soundtouch"));
        assertEquals(1L, player.playerOption("mediacodec"));
        assertEquals(1L, player.playerOption("mediacodec-auto-fallback"));
        assertEquals(0L, player.playerOption("start-on-prepared"));
        assertEquals(1L, player.playerOption("soundtouch"));
        assertEquals(Collections.singletonList(1.25f), player.rates);
        manager.setSpeed(1.5f, false);
        assertEquals(0L, player.playerOption("soundtouch"));
        manager.setSpeedPlaying(1.5f, true);
        manager.setPlaybackRate(.75f);
        manager.setSpeedPlaying(Float.NaN, false);
        assertEquals(1L, player.playerOption("soundtouch"));
        assertEquals(java.util.Arrays.asList(1.25f, 1.5f, 1.5f, .75f), player.rates);
        List<VideoOptionModel> effective = manager.getOptionModelList();
        assertEquals(5, effective.size());
        assertEquals(1, effective.get(4).getValueInt());
        assertEquals(0, options.get(3).getValueInt());
        manager.release();
        model.setSoundTouch(null);
        Endpoint defaults = open(model, options);
        assertEquals(0L, defaults.playerOption("soundtouch"));
    }

    private void await(BooleanSupplier condition) throws Exception {
        long end = System.nanoTime() + TimeUnit.SECONDS.toNanos(5);
        do {
            Shadows.shadowOf(Looper.getMainLooper()).idle();
            if (condition.getAsBoolean()) return;
            Thread.sleep(2);
        } while (System.nanoTime() < end);
        fail("Timed out awaiting IJK attempt");
    }

    @Test public void unsupportedHardwareRetriesOnceInSoftwareAndPreservesPausedPosition() throws Exception {
        GSYVideoBaseManager host = new GSYVideoBaseManager() {
            @Override protected IPlayerManager getPlayManager() { return new IjkPlayerManager() {}; }
        };
        boolean codec = GSYVideoType.isMediaCodec(), smart = GSYVideoType.isSmartMediaCodec();
        List<Endpoint> opened = new ArrayList<>();
        List<Boolean> disabled = new ArrayList<>();
        host.setPlayerInitSuccessListener((player, request) -> {
            opened.add(Shadow.extract(IPlayerInitSuccessListener.unwrap(player)));
            disabled.add(request.isMediaCodecDisabled());
        });
        GSYVideoType.enableMediaCodec();
        GSYVideoType.enableSmartMediaCodec();
        try (PlaybackController session = new PlaybackController(host.createPlaybackEngine(RuntimeEnvironment.getApplication()))) {
            session.setSurfaceRequired(false);
            session.setForeground(true);
            session.setMediaItem(new PlaybackItem("test", model.getUrl()));
            session.play();
            await(() -> {
                if (session.state().error != null) throw new AssertionError(session.state().error);
                return session.isPlaying();
            });
            Endpoint first = opened.get(0);
            assertEquals(1L, first.playerOption("mediacodec"));
            session.pause();
            session.seekTo(2350);
            await(() -> !session.state().seeking && session.getCurrentPosition() == 2350);
            first.error(-10000, IMediaPlayer.MEDIA_ERROR_UNSUPPORTED);
            await(() -> opened.size() == 2 && session.getCurrentPosition() == 2350);
            Endpoint second = opened.get(1);
            assertEquals(1, first.releases);
            assertEquals(java.util.Arrays.asList(false, true), disabled);
            assertNull(second.playerOption("mediacodec"));
            assertEquals(first.source, second.source);
            assertFalse(second.playing);
            assertNull(session.state().error);
            session.play();
            await(() -> {
                if (session.state().error != null) throw new AssertionError(session.state().error);
                return session.isPlaying();
            });
            second.error(IMediaPlayer.MEDIA_ERROR_UNSUPPORTED, 0);
            await(() -> session.state().error != null);
            assertEquals(2, opened.size());
            assertEquals(1, second.releases);

            session.setMediaItem(new PlaybackItem("software", model.getUrl()));
            session.play();
            await(() -> {
                if (session.state().error != null) throw new AssertionError(session.state().error);
                return session.isPlaying();
            });
            Endpoint software = opened.get(2);
            software.decoder = IjkMediaPlayer.FFP_PROPV_DECODER_AVCODEC;
            software.error(IMediaPlayer.MEDIA_ERROR_UNSUPPORTED, 0);
            await(() -> session.state().error != null);
            assertEquals(3, opened.size());

            session.setMediaItem(new PlaybackItem("network", model.getUrl()));
            session.play();
            await(() -> {
                if (session.state().error != null) throw new AssertionError(session.state().error);
                return session.isPlaying();
            });
            opened.get(3).error(-10000, -5);
            await(() -> session.state().error != null);
            assertEquals(4, opened.size());
        } finally {
            if (!codec) GSYVideoType.disableMediaCodec();
            if (!smart) GSYVideoType.disableSmartMediaCodec();
            Shadows.shadowOf(Looper.getMainLooper()).idle();
        }
    }

    @Test public void initProxyKeepsStereoTargetsAcrossFocusAndRejectsStaleWrites() {
        AtomicReference<IMediaPlayer> callback = new AtomicReference<>();
        IPlayerInitSuccessListener listener = (player, source) -> {
            assertSame(model, source);
            callback.set(player);
            player.setVolume(.25f, .75f);
        };
        manager.setPlayerInitSuccessListener(listener);
        assertSame(listener, manager.getPlayerPreparedSuccessListener());
        Endpoint player = open(model, null);
        IMediaPlayer proxy = callback.get();
        assertNotSame(manager.getMediaPlayer(), proxy);
        assertSame(manager.getMediaPlayer(), IPlayerInitSuccessListener.unwrap(proxy));
        player.assertVolume(.25f, .75f);
        manager.setNeedMute(true);
        player.assertVolume(0, 0);
        manager.setVolume(.8f, .3f);
        player.assertVolume(0, 0);
        IPlayerManager published = manager;
        published.setNeedMute(false);
        player.assertVolume(.8f, .3f);
        manager.setAudioPolicy(false, true);
        player.assertVolume(.16f, .06f);
        manager.setAudioPolicy(false, false);
        player.assertVolume(.8f, .3f);
        manager.release();
        assertNull(IPlayerInitSuccessListener.withRawPlayer(null));
        manager.setPlayerInitSuccessListener(IPlayerInitSuccessListener.withRawPlayer(listener));
        Endpoint next = open(model, null);
        assertSame(manager.getMediaPlayer(), callback.get());
        assertSame(callback.get(), IPlayerInitSuccessListener.unwrap(callback.get()));
        next.assertVolume(.25f, .75f);
        proxy.setVolume(.1f, .5f);
        next.assertVolume(.25f, .75f);
    }

    @Test public void playbackAndTrackQueriesRetainLongPositionsAndReleaseResetsResults() {
        Endpoint player = open(model, null);
        IPlayerManager published = manager;
        assertFalse(published.isPlaying());
        manager.start();
        assertTrue(manager.isPlaying());
        assertEquals(720, published.getVideoWidth());
        assertEquals(576, published.getVideoHeight());
        assertEquals(16, manager.getVideoSarNum());
        assertEquals(15, manager.getVideoSarDen());
        assertEquals(83_456L, manager.getNetSpeed());
        assertEquals(-1, manager.getBufferedPercentage());
        assertEquals(5_000_000_000L, manager.getDuration());
        manager.seekTo(4_000_000_000L);
        assertEquals(4_000_000_000L, manager.getCurrentPosition());
        assertSame(player.audio, manager.getTrackInfo()[0]);
        manager.selectTrack(0);
        assertEquals(0, manager.getSelectedTrack(ITrackInfo.MEDIA_TRACK_TYPE_AUDIO));
        assertEquals(-1, manager.getSelectedTrack(ITrackInfo.MEDIA_TRACK_TYPE_VIDEO));
        manager.deselectTrack(0);
        assertEquals(-1, manager.getSelectedTrack(ITrackInfo.MEDIA_TRACK_TYPE_AUDIO));
        manager.pause();
        assertFalse(player.playing);
        manager.stop();
        assertTrue(player.stopped);
        manager.release();
        manager.release();
        assertEquals(1, player.releases);
        assertNull(manager.getMediaPlayer());
        assertFalse(manager.isPlaying());
        assertNull(manager.getTrackInfo());
        assertEquals(-1, manager.getSelectedTrack(ITrackInfo.MEDIA_TRACK_TYPE_AUDIO));
        assertEquals(0, manager.getDuration());
        assertEquals(0, manager.getCurrentPosition());
        assertEquals(0, manager.getNetSpeed());
    }

    @Test public void releasingTheOutputDisconnectsItWithoutTakingOwnershipOfTheSurface() {
        Endpoint player = open(model, null);
        SurfaceTexture texture = new SurfaceTexture(0);
        Surface surface = new Surface(texture);
        try {
            assertTrue(manager.isSurfaceSupportLockCanvas());
            manager.showDisplay(message(surface));
            assertSame(surface, player.output);
            IPlayerManager published = manager;
            published.releaseSurface();
            assertNull(player.output);
            assertTrue(surface.isValid());
            manager.showDisplay(message(surface));
            assertSame(surface, player.output);
            manager.showDisplay(message(null));
            assertNull(player.output);
            manager.showDisplay(message(surface));
            SurfaceTexture retired = new SurfaceTexture(0);
            try {
                Surface invalid = new Surface(retired);
                invalid.release();
                assertFalse(invalid.isValid());
                manager.showDisplay(message(invalid));
                assertNull(player.output);
            } finally {
                retired.release();
            }
        } finally {
            surface.release();
            texture.release();
        }
    }

    @Test public void localStreamBypassesTheUrlAndClosesAtRelease() throws IOException {
        BufferedInputStream input = new BufferedInputStream(new ByteArrayInputStream(new byte[]{4,5,6}));
        Endpoint player = open(new GSYModel(input, null, false, 1f, true, null, null), null);
        assertNull(player.source);
        assertNotNull(player.stream);
        manager.release();
        assertThrows(IOException.class, input::read);
    }

    private static final class ScopedFactory extends PlayerFactory implements AutoCloseable {
        private final Class<? extends IPlayerManager> previous = getManagerClass();
        @Override public void close() { setPlayManager(previous); }
    }

    @Test public void factoryChangesAffectOnlyNewPlayersAndNullRestoresIjkDefault() {
        try (ScopedFactory ignored = new ScopedFactory()) {
            PlayerFactory.setPlayManager(SystemPlayerManager.class);
            IPlayerManager first = PlayerFactory.getPlayManager();
            assertTrue(first instanceof SystemPlayerManager);
            assertNotSame(first, PlayerFactory.getPlayManager());
            PlayerFactory.setPlayManager(null);
            assertEquals(IjkPlayerManager.class, PlayerFactory.getManagerClass());
            assertTrue(PlayerFactory.getPlayManager() instanceof IjkPlayerManager);
            assertTrue(first instanceof SystemPlayerManager);
        }
    }
}
