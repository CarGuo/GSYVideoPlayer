package com.shuyu.gsyvideoplayer.cache;

import android.app.Application;
import android.content.Context;
import android.net.Uri;

import com.danikula.videocache.file.FileCache;
import com.danikula.videocache.file.Md5FileNameGenerator;
import com.shuyu.gsyvideoplayer.model.GSYModel;

import org.junit.Rule;
import org.junit.Test;
import org.junit.rules.TemporaryFolder;
import org.junit.runner.RunWith;
import org.robolectric.RobolectricTestRunner;
import org.robolectric.RuntimeEnvironment;
import org.robolectric.annotation.Config;

import java.io.File;
import java.io.IOException;
import java.lang.reflect.Proxy;
import java.nio.file.Files;
import java.util.Collections;
import java.util.Map;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.concurrent.atomic.AtomicReference;

import tv.danmaku.ijk.media.player.IMediaPlayer;

import static org.junit.Assert.*;

/** 16.0.0: legacy reuse must not inherit another playback's route, headers or cancellation. */
@RunWith(RobolectricTestRunner.class)
@Config(sdk = 33, application = Application.class, manifest = Config.NONE)
public class ProxyCacheOwnershipTest {
    private static final String MOVIE = "https://media.test/movie.mp4";
    private static final String NEXT = "https://media.test/next.mp4";
    private static final Map<String, String> A = Collections.singletonMap("X-Fixture", "a");
    private static final Map<String, String> B = Collections.singletonMap("X-Fixture", "b");

    @Rule public TemporaryFolder directory = new TemporaryFolder();
    private final Context app = RuntimeEnvironment.getApplication();
    private final AtomicReference<Uri> assigned = new AtomicReference<>();
    private final IMediaPlayer player = (IMediaPlayer) Proxy.newProxyInstance(IMediaPlayer.class.getClassLoader(),
            new Class<?>[]{IMediaPlayer.class}, (proxy, method, args) -> {
                if ("setDataSource".equals(method.getName())) assigned.set((Uri) args[1]);
                return null;
            });

    private File cached(File root, String url, Map<String, String> headers) throws IOException {
        File file = new File(ProxyCacheManager.cacheFilePath(app, root, url, headers));
        Files.createDirectories(file.getParentFile().toPath());
        Files.write(file.toPath(), new byte[]{1, 2, 3});
        return file;
    }

    private void bind(ProxyCacheManager manager, File root, String url, Map<String, String> headers, File expected) {
        assigned.set(null);
        manager.doCacheLogic(app, player, url, headers, root);
        assertEquals(Uri.fromFile(expected), assigned.get());
        assertTrue(manager.hadCached());
        assertFalse("Active route lost its lease", FileCache.deleteIfIdle(expected));
    }

    @Test public void singletonRebindsByUrlHeadersAndDirectoryAndCanReopen() throws Exception {
        ProxyCacheManager manager = ProxyCacheManager.instance();
        File root = directory.getRoot();
        File second = directory.newFolder();
        File first = cached(root, MOVIE, A);
        try {
            bind(manager, root, MOVIE, A, first);
            bind(manager, root, MOVIE, B, cached(root, MOVIE, B));
            bind(manager, root, MOVIE, null, cached(root, MOVIE, null));
            bind(manager, root, NEXT, null, cached(root, NEXT, null));
            bind(manager, second, NEXT, null, cached(second, NEXT, null));
            manager.release();
            manager.release();
            assertFalse(manager.hadCached());
            bind(ProxyCacheManager.instance(), root, MOVIE, A, first);
        } finally {
            manager.release();
        }
    }

    @Test public void preparedRouteIsConsumedOnceAndOnlyForMatchingInputs() throws Exception {
        ProxyCacheManager manager = new ProxyCacheManager();
        File root = directory.getRoot();
        File first = cached(root, MOVIE, A);
        File second = cached(root, MOVIE, B);
        AtomicInteger opens = new AtomicInteger();
        ProxyCacheManager.setFileNameGenerator(url -> {
            assertFalse(Thread.holdsLock(manager));
            opens.incrementAndGet();
            return new Md5FileNameGenerator().generate(url);
        });
        try {
            manager.prepareCache(app, new GSYModel(MOVIE, A, false, 1f, true, root, null));
            bind(manager, root, MOVIE, A, first);
            assertEquals(1, opens.get());
            bind(manager, root, MOVIE, A, first);
            assertEquals(2, opens.get());

            ProxyCacheManager changed = new ProxyCacheManager();
            try {
                changed.prepareCache(app, new GSYModel(MOVIE, A, false, 1f, true, root, null));
                bind(changed, root, MOVIE, B, second);
            } finally {
                changed.release();
            }
            ProxyCacheManager adaptive = new ProxyCacheManager();
            try {
                adaptive.prepareCache(app, new GSYModel(MOVIE, A, false, 1f, true, root, "m3u8"));
                adaptive.doCacheLogic(app, player, MOVIE, A, root);
                assertEquals(Uri.parse(MOVIE), assigned.get());
                assertFalse(adaptive.hadCached());
            } finally {
                adaptive.release();
            }
        } finally {
            manager.release();
            ProxyCacheManager.clearFileNameGenerator();
        }
    }

    @Test public void previousPlayerFailureCannotReleaseItsReplacement() throws Exception {
        ProxyCacheManager manager = new ProxyCacheManager();
        File root = directory.getRoot();
        File old = cached(root, MOVIE, A);
        File current = cached(root, NEXT, B);
        IMediaPlayer failing = (IMediaPlayer) Proxy.newProxyInstance(IMediaPlayer.class.getClassLoader(),
                new Class<?>[]{IMediaPlayer.class}, (proxy, method, args) -> {
                    if ("setDataSource".equals(method.getName())) {
                        assertFalse(Thread.holdsLock(manager));
                        assertEquals(Uri.fromFile(old), args[1]);
                        bind(manager, root, NEXT, B, current);
                        throw new IOException("old player failed");
                    }
                    return null;
                });
        try {
            IllegalStateException error = assertThrows(IllegalStateException.class,
                    () -> manager.doCacheLogic(app, failing, MOVIE, A, root));
            assertTrue(error.getCause() instanceof IOException);
            assertTrue(manager.hadCached());
            assertFalse(FileCache.deleteIfIdle(current));
        } finally {
            manager.release();
        }
    }

    @Test public void cancelledWorkerCannotReplaceOrReleaseTheNextBinding() throws Exception {
        ProxyCacheManager manager = new ProxyCacheManager();
        File root = directory.getRoot();
        File stale = cached(root, MOVIE, A);
        File current = cached(root, NEXT, B);
        CountDownLatch started = new CountDownLatch(1);
        CountDownLatch resume = new CountDownLatch(1);
        ExecutorService worker = Executors.newSingleThreadExecutor();
        ProxyCacheManager.setFileNameGenerator(url -> {
            if (MOVIE.equals(url)) {
                started.countDown();
                try {
                    assertTrue(resume.await(5, TimeUnit.SECONDS));
                } catch (InterruptedException interrupted) {
                    throw new AssertionError(interrupted);
                }
            }
            return new Md5FileNameGenerator().generate(url);
        });
        try {
            GSYModel old = new GSYModel(MOVIE, A, false, 1f, true, root, null);
            Future<?> cancelled = worker.submit(() ->
                    assertThrows(IllegalStateException.class, () -> manager.prepareCache(app, old)));
            assertTrue(started.await(5, TimeUnit.SECONDS));
            manager.release();
            bind(manager, root, NEXT, B, current);
            resume.countDown();
            cancelled.get(5, TimeUnit.SECONDS);
            assertThrows(IllegalStateException.class, () -> manager.prepareCache(app, old));
            assertTrue(manager.hadCached());
            assertFalse(FileCache.deleteIfIdle(current));
            long deadline = System.nanoTime() + TimeUnit.SECONDS.toNanos(3);
            while (!FileCache.deleteIfIdle(stale) && System.nanoTime() < deadline) Thread.sleep(5);
            assertFalse("Cancelled worker leaked a lease", stale.exists());
        } finally {
            resume.countDown();
            worker.shutdownNow();
            manager.release();
            ProxyCacheManager.clearFileNameGenerator();
        }
    }
}
