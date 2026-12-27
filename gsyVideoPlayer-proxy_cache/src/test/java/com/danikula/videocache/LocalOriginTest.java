package com.danikula.videocache;

import com.danikula.videocache.file.FileCache;
import com.danikula.videocache.file.UnlimitedDiskUsage;
import com.danikula.videocache.headers.EmptyHeadersInjector;
import com.danikula.videocache.sourcestorage.SourceInfoStorageFactory;
import com.danikula.videocache.sourcestorage.SourceInfoStorage;

import org.junit.Rule;
import org.junit.Test;
import org.junit.rules.TemporaryFolder;

import java.io.BufferedReader;
import java.io.ByteArrayOutputStream;
import java.io.OutputStream;
import java.io.DataOutputStream;
import java.io.File;
import java.io.FileOutputStream;
import java.io.InputStreamReader;
import java.net.InetAddress;
import java.net.ServerSocket;
import java.net.Socket;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import java.util.concurrent.TimeUnit;

import static org.junit.Assert.*;

/** Real HTTP framing against a loopback-only origin, without an Android device or remote service. */
public class LocalOriginTest {
    @Rule public TemporaryFolder directory = new TemporaryFolder();
    private static final String FRESH = "200 OK\r\nContent-Length: 6\r\nETag: \"v2\"\r\n\r\nUVWXYZ";
    private static final String TAIL = "206 Partial Content\r\nContent-Range: bytes 3-5/6\r\nContent-Length: 3\r\n";

    @Test public void lruKeepsResumableValidatorAndEvictsItWithItsPartial() throws Exception {
        File partial = directory.newFile("clip.download");
        File validator = directory.newFile("clip.download.etag");
        File newest = directory.newFile("next");
        assertTrue(validator.setLastModified(1000L));
        assertTrue(partial.setLastModified(2000L));
        for (int limit : new int[]{2, 1}) {
            java.util.concurrent.CountDownLatch scanned = new java.util.concurrent.CountDownLatch(1);
            new com.danikula.videocache.file.TotalCountLruDiskUsage(limit) {
                @Override protected boolean accept(File file, long size, int count) {
                    if (file.equals(newest)) scanned.countDown();
                    return super.accept(file, size, count);
                }
            }.touch(newest);
            assertTrue(scanned.await(5, TimeUnit.SECONDS));
            assertEquals(limit == 2, partial.exists());
            assertEquals(limit == 2, validator.exists());
            assertTrue(newest.exists());
        }
    }

    @Test(timeout = 10000) public void matchingVersionResumesFromTheSavedOffset() throws Exception {
        List<String> requests = transfer("ABCDEF", TAIL + "ETag: \"v1\"\r\n\r\nDEF");
        assertTrue(requests.get(0).contains("Range: bytes=3-"));
        assertTrue(requests.get(0).contains("If-Range: \"v1\""));
    }

    @Test(timeout = 10000) public void ignoredRangeRestartsAndNeverAppendsASecondPrefix() throws Exception {
        transfer("UVWXYZ", FRESH);
    }

    @Test(timeout = 10000) public void changedVersionCausesOneFreshRequest() throws Exception {
        List<String> requests = transfer("UVWXYZ", TAIL + "ETag: \"v2\"\r\n\r\nXYZ", FRESH);
        assertFalse(requests.get(1).contains("Range:"));
    }

    @Test(timeout = 10000) public void rejectedRangeDoesNotCommitTheOldPrefix() throws Exception {
        transfer("UVWXYZ", "416 Range Not Satisfiable\r\nContent-Range: bytes */3\r\nContent-Length: 0\r\n\r\n", FRESH);
    }

    @Test(timeout = 10000) public void serverCappedSlicesContinueSeamlessly() throws Exception {
        ExecutorService worker = Executors.newSingleThreadExecutor();
        try (ServerSocket server = new ServerSocket(0, 8, InetAddress.getByName("127.0.0.1"))) {
            server.setSoTimeout(4000);
            String[] responses = {
                "206 Partial Content\r\nContent-Range: bytes 0-2/6\r\nContent-Length: 3\r\nETag: \"v1\"\r\n\r\nABC",
                "206 Partial Content\r\nContent-Range: bytes 3-5/6\r\nContent-Length: 3\r\nETag: \"v1\"\r\n\r\nDEF"
            };
            Future<Integer> served = worker.submit(() -> {
                for (String response : responses) {
                    try (Socket client = server.accept()) {
                        client.setSoTimeout(4000);
                        BufferedReader reader = new BufferedReader(new InputStreamReader(
                            client.getInputStream(), StandardCharsets.US_ASCII));
                        while (true) {
                            String line = reader.readLine();
                            if (line == null || line.isEmpty()) break;
                        }
                        client.getOutputStream().write(("HTTP/1.1 " + response).getBytes(StandardCharsets.US_ASCII));
                    }
                }
                return responses.length;
            });
            String url = "http://127.0.0.1:" + server.getLocalPort() + "/sliced";
            HttpUrlSource source = new HttpUrlSource(url, new SourceInfoStorage() {
                @Override public SourceInfo get(String u) { return new SourceInfo(u, 6, "video/mp4"); }
                @Override public void put(String u, SourceInfo info) {}
                @Override public void release() {}
            }, null, null);
            FileCache file = new FileCache(new File(directory.newFolder(), "sliced"));
            ProxyCache cache = new ProxyCache(source, file);
            try {
                source.prepareCache(file);
                byte[] out = new byte[6];
                int offset = 0;
                while (offset < out.length) {
                    byte[] chunk = new byte[out.length - offset];
                    int n = cache.read(chunk, offset, chunk.length);
                    assertTrue(n > 0);
                    System.arraycopy(chunk, 0, out, offset, n);
                    offset += n;
                }
                assertEquals(-1, cache.read(new byte[1], 6, 1));
                assertArrayEquals("ABCDEF".getBytes(StandardCharsets.US_ASCII), out);
                assertEquals(2, (int) served.get(4, TimeUnit.SECONDS));
            } finally {
                cache.shutdown();
            }
        } finally {
            worker.shutdownNow();
        }
    }

    @Test(timeout = 10000) public void clientIdleGuardKeepsProxyAliveWhileSubscribed() throws Exception {
        assertTrue(ResponseRange.canResume("\"v1\"", "\"v1\""));
        for (boolean interrupted : new boolean[]{false, true}) {
            String full = "200 OK\r\nContent-Length: 6\r\n\r\nABCDEF";
            try (Origin origin = new Origin(interrupted
                ? new String[]{"200 OK\r\nContent-Length: 6\r\n\r\nABC", full} : new String[]{full})) {
                HttpProxyCacheServerClients clients = origin.clients;
                assertFalse(clients.idle());
                HttpProxyCache first = clients.begin();
                if (interrupted) {
                    // A second reservation still owns the failing instance.
                    clients.reserve();
                    assertThrows(ProxyCacheException.class, () -> origin.get(""));
                    assertSame(first, clients.begin());
                    clients.finish();
                    assertTrue(first.isStopped());
                    assertNotSame(first, clients.begin());
                }
                assertEquals("ABCDEF", origin.get(""));
                HttpProxyCache healthy = clients.begin();
                assertEquals("CDE", origin.get("2-4"));
                assertSame(healthy, clients.begin());
                assertEquals(interrupted ? 2 : 1, origin.requests().size());
                clients.unsubscribe(null);
                assertTrue(clients.idle());
                assertTrue(healthy.isStopped());
                clients.subscribe(null);
                assertNotSame(healthy, clients.begin());
            }
        }
    }

    @Test(timeout = 10000) public void changedSameLengthSeekNeverMixesTwoRepresentations() throws Exception {
        String prefix = "200 OK\r\nContent-Length: 8\r\nETag: \"v1\"\r\n\r\nABC";
        String other = "206 Partial Content\r\nContent-Range: bytes 5-7/8\r\nContent-Length: 3\r\nETag: \"v2\"\r\n\r\nXYZ";
        try (Origin origin = new Origin(prefix, other)) {
            assertEquals("ABC", origin.get("0-2"));
            assertEquals("FGH", origin.get("5-7"));
            assertEquals("FGH", origin.get("5-7"));
            String seek = origin.requests().get(1);
            assertTrue(seek.contains("If-Range: \"v1\""));
            assertTrue(seek.contains("Range: bytes=5-"));
        }
    }

    @Test(timeout = 10000) public void chunkedSlicesNeedExactLengthsAndProofOfEnd() throws Exception {
        for (String total : new String[]{"6", "*"}) {
            String first = chunk("0-2/" + total, "ABC");
            String last = chunk("3-5/" + total, "DEF");
            try (Origin origin = new Origin(total.equals("*")
                ? new String[]{first, last, "416 Range Not Satisfiable\r\nContent-Range: bytes */6\r\nContent-Length: 0\r\n\r\n"}
                : new String[]{first, last})) {
                assertEquals("ABCDEF", origin.get(""));
                assertTrue(origin.file.isFile());
                assertEquals("EF", origin.get("4-"));
                List<String> requests = origin.requests();
                assertTrue(requests.get(1).contains("Range: bytes=3-"));
                if (total.equals("*")) assertTrue(requests.get(2).contains("Range: bytes=6-"));
            }
        }
        try (Origin origin = new Origin(chunk("0-2/*", "ABC"), chunk("3-5/6", "DEF"))) {
            assertEquals("ABCDEF", origin.get(""));
            assertTrue(origin.file.isFile());
        }
    }

    @Test(timeout = 10000) public void malformedContinuationNeverCommits() throws Exception {
        String first = chunk("0-2/*", "ABC");
        for (String last : new String[]{chunk("3-5/6", "DE"), chunk("3-5/6", "DEFG"),
            chunk("0-2/*", "ABC"), chunk("3-5/6", "XYZ").replace("v1", "v2"),
            "416 Range Not Satisfiable\r\nContent-Range: bytes */9\r\nContent-Length: 0\r\n\r\n"}) {
            try (Origin origin = new Origin(first, last)) {
                assertThrows(ProxyCacheException.class, () -> origin.get(""));
                assertFalse(origin.file.exists());
            }
        }
    }

    private static String chunk(String interval, String data) {
        return "206 Partial Content\r\nContent-Range: bytes " + interval
            + "\r\nTransfer-Encoding: chunked\r\nETag: \"v1\"\r\n\r\n"
            + Integer.toHexString(data.length()) + "\r\n" + data + "\r\n0\r\n\r\n";
    }

    // 16.0.0: real loopback origin. Hold the first seek response open until
    // the second request arrives to deterministically interleave both reads.
    private final class Origin implements AutoCloseable {
        final ServerSocket server;
        final HttpProxyCacheServerClients clients;
        final File file;
        final ExecutorService worker = Executors.newSingleThreadExecutor();
        final Future<List<String>> served;

        Origin(String... responses) throws Exception {
            server = new ServerSocket(0, 8, InetAddress.getByName("127.0.0.1"));
            server.setSoTimeout(4000);
            String url = "http://127.0.0.1:" + server.getLocalPort() + "/media";
            file = new File(directory.newFolder(), "video");
            Config config = new Config(file.getParentFile(), u -> "video", new UnlimitedDiskUsage(),
                SourceInfoStorageFactory.newEmptySourceInfoStorage(), new EmptyHeadersInjector(), null, null);
            clients = new HttpProxyCacheServerClients(new ProxyRequest(url, null), config);
            clients.subscribe(null);
            served = worker.submit(() -> {
                List<String> result = new ArrayList<>();
                Socket prefix = null;
                try {
                    for (String response : responses) {
                        Socket client = server.accept();
                        try {
                            client.setSoTimeout(4000);
                            BufferedReader in = new BufferedReader(new InputStreamReader(
                                client.getInputStream(), StandardCharsets.US_ASCII));
                            StringBuilder headers = new StringBuilder();
                            String line;
                            while ((line = in.readLine()) != null && !line.isEmpty()) headers.append(line).append('\n');
                            result.add(headers.toString());
                            client.getOutputStream().write(("HTTP/1.1 " + response).getBytes(StandardCharsets.US_ASCII));
                            if (response.contains("Content-Length: 8\r\n")) prefix = client;
                        } finally {
                            if (prefix != client) client.close();
                        }
                    }
                    if (prefix != null) prefix.getOutputStream().write("DEFGH".getBytes(StandardCharsets.US_ASCII));
                } finally {
                    if (prefix != null) prefix.close();
                }
                return result;
            });
        }

        List<String> requests() throws Exception {
            return served.get(4, TimeUnit.SECONDS);
        }

        String get(String range) throws Exception {
            clients.reserve();
            ByteArrayOutputStream bytes = new ByteArrayOutputStream();
            String headers = range.isEmpty() ? "" : "Range: bytes=" + range + "\r\n";
            try (Socket socket = new Socket() {
                @Override public OutputStream getOutputStream() { return bytes; }
            }) {
                clients.processRequest(new GetRequest("GET /media HTTP/1.1\r\n" + headers + "\r\n"), socket);
                return bytes.toString("US-ASCII").split("\r\n\r\n", 2)[1];
            } finally {
                clients.finish();
            }
        }

        @Override public void close() throws Exception {
            clients.unsubscribe(null);
            clients.shutdown();
            server.close();
            worker.shutdownNow();
        }
    }

    // Post-15.0.0: the final write, file rename and EOF can race the consumer wake-up.
    @Test(timeout = 30000) public void finalBlockSurvivesConcurrentCompletion() throws Exception {
        for (int i = 0; i < 32; i++) {
            transfer("UVWXYZ", FRESH);
        }
    }

    private List<String> transfer(String expected, String... responses) throws Exception {
        ExecutorService worker = Executors.newSingleThreadExecutor();
        try (ServerSocket server = new ServerSocket(0, 8, InetAddress.getByName("127.0.0.1"))) {
            server.setSoTimeout(4000);
            Future<List<String>> requests = worker.submit(() -> {
                List<String> result = new ArrayList<>();
                for (String response : responses) {
                    try (Socket client = server.accept()) {
                        client.setSoTimeout(4000);
                        BufferedReader reader = new BufferedReader(new InputStreamReader(
                            client.getInputStream(), StandardCharsets.US_ASCII));
                        StringBuilder headers = new StringBuilder();
                        String line;
                        while ((line = reader.readLine()) != null && !line.isEmpty()) headers.append(line).append('\n');
                        result.add(headers.toString());
                        client.getOutputStream().write(("HTTP/1.1 " + response).getBytes(StandardCharsets.US_ASCII));
                    }
                }
                return result;
            });
            String url = "http://127.0.0.1:" + server.getLocalPort() + "/media";
            HttpUrlSource source = new HttpUrlSource(url, new SourceInfoStorage() {
                @Override public SourceInfo get(String url) { return new SourceInfo(url, 6, "video/mp4"); }
                @Override public void put(String url, SourceInfo info) {}
                @Override public void release() {}
            }, null, null);
            FileCache file = new FileCache(new File(directory.newFolder(), "media"));
            file.append(new byte[]{65, 66, 67}, 3);
            try (DataOutputStream tag = new DataOutputStream(new FileOutputStream(file.file + ".etag"))) {
                tag.writeUTF("\"v1\"");
            }
            ProxyCache cache = new ProxyCache(source, file);
            try {
                source.prepareCache(file);
                byte[] result = new byte[6];
                int offset = 0;
                while (offset < result.length) {
                    byte[] block = new byte[result.length - offset];
                    int count = cache.read(block, offset, block.length);
                    assertTrue(count > 0);
                    System.arraycopy(block, 0, result, offset, count);
                    offset += count;
                }
                assertEquals(-1, cache.read(new byte[1], result.length, 1));
                assertTrue(file.isCompleted());
                assertArrayEquals(expected.getBytes(StandardCharsets.US_ASCII), result);
                return requests.get(4, TimeUnit.SECONDS);
            } finally {
                cache.shutdown();
            }
        } finally {
            worker.shutdownNow();
        }
    }
}
