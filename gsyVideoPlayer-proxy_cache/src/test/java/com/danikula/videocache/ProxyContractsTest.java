package com.danikula.videocache;

import com.danikula.videocache.file.FileCache;
import com.danikula.videocache.file.FileNameGenerator;
import org.junit.Rule;
import org.junit.Test;
import org.junit.rules.TemporaryFolder;

import java.io.File;
import java.io.IOException;
import java.io.RandomAccessFile;
import java.net.URL;
import java.util.HashMap;
import java.util.Map;
import java.util.concurrent.atomic.AtomicInteger;

import static org.junit.Assert.*;

public class ProxyContractsTest {
    @Rule public TemporaryFolder directory = new TemporaryFolder();

    @Test public void cacheSpansTheSignedIntegerBoundary() throws Exception {
        File media = new File(directory.getRoot(), "test");
        try (RandomAccessFile temp = new RandomAccessFile(media + ".download", "rw")) {
            temp.setLength((1L << 31) - 1);
        }
        FileCache cache = new FileCache(media);
        try {
            cache.append(new byte[]{2, 3}, 2);
            assertEquals((1L << 31) + 1, cache.available());
            byte[] bytes = new byte[1];
            assertEquals(1, cache.read(bytes, 1L << 31, 1));
            assertEquals(3, bytes[0]);
        } finally {
            cache.close();
        }
    }

    @Test public void requestScopeSurvivesHeaderChangesAndReconnects() {
        String url = "https://example.test/video";
        Map<String, String> headers = new HashMap<>();
        headers.put("X-Example", "first");
        ProxyRequest first = new ProxyRequest(url, headers);
        headers.put("X-Example", "second");
        ProxyRequest second = new ProxyRequest(url, headers);
        assertEquals("first", first.addHeaders(url).get("X-Example"));
        assertEquals("second", second.addHeaders(url).get("X-Example"));
        assertNotEquals(first.key(), second.key());
        assertNotEquals(first.fileName(u -> "a"), second.fileName(u -> "a"));
        assertFalse(first.key().contains("first"));
        assertEquals(second.key(), new ProxyRequest(url, headers).key());
        assertThrows(UnsupportedOperationException.class, () -> first.addHeaders(url).clear());
    }

    @Test public void customNamingReceivesOriginalUrlOnlyOnce() {
        String url = "https://example.test/raw.mp4";
        Map<String, String> headers = new HashMap<>();
        headers.put("X-Sample", "first");
        ProxyRequest request = new ProxyRequest(url, headers);
        AtomicInteger names = new AtomicInteger();
        FileNameGenerator custom = input -> {
            assertEquals(url, input);
            names.incrementAndGet();
            return "custom.mp4";
        };
        String first = request.fileName(custom);
        assertTrue(first.endsWith("-custom.mp4"));
        assertEquals(first, request.fileName(custom));
        assertEquals(1, names.get());
        assertThrows(IllegalArgumentException.class, () -> request.fileName(value -> "../outside"));
    }

    @Test public void evictionWaitsForWriterAndEveryReader() throws Exception {
        File file = new File(directory.getRoot(), "media");
        FileCache writer = new FileCache(file);
        try {
            writer.append(new byte[]{42}, 1);
            assertFalse(FileCache.deleteIfIdle(writer.file));
            assertThrows(ProxyCacheException.class, () -> new FileCache(file));
            assertFalse(FileCache.isKnownComplete(file));
            writer.complete();
            assertTrue(FileCache.isKnownComplete(file));
            assertFalse(FileCache.deleteIfIdle(writer.file));
        } finally {
            writer.close();
        }
        FileCache.Lease first = FileCache.retainIfComplete(file);
        FileCache.Lease last = FileCache.retainIfComplete(file);
        first.close();
        first.close();
        assertFalse(FileCache.deleteIfIdle(file));
        last.close();
        assertTrue(FileCache.deleteIfIdle(file));
        assertFalse(FileCache.isKnownComplete(file));
        assertFalse(FileCache.refreshCompletion(file));
    }

    @Test public void crossOriginRedirectCannotInheritRequestHeaders() throws Exception {
        URL start = new URL("https://example.test/a");
        assertTrue(HttpUrlSource.sameOrigin(start, new URL("https://example.test:443/b")));
        assertFalse(HttpUrlSource.sameOrigin(start, new URL("https://cdn.example.test/a")));
        assertFalse(HttpUrlSource.sameOrigin(start, new URL("http://example.test/a")));
        assertFalse(HttpUrlSource.sameOrigin(start, new URL("https://example.test:8443/a")));
    }

    @Test public void validatesOpenEndedRangeAndStrongVersionBeforeAppend() throws IOException {
        assertEquals(2147483650L, ResponseRange.total("bytes 2147483648-2147483649/2147483650", 2147483648L, 2));
        assertEquals(10, ResponseRange.total("bytes 4-9/10", 4, -1));
        assertThrows(IOException.class, () -> ResponseRange.total("bytes 3-9/10", 4, 7));
        assertThrows(IOException.class, () -> ResponseRange.total("bytes 4-9/10", 4, 5));
        assertThrows(IOException.class, () -> ResponseRange.total("bytes */10", 10, 0));
        assertTrue(ResponseRange.canResume("\"v1\"", "\"v1\""));
        assertFalse(ResponseRange.canResume("\"v1\"", "\"v2\""));
        assertFalse(ResponseRange.canResume("W/\"v1\"", "W/\"v1\""));
        assertFalse(ResponseRange.canResume(null, null));
        assertFalse(ResponseRange.canResume("\"a\", \"b\"", "\"a\", \"b\""));
        assertThrows(IOException.class, () -> ResponseRange.parse("bytes 0-9223372036854775807/*", 0, -1, true));
        GetRequest bounded = new GetRequest("GET /video HTTP/1.1\nRANGE: bytes=2147483648-2147483650\n");
        assertEquals(2147483648L, bounded.rangeOffset);
        assertEquals(2147483650L, bounded.rangeEnd);

        // 16.0.0: server-capped 206 chunks and unknown-total ranges are valid when Content-Length matches.
        ResponseRange.Range capped = ResponseRange.parse("bytes 0-2/6", 0, 3, true);
        assertEquals(6L, capped.total);
        assertEquals(2L, capped.end);
        ResponseRange.Range unknownTotal = ResponseRange.parse("bytes 0-3/*", 0, 4, true);
        assertEquals(-1L, unknownTotal.total);
        assertEquals(3L, unknownTotal.end);
    }

    @Test public void nullHeadersAreFilteredWithoutCrashing() {
        Map<String, String> headers = new HashMap<>();
        headers.put("Authorization", null);
        headers.put(null, "ignored");
        headers.put("X-Ok", "yes");
        ProxyRequest request = new ProxyRequest("https://example.test/video", headers);
        assertEquals(1, request.addHeaders("https://example.test/video").size());
        assertEquals("yes", request.addHeaders("https://example.test/video").get("X-Ok"));
    }

    @Test(timeout = 3000) public void eofIsNotProofOfCacheIntegrity() throws Exception {
        verifyEof(-1, false);
        verifyEof(5, false);
        verifyEof(4, true);
    }

    private void verifyEof(long reported, boolean expectedComplete) throws Exception {
        ByteArraySource source = new ByteArraySource(new byte[]{11, 12, 13, 14}) {
            @Override public long length() { return reported; }
        };
        ByteArrayCache memory = new ByteArrayCache();
        AtomicInteger completions = new AtomicInteger();
        ProxyCache cache = new ProxyCache(source, memory) {
            @Override protected void onCachePercentsAvailableChanged(int percent) {
                if (percent == 100) completions.incrementAndGet();
            }
        };
        try {
            byte[] output = new byte[3];
            assertEquals(2, cache.read(output, 2, output.length));
            assertArrayEquals(new byte[]{13, 14, 0}, output);
            if (reported > 4) assertThrows(ProxyCacheException.class, () -> cache.read(output, 4, 3));
            else assertEquals(-1, cache.read(output, 4, output.length));
            assertEquals(expectedComplete, memory.isCompleted());
            assertEquals(expectedComplete ? 1 : 0, completions.get());
        } finally {
            cache.shutdown();
        }
    }
}
