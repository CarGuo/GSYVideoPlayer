package com.shuyu.aliplay;

import android.content.Context;
import android.graphics.SurfaceTexture;
import android.net.Uri;
import android.media.AudioManager;
import android.os.Looper;
import android.os.Message;
import android.view.Surface;
import android.view.SurfaceHolder;

import com.aliyun.player.AliPlayer;
import com.aliyun.player.AliPlayerFactory;
import com.aliyun.player.IPlayer;
import com.aliyun.player.bean.ErrorCode;
import com.aliyun.player.bean.ErrorInfo;
import com.aliyun.player.bean.InfoBean;
import com.aliyun.player.bean.InfoCode;
import com.aliyun.player.nativeclass.MediaInfo;
import com.aliyun.player.nativeclass.PlayerConfig;
import com.aliyun.player.nativeclass.TrackInfo;
import com.aliyun.player.source.UrlSource;
import com.shuyu.gsyvideoplayer.ali.AliPlaybackEngine;
import com.shuyu.gsyvideoplayer.ali.AliPlaybackException;
import com.shuyu.gsyvideoplayer.core.PlaybackEngine;
import com.shuyu.gsyvideoplayer.core.PlaybackItem;
import com.shuyu.gsyvideoplayer.core.TrackSelection;
import com.shuyu.gsyvideoplayer.model.GSYModel;

import org.junit.After;
import org.junit.Before;
import org.junit.Test;
import org.junit.runner.RunWith;
import org.robolectric.RobolectricTestRunner;
import org.robolectric.RuntimeEnvironment;
import org.robolectric.Shadows;
import org.robolectric.annotation.Config;
import org.robolectric.annotation.Implementation;
import org.robolectric.annotation.Implements;

import java.lang.reflect.Proxy;
import java.io.FileDescriptor;
import java.util.ArrayList;
import java.util.Collections;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.concurrent.TimeUnit;
import java.util.function.BooleanSupplier;

import tv.danmaku.ijk.media.player.IMediaPlayer;
import tv.danmaku.ijk.media.player.misc.ITrackInfo;

import static org.junit.Assert.*;

/** 17.0.0. Exercise the actual AliMediaPlayer -> AliPlaybackEngine path. Only the
 * final native SDK endpoint is replaced. No device license or decode result is inferred. */
@RunWith(RobolectricTestRunner.class)
@Config(sdk = 33, manifest = Config.NONE, shadows = AliBridgeTest.Endpoint.class)
public class AliBridgeTest {
    private final Context app = RuntimeEnvironment.getApplication();
    private final AliPlayerManager manager = new AliPlayerManager();
    private final List<String> events = new ArrayList<>();
    private static final String URL = "https://example.invalid/movie.mp4?q=X%2FY";
    private final SurfaceTexture texture = new SurfaceTexture(0);
    private final Surface output = new Surface(texture);
    private AliMediaPlayer raw;

    private static final class RequestConfig extends PlayerConfig {
        RequestConfig() { super(0); }
    }

    @Implements(value = AliPlayerFactory.class, isInAndroidSdk = false)
    public static class Endpoint {
        static volatile Endpoint bound;
        static final List<Endpoint> all = new java.util.concurrent.CopyOnWriteArrayList<>();
        volatile boolean offMain = true, auto = true, looping, playing;
        volatile int starts, releases;
        volatile long position;
        volatile float gain, speed;
        volatile UrlSource source;
        volatile String trace;
        volatile Surface surface;
        volatile PlayerConfig config;
        volatile IPlayer.SeekMode mode;
        IPlayer.OnPreparedListener ready;
        IPlayer.OnStateChangedListener state;
        IPlayer.OnSeekCompleteListener sought;
        IPlayer.OnErrorListener error;
        IPlayer.OnCompletionListener complete;
        IPlayer.OnVideoSizeChangedListener size;
        IPlayer.OnLoadingStatusListener loading;
        IPlayer.OnRenderingStartListener frame;
        IPlayer.OnInfoListener info;
        volatile MediaInfo inventory = new MediaInfo();
        final TrackInfo audio = new TrackInfo();
        volatile TrackInfo selected = audio;
        volatile int selection = -2;
        Endpoint() {
            audio.index = 4;
            audio.mType = TrackInfo.Type.TYPE_AUDIO;
            audio.audioLang = "en";
            TrackInfo text = new TrackInfo();
            text.index = 7;
            text.mType = TrackInfo.Type.TYPE_SUBTITLE;
            text.subtitleLang = "zh";
            TrackInfo video = new TrackInfo();
            video.index = 1;
            video.mType = TrackInfo.Type.TYPE_VIDEO;
            inventory.setTrackInfos(new TrackInfo[]{video, audio, text});
        }
        @Implementation protected static void __staticInitializer__() {}
        @Implementation protected static AliPlayer createAliPlayer(Context app) {
            Endpoint e = new Endpoint();
            all.add(e);
            return (AliPlayer) Proxy.newProxyInstance(AliPlayer.class.getClassLoader(),
                new Class<?>[]{AliPlayer.class}, (self, method, args) -> {
                    if (Looper.myLooper() == Looper.getMainLooper()) e.offMain = false;
                    switch (method.getName()) {
                        case "setOnPreparedListener": e.ready = (IPlayer.OnPreparedListener) args[0]; break;
                        case "setOnStateChangedListener": e.state = (IPlayer.OnStateChangedListener) args[0]; break;
                        case "setOnSeekCompleteListener": e.sought = (IPlayer.OnSeekCompleteListener) args[0]; break;
                        case "setOnErrorListener": e.error = (IPlayer.OnErrorListener) args[0]; break;
                        case "setOnCompletionListener": e.complete = (IPlayer.OnCompletionListener) args[0]; break;
                        case "setOnVideoSizeChangedListener": e.size = (IPlayer.OnVideoSizeChangedListener) args[0]; break;
                        case "setOnLoadingStatusListener": e.loading = (IPlayer.OnLoadingStatusListener) args[0]; break;
                        case "setOnRenderingStartListener": e.frame = (IPlayer.OnRenderingStartListener) args[0]; break;
                        case "setOnInfoListener": e.info = (IPlayer.OnInfoListener) args[0]; break;
                        case "setSurface": e.surface = (Surface) args[0]; break;
                        case "setAutoPlay": e.auto = (boolean) args[0]; break;
                        case "setLoop": e.looping = (boolean) args[0]; break;
                        case "setVolume": e.gain = (float) args[0]; break;
                        case "setSpeed": e.speed = (float) args[0]; break;
                        case "setTraceId": e.trace = (String) args[0]; break;
                        case "setDataSource": e.source = (UrlSource) args[0]; break;
                        case "setConfig": e.config = (PlayerConfig) args[0]; break;
                        case "getConfig": return new RequestConfig();
                        case "getDuration": return 12000L;
                        case "getCurrentPosition": return e.position;
                        case "getBufferedPosition": return 3000L;
                        case "getMediaInfo": return e.inventory;
                        case "currentTrack": return args[0] == TrackInfo.Type.TYPE_AUDIO ? e.selected : null;
                        case "selectTrack":
                            int index = (int) args[0];
                            for (TrackInfo track : e.inventory.getTrackInfos()) {
                                if (track.index == index && track.mType == TrackInfo.Type.TYPE_AUDIO) e.selected = track;
                            }
                            e.selection = index;
                            break;
                        case "prepare": bound = e; break;
                        case "seekTo":
                            e.position = (long) args[0];
                            e.mode = (IPlayer.SeekMode) args[1];
                            e.sought.onSeekComplete();
                            break;
                        case "start": e.starts++; e.playing = true; e.state.onStateChanged(IPlayer.started); break;
                        case "pause": e.playing = false; e.state.onStateChanged(IPlayer.paused); break;
                        case "release": e.releases++; break;
                    }
                    if (method.getReturnType() == long.class) return 0L;
                    if (method.getReturnType() == int.class) return 0;
                    if (method.getReturnType() == boolean.class) return false;
                    if (method.getReturnType() == float.class) return 0f;
                    return null;
                });
        }
    }

    private static Message message(Object value) {
        Message result = Message.obtain();
        result.obj = value;
        return result;
    }

    private static void await(BooleanSupplier condition) throws Exception {
        long deadline = System.nanoTime() + TimeUnit.SECONDS.toNanos(6);
        do {
            Shadows.shadowOf(Looper.getMainLooper()).idle();
            if (condition.getAsBoolean()) return;
            Thread.sleep(3);
        } while (System.nanoTime() < deadline);
        fail("Ali bridge did not dispatch expected action");
    }

    private void note(String event) {
        assertSame(Looper.getMainLooper(), Looper.myLooper());
        events.add(event);
    }

    @Before public void before() {
        Endpoint.bound = null;
        Endpoint.all.clear();
    }

    @After public void after() throws Exception {
        manager.release();
        if (raw != null) raw.release();
        await(() -> Endpoint.all.stream().allMatch(e -> e.releases == 1));
        for (Endpoint endpoint : Endpoint.all) assertTrue("Native work on UI thread", endpoint.offMain);
        output.release();
        texture.release();
    }

    private void configure() {
        Map<String, String> headers = new HashMap<>();
        headers.put("X-Profile", "alpha");
        GSYModel model = new GSYModel(URL, headers, true, 1.5f, false, null, null);
        manager.setPlayerInitSuccessListener((player, selected) -> {
            assertSame(model, selected);
            raw = (AliMediaPlayer) player;
            raw.setDeviceId("trace");
            raw.mMediaSource.setOriginSize(4096);
            raw.setOnPreparedListener(mp -> note("ready"));
            raw.setOnInfoListener((mp, what, extra) -> { note("info " + what); return true; });
            raw.setOnSeekCompleteListener(mp -> note("seek"));
            raw.setOnCompletionListener(mp -> note("end"));
            raw.setOnErrorListener((mp, what, extra) -> { note("error " + what + "/" + extra); return true; });
        });
        manager.initVideoPlayer(app, message(model), Collections.emptyList(), null);
        headers.put("X-Profile", "changed");
        model.getMapHeadData().clear();
        assertSame(raw, manager.getMediaPlayer());
        assertEquals(URL, raw.getDataSource());
        assertTrue(raw.isPreview());
        assertTrue(raw.isLooping());
        assertEquals(1.5f, raw.getSpeed(), 0f);
        manager.showDisplay(message(output));
    }

    @Test public void pickerGrantIsStagedBeforeNativeOpenAndRemovedAfterRelease() throws Exception {
        android.net.Uri picked = android.net.Uri.parse("content://picker/42");
        byte[] bytes = {1, 3, 7, 9};
        Shadows.shadowOf(app.getContentResolver()).registerInputStreamSupplier(picked,
            () -> new java.io.ByteArrayInputStream(bytes));
        raw = new AliMediaPlayer(app);
        raw.setDataSource(app, picked);
        Endpoint endpoint = prepare();
        java.io.File staged = new java.io.File(endpoint.source.getUri());
        assertEquals(app.getCacheDir().getCanonicalFile(), staged.getParentFile().getCanonicalFile());
        assertArrayEquals(bytes, java.nio.file.Files.readAllBytes(staged.toPath()));
        assertEquals(picked.toString(), raw.getDataSource());
        raw.release();
        await(() -> endpoint.releases == 1 && !staged.exists());
    }

    private Endpoint prepare() throws Exception {
        raw.prepareAsync();
        await(() -> Endpoint.bound != null && raw.mInternalPlayer != null);
        return Endpoint.bound;
    }

    @Test public void callerVolumeAndCanvasPolicySurviveMuteAndSurfaceDetachment() throws Exception {
        configure();
        assertFalse(manager.isSurfaceSupportLockCanvas());
        assertEquals(1, manager.getVideoSarNum());
        assertEquals(1, manager.getVideoSarDen());
        assertEquals(AudioManager.AUDIO_SESSION_ID_GENERATE, raw.getAudioSessionId());
        assertEquals("AliPlayer", raw.getMediaInfo().mMediaPlayerName);
        List<Boolean> wake = new ArrayList<>();
        SurfaceHolder holder = (SurfaceHolder) Proxy.newProxyInstance(getClass().getClassLoader(),
            new Class<?>[]{SurfaceHolder.class}, (proxy, method, args) -> {
                if (method.getName().equals("getSurface")) return output;
                if (method.getName().equals("setKeepScreenOn")) {
                    wake.add((Boolean) args[0]);
                    return null;
                }
                throw new AssertionError(method.getName());
            });
        raw.setScreenOnWhilePlaying(true);
        raw.setDisplay(holder);
        raw.setWakeMode(app, 0);
        raw.setWakeMode(app, android.os.PowerManager.PARTIAL_WAKE_LOCK);
        raw.setLogEnabled(true);
        raw.setKeepInBackground(true);
        raw.setVolume(.2f, .6f);
        Endpoint e = prepare();
        e.ready.onPrepared();
        await(() -> events.contains("ready") && Math.abs(e.gain - .4f) < .001f);
        assertFalse(e.playing);
        assertEquals(0, e.starts);
        assertSame(output, e.surface);
        manager.setNeedMute(true);
        await(() -> e.gain == 0);
        raw.setVolume(.7f, .9f);
        manager.setNeedMute(false);
        await(() -> Math.abs(e.gain - .8f) < .001f);
        raw.setDisplay(null);
        assertNull(e.surface);
        assertEquals(java.util.Arrays.asList(true, false, true, false), wake);
        assertTrue(output.isValid());
    }

    @Test public void stringSourceReplacesHeadersAndUnsupportedDescriptorDoesNotCorruptIt() throws Exception {
        configure();
        String next = "file:///video/clip%20one.mp4";
        raw.setDataSource(next);
        assertEquals(next, raw.getDataSource());
        assertTrue(raw.mHeaders.isEmpty());
        assertThrows(UnsupportedOperationException.class, () -> raw.setDataSource(new FileDescriptor()));
        Endpoint e = prepare();
        assertEquals(next, e.source.getUri());
        assertNull(e.config);
    }

    @Test public void factoryAndRawEntryOwnDifferentResourcesAndRejectASecondPrepare() throws Exception {
        assertSame(Looper.getMainLooper(), manager.requiredLooper());
        PlaybackEngine session = manager.sessionFactory().create(app);
        try {
            assertTrue(session instanceof AliPlaybackEngine);
            assertNotNull(session.capability(TrackSelection.class));
            assertNull(manager.getMediaPlayer());
        } finally { session.release(); }
        configure();
        Endpoint e = prepare();
        assertFalse(e.auto);
        assertTrue(e.looping);
        assertEquals("trace", e.trace);
        assertEquals(URL, e.source.getUri());
        assertEquals(4096, e.source.getOriginSize());
        assertArrayEquals(new String[]{"X-Profile:alpha"}, e.config.getCustomHeaders());
        assertSame(output, e.surface);
        assertThrows(IllegalStateException.class, raw::prepareAsync);
        assertThrows(IllegalStateException.class, () -> raw.setDataSource("file:///other.mp4"));
        manager.releaseSurface();
        assertNull(raw.mSurface);
        assertNull("A borrowed surface cannot wait for onPrepared", e.surface);
        e.ready.onPrepared();
        await(() -> events.contains("ready"));
        assertNull(e.surface);
        assertTrue(output.isValid());
        manager.release();
        assertNull(manager.getMediaPlayer());
        assertFalse(raw.isPlayable());
        assertThrows(IllegalStateException.class, raw::prepareAsync);
        assertNull(raw.getDataSource());
        assertTrue(raw.mHeaders.isEmpty());
    }

    @Test public void transportFocusMutedOutputAndTrackMetadataReachTheCorrectOwner() throws Exception {
        configure();
        manager.setVolume(.4f, .8f);
        manager.setNeedMute(true);
        manager.bindStartPermission(() -> false);
        manager.start();
        Endpoint e = prepare();
        assertFalse(e.playing);
        e.ready.onPrepared();
        await(() -> events.contains("ready"));
        assertEquals(0, e.starts);
        assertEquals(0f, e.gain, 0f);
        assertEquals(1.5f, e.speed, 0f);
        assertEquals(12000L, manager.getDuration());
        assertEquals(25, manager.getBufferedPercentage());
        ITrackInfo[] tracks = raw.getTrackInfo();
        assertEquals(3, tracks.length);
        assertEquals(ITrackInfo.MEDIA_TRACK_TYPE_VIDEO, tracks[0].getTrackType());
        assertEquals(ITrackInfo.MEDIA_TRACK_TYPE_AUDIO, tracks[1].getTrackType());
        assertEquals("en", tracks[1].getLanguage());
        assertEquals(ITrackInfo.MEDIA_TRACK_TYPE_SUBTITLE, tracks[2].getTrackType());
        assertEquals("zh", tracks[2].getLanguage());
        manager.setNeedMute(false);
        manager.setSpeedPlaying(1.25f, true);
        manager.setSpeed(Float.NaN, false);
        raw.setLooping(false);
        manager.bindStartPermission(() -> true);
        manager.start();
        await(() -> manager.isPlaying() && e.playing && !e.looping && e.speed == 1.25f);
        assertEquals(.6f, e.gain, .0001f);
        e.size.onVideoSizeChanged(1280, 720);
        e.loading.onLoadingBegin();
        e.loading.onLoadingEnd();
        e.frame.onRenderingStart();
        await(() -> events.contains("info " + IMediaPlayer.MEDIA_INFO_VIDEO_RENDERING_START));
        assertEquals(1280, manager.getVideoWidth());
        assertEquals(720, manager.getVideoHeight());
        assertTrue(events.contains("info " + IMediaPlayer.MEDIA_INFO_BUFFERING_START));
        assertTrue(events.contains("info " + IMediaPlayer.MEDIA_INFO_BUFFERING_END));
        InfoBean rate = new InfoBean();
        rate.setCode(InfoCode.CurrentDownloadSpeed);
        rate.setExtraValue(80000L);
        e.info.onInfo(rate);
        assertEquals(10000L, manager.getNetSpeed());
        manager.pause();
        await(() -> !e.playing && !manager.isPlaying());
        manager.seekTo(40000);
        await(() -> events.contains("seek"));
        assertEquals(IPlayer.SeekMode.Accurate, e.mode);
        assertEquals(12000L, manager.getCurrentPosition());
        e.complete.onCompletion();
        await(() -> events.contains("end"));
        manager.stop();
        await(() -> e.releases == 1);
        assertFalse(manager.isPlaying());
        assertEquals(0L, manager.getCurrentPosition());
        assertEquals(0, raw.getTrackInfo().length);
    }

    @Test public void reportedLicenseErrorSurvivesUntilRetryAndDoesNotLeakVendorMetadata() throws Exception {
        configure();
        Endpoint e = prepare();
        ErrorInfo failure = new ErrorInfo();
        failure.setCode(ErrorCode.LICENSE_ERROR_INVALID);
        failure.setMsg("private vendor message");
        failure.setExtra("private request metadata");
        e.error.onError(failure);
        await(() -> raw.getPrepareFailure() != null);
        int code = ErrorCode.LICENSE_ERROR_INVALID.getValue();
        assertEquals(Collections.singletonList("error " + IMediaPlayer.MEDIA_ERROR_UNKNOWN + "/" + code), events);
        assertEquals(code, raw.getLastErrorCode());
        assertTrue(((AliPlaybackException) raw.getPrepareFailure()).isLicenseError());
        assertEquals("AliPlayer error " + code, raw.getPrepareFailure().getMessage());
        assertNull(raw.mInternalPlayer);
        assertFalse(manager.isPlaying());
        assertEquals(1, e.releases);
        raw.reset();
        raw.setDataSource(app, Uri.parse("https://example.invalid/next.mp4"));
        Endpoint.bound = null;
        Endpoint next = prepare();
        assertNotSame(e, next);
        assertNull(raw.getPrepareFailure());
        assertEquals(0, raw.getLastErrorCode());
        assertNull(next.config);
        e.ready.onPrepared();
        e.error.onError(failure);
        e.complete.onCompletion();
        next.ready.onPrepared();
        await(() -> events.contains("ready"));
        assertEquals(2, events.size());
    }

    @Test public void managerFactoryMapsOpaqueTrackIdsToVendorIndexesAndClearsThemOnStop() throws Exception {
        PlaybackEngine session = manager.sessionFactory().create(app);
        try {
            TrackSelection selection = session.capability(TrackSelection.class);
            session.select(new PlaybackItem("one", URL), 0, false);
            await(() -> Endpoint.bound != null);
            Endpoint e = Endpoint.bound;
            TrackInfo second = new TrackInfo();
            second.index = 18;
            second.mType = TrackInfo.Type.TYPE_AUDIO;
            second.audioLang = "fr";
            // The vendor setter appends to the inventory. Supply a fresh two-track source.
            MediaInfo audioOnly = new MediaInfo();
            audioOnly.setTrackInfos(new TrackInfo[]{e.audio, second});
            e.inventory = audioOnly;
            e.ready.onPrepared();
            await(() -> selection.tracks().size() == 2);
            TrackSelection.Track target = selection.tracks().get(1);
            assertEquals("fr", target.language);
            assertFalse(target.selected);
            assertFalse(selection.auto(TrackSelection.AUDIO));
            assertTrue(selection.select(target.id));
            await(() -> e.selection == second.index && selection.tracks().get(1).selected);
            assertFalse(selection.tracks().get(0).selected);
            assertFalse(e.playing);
            session.stop();
            assertTrue(selection.tracks().isEmpty());
            assertFalse(selection.select(target.id));
            await(() -> e.releases == 1);
        } finally { session.release(); }
    }

    @Test public void overrideExtensionForwardsThroughManagerToStagedContentItem() throws Exception {
        android.net.Uri picked = android.net.Uri.parse("content://picker/override");
        byte[] bytes = {1, 2, 3, 4};
        Shadows.shadowOf(app.getContentResolver()).registerInputStreamSupplier(picked,
            () -> new java.io.ByteArrayInputStream(bytes));
        GSYModel model = new GSYModel(picked.toString(), null, false, 1f, false, null, ".m3u8");
        manager.setPlayerInitSuccessListener((player, selected) -> raw = (AliMediaPlayer) player);
        manager.initVideoPlayer(app, message(model), Collections.emptyList(), null);
        assertEquals(".m3u8", getOverrideExtension(raw));
        Endpoint endpoint = prepare();
        assertTrue(endpoint.source.getUri().endsWith(".m3u8"));
        java.io.File staged = new java.io.File(endpoint.source.getUri());
        assertArrayEquals(bytes, java.nio.file.Files.readAllBytes(staged.toPath()));
        raw.release();
        await(() -> endpoint.releases == 1 && !staged.exists());
    }

    private static String getOverrideExtension(AliMediaPlayer player) throws Exception {
        java.lang.reflect.Field field = AliMediaPlayer.class.getDeclaredField("mOverrideExtension");
        field.setAccessible(true);
        return (String) field.get(player);
    }

    @Test public void reinitializingAReusableManagerClosesThePreviousBinding() throws Exception {
        configure();
        AliMediaPlayer first = raw;
        Endpoint e = prepare();
        manager.setPlayerInitSuccessListener(null);
        manager.initVideoPlayer(app, message(new GSYModel("https://example.invalid/second.mp4",
            null, false, 1f, false, null, null)), null, null);
        await(() -> e.releases == 1);
        assertFalse(first.isPlayable());
        assertNull(first.mInternalPlayer);
        assertNotSame(first, manager.getMediaPlayer());
        e.ready.onPrepared();
        e.complete.onCompletion();
        Shadows.shadowOf(Looper.getMainLooper()).idle();
        assertTrue(events.isEmpty());
    }
}
