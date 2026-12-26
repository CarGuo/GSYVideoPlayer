package com.example.gsyvideoplayer.utils;

import android.app.Application;
import android.content.Context;
import android.net.Uri;

import com.danikula.videocache.HttpProxyCacheServer;
import com.danikula.videocache.ProxyRequest;
import com.shuyu.gsyvideoplayer.cache.ProxyCacheManager;
import com.shuyu.gsyvideoplayer.cache.ProxyCacheManager.SharedSubscription;

import org.junit.Rule;
import org.junit.Test;
import org.junit.rules.TemporaryFolder;
import org.junit.runner.RunWith;
import org.robolectric.RobolectricTestRunner;
import org.robolectric.RuntimeEnvironment;
import org.robolectric.annotation.Config;

import java.io.BufferedReader;
import java.io.ByteArrayOutputStream;
import java.io.File;
import java.io.InputStream;
import java.io.InputStreamReader;
import java.io.OutputStream;
import java.lang.reflect.Proxy;
import java.net.HttpURLConnection;
import java.net.InetAddress;
import java.net.ServerSocket;
import java.net.Socket;
import java.net.URL;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.util.Collections;
import java.util.Locale;
import java.util.Map;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicReference;

import tv.danmaku.ijk.media.player.IMediaPlayer;

import static org.junit.Assert.*;

/** 16.0.0：真实回环代理共用一个上游连接，预取和播放不能互相关闭或争写缓存。 */
@RunWith(RobolectricTestRunner.class)
@Config(sdk = 33, application = Application.class, manifest = Config.NONE)
public class SharedPrefetchTest {
    @Rule public TemporaryFolder directory = new TemporaryFolder();
    private final Context app = RuntimeEnvironment.getApplication();
    private final Map<String, String> headers = Collections.singletonMap("X-Fixture", "same");

    @Test public void closingOneRouteTwiceCannotReleaseSiblingOrExternalOwner() throws Exception {
        File root = directory.getRoot();
        HttpProxyCacheServer external = ProxyCacheManager.getProxy(app, root);
        try (Origin origin = new Origin();
             SharedSubscription first = origin.subscribe(root);
             SharedSubscription second = origin.subscribe(root)) {
            URL one = new URL(first.getPlaybackUrl());
            URL two = new URL(second.getPlaybackUrl());
            assertEquals(one.getPort(), two.getPort());
            assertNotEquals(one.getPath(), two.getPath());
            origin.finish.countDown();
            assertArrayEquals(origin.body, read(two));
            assertTrue(second.isCached());
            first.close();
            first.close();
            awaitRemoved(one);
            assertArrayEquals(origin.body, read(two));
            second.close();
            awaitRemoved(two);
            assertFalse(external.isShutdown());
            origin.served.get(5, TimeUnit.SECONDS);
        } finally {
            external.shutdown();
        }
    }

    @Test public void cancellingPrefetchDuringPlaybackKeepsOneWriterAndAllPlaybackBytes() throws Exception {
        File root = directory.getRoot();
        ProxyCacheManager playback = new ProxyCacheManager();
        try (Origin origin = new Origin(); SharedSubscription prefetch = origin.subscribe(root)) {
            try {
                AtomicReference<Uri> bound = new AtomicReference<>();
                IMediaPlayer player = (IMediaPlayer) Proxy.newProxyInstance(IMediaPlayer.class.getClassLoader(),
                        new Class<?>[]{IMediaPlayer.class}, (proxy, method, args) -> {
                            if (method.getName().equals("setDataSource")) {
                                bound.set((Uri) args[1]);
                                assertTrue(((Map<?, ?>) args[2]).isEmpty());
                            }
                            return null;
                        });
                playback.doCacheLogic(app, player, origin.url, headers, root);
                URL play = new URL(bound.get().toString());
                URL warm = new URL(prefetch.getPlaybackUrl());
                assertEquals(play.getPort(), warm.getPort());
                assertNotEquals(play.getPath(), warm.getPath());

                // Neither reader can finish until the origin releases the second half.
                HttpURLConnection connection = connect(warm);
                try (InputStream preview = connection.getInputStream()) {
                    assertEquals(origin.body[0] & 255, preview.read());
                    CountDownLatch reading = new CountDownLatch(1);
                    Future<byte[]> playing = origin.io.submit(() -> read(play, reading));
                    assertTrue(reading.await(5, TimeUnit.SECONDS));
                    assertFalse(prefetch.isCached());
                    assertFalse(playing.isDone());
                    connection.disconnect();
                    prefetch.close();
                    prefetch.close();
                    awaitRemoved(warm);
                    origin.finish.countDown();
                    assertArrayEquals(origin.body, playing.get(5, TimeUnit.SECONDS));
                } finally {
                    connection.disconnect();
                }
                origin.served.get(5, TimeUnit.SECONDS);
                try (SharedSubscription hit = origin.subscribe(root)) {
                    assertTrue(hit.isCached());
                    Uri file = Uri.parse(hit.getPlaybackUrl());
                    assertEquals("file", file.getScheme());
                    assertArrayEquals(origin.body, Files.readAllBytes(new File(file.getPath()).toPath()));
                }
            } finally {
                playback.release();
            }
        }
    }

    private static HttpURLConnection connect(URL route) throws Exception {
        HttpURLConnection connection = (HttpURLConnection) route.openConnection();
        connection.setConnectTimeout(3000);
        connection.setReadTimeout(5000);
        return connection;
    }

    private static byte[] read(URL route) throws Exception {
        return read(route, new CountDownLatch(0));
    }

    private static byte[] read(URL route, CountDownLatch reading) throws Exception {
        HttpURLConnection connection = connect(route);
        try (InputStream input = connection.getInputStream()) {
            ByteArrayOutputStream bytes = new ByteArrayOutputStream();
            byte[] buffer = new byte[8192];
            int n;
            while ((n = input.read(buffer)) != -1) {
                bytes.write(buffer, 0, n);
                reading.countDown();
            }
            return bytes.toByteArray();
        } finally {
            connection.disconnect();
        }
    }

    // Removed routes produce EOF, whereas a dead server rejects the socket itself.
    private static void awaitRemoved(URL route) throws Exception {
        for (int i = 0; i < 100; i++) {
            try (Socket socket = new Socket(route.getHost(), route.getPort())) {
                socket.setSoTimeout(3000);
                socket.getOutputStream().write(("GET " + route.getPath() + " HTTP/1.1\r\n"
                        + "Range: bytes=0-0\r\nConnection: close\r\n\r\n").getBytes(StandardCharsets.US_ASCII));
                if (socket.getInputStream().read() == -1) return;
            }
            Thread.sleep(10);
        }
        fail("closed route still registered");
    }

    /** Only one upstream request can be served. A second writer cannot complete the test. */
    private final class Origin implements AutoCloseable {
        final ServerSocket server;
        final String url;
        final byte[] body = new byte[256 * 1024];
        final CountDownLatch finish = new CountDownLatch(1);
        final ExecutorService io = Executors.newFixedThreadPool(2);
        final Future<?> served;

        Origin() throws Exception {
            for (int i = 0; i < body.length; i++) body[i] = (byte) (i * 17 + i / 4096);
            server = new ServerSocket(0, 4, InetAddress.getByName("localhost"));
            server.setSoTimeout(5000);
            url = "http://localhost:" + server.getLocalPort() + "/movie.mp4";
            served = io.submit(() -> {
                try (Socket peer = server.accept()) {
                    peer.setSoTimeout(5000);
                    BufferedReader in = new BufferedReader(new InputStreamReader(
                            peer.getInputStream(), StandardCharsets.US_ASCII));
                    boolean headerSeen = false;
                    String line;
                    while ((line = in.readLine()) != null && !line.isEmpty()) {
                        if (line.toLowerCase(Locale.ROOT).equals("x-fixture: same")) headerSeen = true;
                    }
                    assertTrue(headerSeen);
                    OutputStream out = peer.getOutputStream();
                    out.write(("HTTP/1.1 200 OK\r\nContent-Type: video/mp4\r\nContent-Length: "
                            + body.length + "\r\nConnection: close\r\n\r\n").getBytes(StandardCharsets.US_ASCII));
                    out.write(body, 0, body.length / 2);
                    out.flush();
                    assertTrue(finish.await(10, TimeUnit.SECONDS));
                    out.write(body, body.length / 2, body.length / 2);
                }
                return null;
            });
        }

        SharedSubscription subscribe(File root) {
            return ProxyCacheManager.subscribe(app, root, new ProxyRequest(url, headers), null);
        }

        @Override public void close() throws Exception {
            finish.countDown();
            server.close();
            io.shutdownNow();
        }
    }
}
