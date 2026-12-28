package com.shuyu.gsyvideoplayer.ali;

import android.content.Context;
import android.net.Uri;
import android.os.Looper;
import com.aliyun.player.AliPlayer;
import com.aliyun.player.AliPlayerFactory;
import com.aliyun.player.IPlayer;
import com.aliyun.player.bean.ErrorCode;
import com.aliyun.player.bean.ErrorInfo;
import com.aliyun.player.source.UrlSource;
import com.shuyu.gsyvideoplayer.core.engine.PlaybackSourceResolver.Source;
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
import java.io.ByteArrayInputStream;
import java.io.File;
import java.io.FileOutputStream;
import java.io.IOException;
import java.lang.reflect.Proxy;
import java.nio.file.Files;
import java.util.Collections;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.concurrent.TimeUnit;
import java.util.function.BooleanSupplier;
import java.util.zip.ZipEntry;
import java.util.zip.ZipOutputStream;
import org.robolectric.util.ReflectionHelpers;
import static org.junit.Assert.*;

@RunWith(RobolectricTestRunner.class)
@Config(sdk = 33, shadows = AliPlaybackEngineTest.Vendor.class)
public class AliPlaybackEngineTest {
    @Implements(value = AliPlayerFactory.class, isInAndroidSdk = false)
    public static class Vendor {
        static volatile Vendor last;
        volatile boolean auto = true, started, released, fileOnRelease;
        volatile String url;
        volatile float volume;
        volatile IPlayer.SeekMode seekMode;
        IPlayer.OnPreparedListener ready;
        IPlayer.OnStateChangedListener state;
        IPlayer.OnErrorListener error;
        @Implementation protected static void __staticInitializer__() {}
        @Implementation protected static AliPlayer createAliPlayer(Context app) {
            Vendor v = new Vendor();
            return (AliPlayer) Proxy.newProxyInstance(AliPlayer.class.getClassLoader(),
                new Class<?>[]{AliPlayer.class}, (proxy, method, args) -> {
                    switch (method.getName()) {
                        case "setAutoPlay": v.auto = (boolean) args[0]; break;
                        case "setVolume": v.volume = (float) args[0]; break;
                        case "setOnErrorListener": v.error = (IPlayer.OnErrorListener) args[0]; break;
                        case "setOnPreparedListener": v.ready = (IPlayer.OnPreparedListener) args[0]; break;
                        case "setOnStateChangedListener": v.state = (IPlayer.OnStateChangedListener) args[0]; break;
                        case "setDataSource": v.url = ((UrlSource) args[0]).getUri(); break;
                        case "prepare": last = v; break;
                        case "getDuration": return 5000L; // The fixture is a seekable VOD.
                        case "seekTo": v.seekMode = (IPlayer.SeekMode) args[1]; break;
                        case "start": v.started = true; v.state.onStateChanged(IPlayer.started); break;
                        case "pause": v.started = false; v.state.onStateChanged(IPlayer.paused); break;
                        case "release":
                            v.fileOnRelease = v.url != null && new File(v.url).isFile();
                            v.released = true;
                            break;
                    }
                    Class<?> ret = method.getReturnType();
                    if (ret == long.class) return 0L;
                    if (ret == int.class) return 0;
                    if (ret == boolean.class) return false;
                    if (ret == float.class) return 0f;
                    return null;
                });
        }
    }

    private static void await(BooleanSupplier done) throws Exception {
        long limit = System.nanoTime() + TimeUnit.SECONDS.toNanos(8);
        do {
            Shadows.shadowOf(Looper.getMainLooper()).idle();
            if (done.getAsBoolean()) return;
            Thread.sleep(2);
        } while (System.nanoTime() < limit);
        fail("AliPlayer event timeout");
    }

    @Test public void licenseClassificationExcludesPlaybackCredentialsAndUnknownErrors() {
        for (ErrorCode code : new ErrorCode[]{ErrorCode.LICENSE_ERROR_INVALID,
                ErrorCode.PREMIUM_LICENSE_ERROR_INVALID, ErrorCode.ERROR_FORMAT_PREMIUM_INVALID,
                ErrorCode.ERROR_MEDIALOADER_PREMIUM_INVALID, ErrorCode.LICENSE_ERROR_UNKNOWN}) {
            assertTrue(new AliPlaybackException(code.getValue()).isLicenseError());
        }
        assertFalse(new AliPlaybackException(ErrorCode.ERROR_PLAYAUTH_WRONG.getValue()).isLicenseError());
        assertFalse(new AliPlaybackException(ErrorCode.ERROR_LOADING_TIMEOUT.getValue()).isLicenseError());
        assertFalse(new AliPlaybackException(-1).isLicenseError());
    }

    @Test public void vendorFailureExposesTheNumericCodeWithoutMessageOrExtras() throws Exception {
        AliPlaybackEngine engine = new AliPlaybackEngine(RuntimeEnvironment.getApplication());
        Throwable[] failure = {null};
        engine.setListener(new PlaybackEngine.Listener() {
            @Override public void onError(PlaybackItem item, Throwable cause, boolean preload) {
                assertSame(Looper.getMainLooper(), Looper.myLooper());
                failure[0] = cause;
            }
        });
        try {
            PlaybackItem item = new PlaybackItem("clip", "https://example.invalid/video.mp4");
            Vendor.last = null;
            engine.select(item, 0, true);
            await(() -> Vendor.last != null);
            Vendor first = Vendor.last;
            ErrorInfo error = new ErrorInfo();
            error.setCode(ErrorCode.LICENSE_ERROR_INVALID);
            error.setMsg("private diagnostic");
            error.setExtra("private metadata");
            first.error.onError(error);
            await(() -> failure[0] != null);
            AliPlaybackException exception = (AliPlaybackException) failure[0];
            assertEquals(1342242816, exception.getCode());
            assertEquals("AliPlayer error 1342242816", exception.getMessage());
            assertEquals(ErrorCode.LICENSE_ERROR_INVALID.getValue(), exception.what());
            assertEquals(0, exception.extra());
            assertTrue(exception.isLicenseError());
            assertNull(exception.getCause());
            assertTrue(first.released);
            failure[0] = null;
            engine.select(item, 0, true);
            await(() -> Vendor.last != first);
            first.error.onError(error);
            Vendor.last.error.onError(null);
            await(() -> failure[0] != null);
            assertEquals(-1, ((AliPlaybackException) failure[0]).getCode());
            assertEquals("AliPlayer error -1", failure[0].getMessage());
        } finally { engine.release(); }
    }

    @Test public void customResourceKeepsItsLeaseAndFileUntilVendorRelease() throws Exception {
        Context app = RuntimeEnvironment.getApplication();
        Uri resource = Uri.parse("android.resource://" + app.getPackageName() + "/raw/clip");
        byte[] clip = {9, 8, 7, 6};
        Shadows.shadowOf(app.getContentResolver()).registerInputStreamSupplier(resource,
            () -> new ByteArrayInputStream(clip));
        AtomicInteger closed = new AtomicInteger();
        AliPlaybackEngine engine = new AliPlaybackEngine(app, (context, request) -> {
            assertNotSame(Looper.getMainLooper(), Looper.myLooper());
            return new Source(resource.toString(), Collections.singletonMap("X-Test", "private"), closed::incrementAndGet);
        });
        engine.setListener(new PlaybackEngine.Listener() {
            @Override public void onError(PlaybackItem item, Throwable cause, boolean preload) {
                throw new AssertionError(cause);
            }
        });
        try {
            Vendor.last = null;
            engine.select(new PlaybackItem("clip", "https://example.invalid/movie.mp4"), 0, false);
            await(() -> Vendor.last != null);
            Vendor first = Vendor.last;
            File local = new File(first.url);
            assertEquals(app.getCacheDir(), local.getParentFile());
            assertArrayEquals(clip, Files.readAllBytes(local.toPath()));
            assertEquals(0, closed.get());
            engine.stop();
            await(() -> closed.get() == 1);
            assertTrue(first.fileOnRelease);
            assertFalse(local.exists());
        } finally { engine.release(); }
    }

    @Test public void defaultAndOfflineResourceCopiesDoNotShareOrDeleteOneAnother() throws Exception {
        Context app = RuntimeEnvironment.getApplication();
        Uri raw = Uri.parse("android.resource://" + app.getPackageName() + "/raw/demo");
        Shadows.shadowOf(app.getContentResolver()).registerInputStreamSupplier(raw,
            () -> new ByteArrayInputStream(new byte[]{11, 22}));
        AliSourceResolver resolver = new AliSourceResolver(AliSourceResolver.defaults());
        PlaybackItem item = new PlaybackItem.Builder("clip", raw.toString()).offlineOnly(true).build();
        try (Source first = resolver.resolve(app, item); Source second = resolver.resolve(app, item)) {
            assertNotEquals(first.url, second.url);
            first.close();
            assertFalse(new File(first.url).exists());
            assertTrue(new File(second.url).isFile());
        }
    }

    @Test public void compressedAssetsUseTheSamePrivateCopyLifecycle() throws Exception {
        Context app = RuntimeEnvironment.getApplication();
        File apk = File.createTempFile("fixture", ".apk", app.getCacheDir());
        byte[] clip = {3, 4, 5};
        try (ZipOutputStream zip = new ZipOutputStream(new FileOutputStream(apk))) {
            zip.putNextEntry(new ZipEntry("assets/clips/demo.mp4"));
            zip.write(clip);
            zip.closeEntry();
        }
        ReflectionHelpers.callInstanceMethod(app.getAssets(), "addAssetPath",
            ReflectionHelpers.ClassParameter.from(String.class, apk.getAbsolutePath()));
        AliSourceResolver resolver = new AliSourceResolver(AliSourceResolver.defaults());
        for (String prefix : new String[]{"assets://", "asset:///", "file:///android_asset/"}) {
            File copy;
            try (Source source = resolver.resolve(app, new PlaybackItem("asset", prefix + "clips/demo.mp4"))) {
                copy = new File(source.url);
                assertTrue(copy.getName().endsWith(".mp4"));
                assertArrayEquals(clip, Files.readAllBytes(copy.toPath()));
            }
            assertFalse(copy.exists());
        }
    }

    @Test public void rejectsForeignResourcesAndTraversalButNeverCopiesContentProviders() throws Exception {
        Context app = RuntimeEnvironment.getApplication();
        AliSourceResolver resolver = new AliSourceResolver(AliSourceResolver.defaults());
        for (String url : new String[]{"android.resource://foreign.example/raw/movie", "asset:///../evil.mp4",
                "assets://clips/%2E%2E/evil.mp4", "file:///android_asset/../evil.mp4"}) {
            assertThrows(IOException.class, () -> resolver.resolve(app, new PlaybackItem("blocked", url)));
        }
        for (String url : new String[]{"content://provider/huge", "https://example.invalid/live.m3u8",
                "/private/local.mp4", "file:///private/local.mp4"}) {
            try (Source direct = resolver.resolve(app, new PlaybackItem("direct", url))) {
                assertEquals(url, direct.url);
            }
        }
    }

    @Test public void optedInContentIsPrivateAndRemovedOnRelease() throws Exception {
        Context app = RuntimeEnvironment.getApplication();
        Uri uri = Uri.parse("content://provider/picked");
        Shadows.shadowOf(app.getContentResolver()).registerInputStreamSupplier(uri,
            () -> new ByteArrayInputStream(new byte[]{1, 2, 3}));
        AliSourceResolver resolver = new AliSourceResolver(AliSourceResolver.defaults(), true);
        File staged;
        try (Source src = resolver.resolve(app, new PlaybackItem("picked", uri.toString()))) {
            staged = new File(src.url);
            assertEquals(app.getCacheDir().getCanonicalFile(), staged.getParentFile().getCanonicalFile());
            assertArrayEquals(new byte[]{1, 2, 3}, Files.readAllBytes(staged.toPath()));
        }
        assertFalse(staged.exists());
    }

    @Test public void brokenResourceClosesLeaseAndClearsPartialFile() throws Exception {
        Context app = RuntimeEnvironment.getApplication();
        Uri raw = Uri.parse("android.resource://" + app.getPackageName() + "/raw/broken");
        Shadows.shadowOf(app.getContentResolver()).registerInputStreamSupplier(raw,
            () -> new ByteArrayInputStream(new byte[]{1}) {
                @Override public void close() throws IOException { throw new IOException("Source closed with error"); }
            });
        AtomicInteger closed = new AtomicInteger();
        AliSourceResolver resolver = new AliSourceResolver((context, request) ->
            new Source(raw.toString(), null, closed::incrementAndGet));
        assertThrows(IOException.class, () -> resolver.resolve(app, new PlaybackItem("broken", raw.toString())));
        assertEquals(1, closed.get());
        assertArrayEquals(new String[0], app.getCacheDir().list((dir, name) -> name.startsWith("gsy-ali-")));
    }

    @Test public void lateStartedFromVendorThreadCannotUndoPauseOrAffectReplacement() throws Exception {
        AliPlaybackEngine engine = new AliPlaybackEngine(RuntimeEnvironment.getApplication());
        PlaybackItem item = new PlaybackItem("clip", "https://example.invalid/video.mp4");
        try {
            Vendor.last = null;
            engine.select(item, 0, true);
            await(() -> Vendor.last != null);
            Vendor previous = Vendor.last;
            previous.ready.onPrepared();
            await(engine::isPlaying);
            engine.setPlayWhenReady(false);
            await(() -> !previous.started && !engine.isPlaying());
            Thread callback = new Thread(() -> previous.state.onStateChanged(IPlayer.started));
            callback.start();
            callback.join();
            engine.setPlayWhenReady(false);
            engine.seekTo(200);
            await(() -> previous.seekMode == IPlayer.SeekMode.Accurate);
            assertFalse(engine.isPlaying());
            engine.select(item, 1, false);
            await(() -> Vendor.last != previous);
            Vendor active = Vendor.last;
            Thread late = new Thread(() -> {
                previous.state.onStateChanged(IPlayer.started);
                active.ready.onPrepared();
            });
            late.start();
            late.join();
            await(() -> engine.getDuration() == 5000);
            assertFalse(engine.isPlaying());
            assertFalse(active.started);
        } finally { engine.release(); }
    }

    @Test public void delayedVendorPreparedCannotResurrectAStoppedSelection() throws Exception {
        AliPlaybackEngine engine = new AliPlaybackEngine(RuntimeEnvironment.getApplication());
        engine.setListener(new PlaybackEngine.Listener() {
            @Override public void onError(PlaybackItem item, Throwable cause, boolean preload) {
                throw new AssertionError(cause);
            }
        });
        PlaybackItem item = new PlaybackItem("clip", "https://example.invalid/video.mp4");
        try {
            Vendor.last = null;
            engine.select(item, 0, true);
            await(() -> Vendor.last != null);
            Vendor previous = Vendor.last;
            engine.stop();
            engine.setVolume(.25f, .75f);
            engine.setMuted(true);
            engine.select(item, 0, true);
            await(() -> Vendor.last != previous);
            assertTrue(previous.released);
            previous.ready.onPrepared();
            Vendor active = Vendor.last;
            assertFalse(active.auto);
            active.ready.onPrepared();
            await(engine::isPlaying);
            assertFalse(previous.started);
            assertEquals(0, active.volume, 0);
            engine.setMuted(false);
            await(() -> active.volume == .5f);
            engine.setPlayWhenReady(false);
            await(() -> !active.started);
            engine.seekTo(2000);
            await(() -> active.seekMode == IPlayer.SeekMode.Accurate);
            assertFalse(active.started);
        } finally { engine.release(); }
        await(() -> Vendor.last.released);
    }
}
