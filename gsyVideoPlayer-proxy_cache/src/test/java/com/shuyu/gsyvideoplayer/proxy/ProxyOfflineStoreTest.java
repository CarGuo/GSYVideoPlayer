package com.shuyu.gsyvideoplayer.proxy;

import android.content.Context;
import android.os.CancellationSignal;
import android.os.OperationCanceledException;

import com.danikula.videocache.file.FileCache;
import com.shuyu.gsyvideoplayer.core.OfflineMediaStore.Status;
import com.shuyu.gsyvideoplayer.core.PlaybackItem;
import com.shuyu.gsyvideoplayer.core.engine.PlaybackSourceResolver.Source;

import org.junit.After;
import org.junit.Rule;
import org.junit.Test;
import org.junit.rules.TemporaryFolder;
import org.junit.runner.RunWith;
import org.robolectric.RobolectricTestRunner;
import org.robolectric.RuntimeEnvironment;
import org.robolectric.annotation.Config;

import java.io.BufferedReader;
import java.io.File;
import java.io.InputStreamReader;
import java.io.OutputStream;
import java.net.InetAddress;
import java.net.ServerSocket;
import java.net.Socket;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.util.Collections;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import java.util.concurrent.TimeUnit;

import static org.junit.Assert.*;

/** 17.0.0. Exercise the real proxy, the offline lease and async decoder disposal together. */
@RunWith(RobolectricTestRunner.class)
@Config(sdk = 33, manifest = Config.NONE)
public final class ProxyOfflineStoreTest {
    @Rule public final TemporaryFolder folder = new TemporaryFolder();
    private final Context app = RuntimeEnvironment.getApplication();
    private final ExecutorService work = Executors.newFixedThreadPool(2);
    private final ProxyOfflineStore store = new ProxyOfflineStore();
    private final ProxyPlaybackSourceResolver resolver = new ProxyPlaybackSourceResolver();

    @After public void close() { work.shutdownNow(); }

    private PlaybackItem item(String url, String profile, boolean offline) {
        return new PlaybackItem.Builder("demo", url).cache(true).cacheDir(folder.getRoot())
            .headers(Collections.singletonMap("X-Profile", profile)).offlineOnly(offline).build();
    }

    @Test public void realDownloadSurvivesOriginShutdownAndRemovalWaitsForTheDecoder() throws Exception {
        byte[] movie = new byte[120013];
        for (int i = 0; i < movie.length; i++) movie[i] = (byte) i;
        String url;
        try (ServerSocket server = new ServerSocket(0, 1, InetAddress.getByName("127.0.0.1"))) {
            url = "http://127.0.0.1:" + server.getLocalPort() + "/test.mp4";
            Future<Boolean> read = work.submit(() -> {
                try (Socket client = server.accept()) {
                    client.setSoTimeout(5000);
                    BufferedReader lines = new BufferedReader(new InputStreamReader(client.getInputStream(),
                        StandardCharsets.US_ASCII));
                    boolean profile = false;
                    String line;
                    while ((line = lines.readLine()) != null && !line.isEmpty()) {
                        if ("X-Profile: alice".equalsIgnoreCase(line)) profile = true;
                    }
                    OutputStream out = client.getOutputStream();
                    out.write(("HTTP/1.1 200 OK\r\nContent-Type: video/mp4\r\nContent-Length: " + movie.length
                        + "\r\nETag: \"sample\"\r\nConnection: close\r\n\r\n").getBytes(StandardCharsets.US_ASCII));
                    out.write(movie);
                    out.flush();
                    return profile;
                }
            });
            work.submit(() -> {
                PlaybackItem request = item(url, "alice", false);
                assertEquals(Status.MISSING, store.inspect(app, request));
                long[] progress = {0};
                store.download(app, request, new CancellationSignal(), (bytes, total) -> {
                    assertEquals(movie.length, total);
                    assertTrue(progress[0] < bytes);
                    progress[0] = bytes;
                });
                assertEquals(movie.length, progress[0]);
                return null;
            }).get(12, TimeUnit.SECONDS);
            assertTrue(read.get(5, TimeUnit.SECONDS));
        }
        PlaybackItem local = item(url, "alice", true);
        File target = ProxyPlaybackSourceResolver.target(app, local);
        assertArrayEquals(movie, Files.readAllBytes(target.toPath()));
        assertEquals(Status.READY, work.submit(() -> store.inspect(app, local)).get(3, TimeUnit.SECONDS));
        assertEquals(Status.MISSING, work.submit(() -> store.inspect(app, item(url, "bob", true)))
            .get(3, TimeUnit.SECONDS));
        try (Source active = resolver.resolve(app, local)) {
            assertTrue(active.cacheHit);
            assertTrue(active.headers.isEmpty());
            assertFalse(FileCache.removeRequestIfIdle(target, 0));
            CountDownLatch started = new CountDownLatch(1);
            Future<Status> removed = work.submit(() -> {
                started.countDown();
                store.remove(app, local);
                return store.inspect(app, local);
            });
            assertTrue(started.await(3, TimeUnit.SECONDS));
            assertThrows(java.util.concurrent.TimeoutException.class, () -> removed.get(60, TimeUnit.MILLISECONDS));
            active.close();
            assertEquals(Status.MISSING, removed.get(3, TimeUnit.SECONDS));
        }
    }

    @Test public void cancellationAndPartialBytesNeverProduceAHit() throws Exception {
        PlaybackItem request = item("https://example.invalid/clip.mp4", "alice", false);
        CancellationSignal cancelled = new CancellationSignal();
        cancelled.cancel();
        assertThrows(OperationCanceledException.class, () -> store.download(app, request, cancelled,
            (bytes, total) -> fail("Cancelled before transfer")));
        assertThrows(IllegalStateException.class, () -> store.inspect(app, request));
        File target = ProxyPlaybackSourceResolver.target(app, request);
        Files.createDirectories(target.getParentFile().toPath());
        File partial = new File(target + ".download"), validator = new File(partial + ".etag");
        Files.write(partial.toPath(), new byte[]{1, 2});
        Files.write(validator.toPath(), new byte[]{3});
        work.submit(() -> {
            assertEquals(Status.PARTIAL, store.inspect(app, request));
            store.remove(app, request);
            assertFalse(partial.exists());
            assertFalse(validator.exists());
            assertEquals(Status.MISSING, store.inspect(app, request));
            return null;
        }).get(3, TimeUnit.SECONDS);
    }
}
