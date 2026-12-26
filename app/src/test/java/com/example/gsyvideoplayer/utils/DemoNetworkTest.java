package com.example.gsyvideoplayer.utils;

import android.net.Uri;

import androidx.media3.datasource.DataSource;
import androidx.media3.datasource.DataSpec;
import androidx.media3.datasource.DefaultHttpDataSource;
import androidx.media3.datasource.HttpDataSource;

import com.example.gsyvideoplayer.GSYApplication;

import org.junit.Test;
import org.junit.runner.RunWith;
import org.robolectric.RobolectricTestRunner;
import org.robolectric.annotation.Config;

import java.io.BufferedReader;
import java.io.InputStreamReader;
import java.net.InetAddress;
import java.net.ServerSocket;
import java.net.Socket;
import java.nio.charset.StandardCharsets;
import java.util.Collections;
import java.util.HashMap;
import java.util.Locale;
import java.util.Map;
import java.util.concurrent.FutureTask;
import java.util.concurrent.TimeUnit;

import tv.danmaku.ijk.media.exo2.ExoSourceManager;

import static org.junit.Assert.*;

/** 16.0.0：验证 app 实际安装的拦截器和 Media3 的 Range 请求，不访问外网。 */
@RunWith(RobolectricTestRunner.class)
@Config(sdk = 33, application = GSYApplication.class, manifest = Config.NONE)
public class DemoNetworkTest {
    private HttpDataSource.Factory factory(Map<String, String> headers) {
        return (HttpDataSource.Factory) ExoSourceManager.getExoMediaSourceInterceptListener()
                .getHttpDataSourceFactory("gsy-test", null, 3000, 3000, headers, false);
    }

    @Test public void noHeadersUsesPlatformValidatingMedia3Transport() {
        assertEquals(DefaultHttpDataSource.class, factory(null).createDataSource().getClass());
    }

    @Test public void rangeAndHeadersSurviveButRedirectControlIsNotAnHttpHeader() throws Exception {
        Map<String, String> headers = new HashMap<>();
        headers.put("X-Fixture", "sample");
        headers.put("allowCrossProtocolRedirects", "false");
        DataSource source = factory(headers).createDataSource();
        headers.clear();
        assertTrue(requestHeaders(source).contains("x-fixture: sample"));
    }

    @Test public void alreadyCreatedSourcesObserveReplacedAndClearedDefaultsOnEveryOpen() throws Exception {
        HttpDataSource.Factory factory = factory(Collections.singletonMap("X-Fixture", "first"));
        DataSource reused = factory.createDataSource();
        DataSource createdBeforeUpdate = factory.createDataSource();
        assertTrue(requestHeaders(reused).contains("x-fixture: first"));

        Map<String, String> replacement = new HashMap<>();
        replacement.put("X-Fixture", "second");
        replacement.put("AllowCrossProtocolRedirects", "true");
        assertSame(factory, factory.setDefaultRequestProperties(replacement));
        assertEquals(2, replacement.size());
        replacement.clear();
        for (DataSource source : new DataSource[]{reused, createdBeforeUpdate}) {
            String sent = requestHeaders(source);
            assertTrue(sent.contains("x-fixture: second"));
            assertFalse(sent.contains("x-fixture: first"));
        }

        factory.setDefaultRequestProperties(Collections.emptyMap());
        assertFalse(requestHeaders(reused).contains("x-fixture:"));
        assertFalse(requestHeaders(createdBeforeUpdate).contains("x-fixture:"));
    }

    private String requestHeaders(DataSource source) throws Exception {
        try (ServerSocket server = new ServerSocket(0, 1, InetAddress.getByName("127.0.0.1"))) {
            server.setSoTimeout(5000);
            FutureTask<String> request = new FutureTask<>(() -> {
                try (Socket peer = server.accept()) {
                    peer.setSoTimeout(5000);
                    BufferedReader reader = new BufferedReader(new InputStreamReader(
                            peer.getInputStream(), StandardCharsets.US_ASCII));
                    StringBuilder all = new StringBuilder();
                    String line;
                    while ((line = reader.readLine()) != null && !line.isEmpty()) {
                        all.append(line).append('\n');
                    }
                    peer.getOutputStream().write(("HTTP/1.1 206 Partial Content\r\n"
                            + "Content-Range: bytes 2-3/4\r\nContent-Length: 2\r\n"
                            + "Connection: close\r\n\r\nok").getBytes(StandardCharsets.US_ASCII));
                    return all.toString().toLowerCase(Locale.ROOT);
                }
            });
            new Thread(request, "demo-loopback").start();
            try {
                DataSpec spec = new DataSpec.Builder()
                        .setUri(Uri.parse("http://127.0.0.1:" + server.getLocalPort() + "/test"))
                        .setPosition(2).setLength(2).build();
                assertEquals(2, source.open(spec));
                byte[] body = new byte[2];
                int read = 0;
                while (read < 2) {
                    int count = source.read(body, read, 2 - read);
                    assertTrue(count > 0);
                    read += count;
                }
                assertArrayEquals(new byte[]{'o', 'k'}, body);
            } finally {
                source.close();
            }
            String sent = request.get(5, TimeUnit.SECONDS);
            assertTrue(sent.contains("range: bytes=2-3"));
            assertTrue(sent.contains("user-agent: gsy-test"));
            assertFalse(sent.contains("allowcrossprotocolredirects"));
            return sent;
        }
    }
}
