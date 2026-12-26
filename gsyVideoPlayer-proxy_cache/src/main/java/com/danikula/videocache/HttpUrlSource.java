package com.danikula.videocache;

import static com.danikula.videocache.Preconditions.checkNotNull;
import static com.danikula.videocache.ProxyCacheUtils.DEFAULT_BUFFER_SIZE;

import androidx.annotation.NonNull;

import com.danikula.videocache.file.FileCache;
import com.danikula.videocache.headers.EmptyHeadersInjector;
import com.danikula.videocache.headers.HeaderInjector;
import com.danikula.videocache.sourcestorage.SourceInfoStorage;
import com.danikula.videocache.sourcestorage.SourceInfoStorageFactory;

import java.io.BufferedInputStream;
import java.io.DataInputStream;
import java.io.DataOutputStream;
import java.io.File;
import java.io.FileInputStream;
import java.io.FileOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.io.InterruptedIOException;
import java.net.HttpURLConnection;
import java.net.URL;
import java.security.GeneralSecurityException;
import java.util.Map;

import javax.net.ssl.HostnameVerifier;
import javax.net.ssl.HttpsURLConnection;
import javax.net.ssl.SSLContext;
import javax.net.ssl.TrustManager;

/** HTTP resource used by the local media proxy. */
public class HttpUrlSource implements Source {
    private static final int MAX_REDIRECTS = 5;
    private static final int TIMEOUT_MS = 10000;
    private final SourceInfoStorage storage;
    private final HeaderInjector injector;
    private final HostnameVerifier verifier;
    private final TrustManager[] trustManagers;
    private volatile SourceInfo info;
    private volatile HttpURLConnection connection;
    private volatile InputStream stream;
    private long preparedOffset = -1;
    private long currentOffset;
    private long currentRangeEnd = -1;
    private volatile String activeValidatorTag;
    private final boolean independentSeek;

    public HttpUrlSource(String url, HostnameVerifier verifier, TrustManager[] managers) {
        this(url, SourceInfoStorageFactory.newEmptySourceInfoStorage(), verifier, managers);
    }

    public HttpUrlSource(String url, SourceInfoStorage storage, HostnameVerifier verifier, TrustManager[] managers) {
        this(url, storage, new EmptyHeadersInjector(), verifier, managers);
    }

    public HttpUrlSource(String url, SourceInfoStorage storage, HeaderInjector injector,
                         HostnameVerifier verifier, TrustManager[] managers) {
        independentSeek = false;
        this.storage = checkNotNull(storage);
        this.injector = checkNotNull(injector);
        this.verifier = verifier;
        this.trustManagers = managers == null ? null : managers.clone();
        SourceInfo saved = storage.get(url);
        this.info = saved == null ? new SourceInfo(url, Integer.MIN_VALUE, null) : saved;
    }

    public HttpUrlSource(HttpUrlSource source) {
        // 16.0.0: an independent seek belongs to the already opened representation.
        // An equal content length alone does not establish identity.
        independentSeek = source.stream != null || source.activeValidatorTag != null;
        activeValidatorTag = source.activeValidatorTag;
        info = source.info;
        storage = source.storage;
        injector = source.injector;
        trustManagers = source.trustManagers;
        verifier = source.verifier;
    }

    boolean supportsIndependentSeek() {
        return activeValidatorTag != null;
    }

    @Override
    public synchronized long length() throws ProxyCacheException {
        if (info.length == Integer.MIN_VALUE) fetchContentInfo();
        return info.length;
    }

    // Post-15.0.0 N04: verify a saved prefix before making even its first byte
    // available. Only a strong entity tag authorizes appending a range response.
    void prepareCache(FileCache cache) throws ProxyCacheException {
        long offset = cache.available();
        File tagFile = new File(cache.file.getPath() + ".etag");
        String tag = null;
        if (offset > 0 && tagFile.isFile()) {
            try (DataInputStream input = new DataInputStream(new FileInputStream(tagFile))) {
                tag = input.readUTF();
            } catch (IOException ignored) {
                // An interrupted validator write cannot authorize reuse.
            }
        }
        if (!ResponseRange.canResume(tag, tag)) {
            if (offset > 0) cache.resetPartial();
            offset = 0;
            tag = null;
        }
        try {
            HttpURLConnection origin = connect(offset, tag);
            int status = origin.getResponseCode();
            String current = origin.getHeaderField("ETag");
            if (offset > 0 && (status == 416 || (status == 206 && !ResponseRange.canResume(tag, current)))) {
                close();
                origin = connect(0, null);
                status = origin.getResponseCode();
                current = origin.getHeaderField("ETag");
                if (status != 200 && status != 206) throw new IOException("Cannot restart media transfer");
                cache.resetPartial();
                offset = 0;
            }
            if (offset > 0 && status == 200) {
                cache.resetPartial();
                offset = 0;
            }
            accept(origin, offset, null, -1);
            if (offset == 0) {
                if (tagFile.exists() && !tagFile.delete()) throw new IOException("Cannot discard stale validator");
                if (ResponseRange.canResume(current, current)) {
                    try (DataOutputStream output = new DataOutputStream(new FileOutputStream(tagFile))) {
                        output.writeUTF(current);
                    }
                }
            }
            preparedOffset = offset;
        } catch (IOException error) {
            close();
            throw new ProxyCacheException("Cannot validate partial transfer", error);
        }
    }

    @Override
    public void open(long offset) throws ProxyCacheException {
        if (preparedOffset == offset && stream != null) {
            preparedOffset = -1;
            return;
        }
        try {
            String expected = independentSeek ? activeValidatorTag : null;
            long total = independentSeek ? info.length : -1;
            if (independentSeek && expected == null) throw new IOException("Unverifiable media seek");
            HttpURLConnection origin = connect(offset, expected);
            if (offset > 0 && origin.getResponseCode() == 200) {
                // Uncached seek against a server without Range support.
                accept(origin, 0, expected, total);
                InputStream input = stream;
                long remaining = offset;
                while (remaining > 0) {
                    long skipped = input.skip(remaining);
                    if (skipped == 0) {
                        if (input.read() < 0) throw new IOException("Read beyond media length");
                        skipped = 1;
                    }
                    remaining -= skipped;
                }
                currentOffset = offset;
            } else {
                accept(origin, offset, expected, total);
            }
        } catch (IOException e) {
            close();
            throw new ProxyCacheException("Cannot open media transfer", e);
        }
    }

    private void accept(HttpURLConnection origin, long offset, String expectedTag, long expectedTotal) throws IOException {
        int status = origin.getResponseCode();
        long length = ResponseRange.contentLength(origin.getHeaderField("Content-Length"));
        String etag = origin.getHeaderField("ETag");
        long total = length;
        long rangeEnd = -1;
        if (status == 206) {
            ResponseRange.Range range = ResponseRange.parse(origin.getHeaderField("Content-Range"), offset, length, true);
            total = range.total;
            rangeEnd = range.end;
        } else if (status != 200 || offset != 0) {
            throw new IOException("Unexpected HTTP status " + status);
        }
        if (expectedTag != null && !ResponseRange.canResume(expectedTag, etag)) {
            throw new IOException("Media validator changed");
        }
        if (expectedTotal >= 0) {
            if ((total >= 0 && total != expectedTotal) || rangeEnd >= expectedTotal) {
                throw new IOException("Media length changed");
            }
            total = expectedTotal;
        }
        stream = new BufferedInputStream(origin.getInputStream(), DEFAULT_BUFFER_SIZE);
        currentOffset = offset;
        currentRangeEnd = rangeEnd;
        activeValidatorTag = ResponseRange.canResume(etag, etag) ? etag : null;
        info = new SourceInfo(info.url, total, origin.getContentType());
        storage.put(info.url, info);
    }

    @Override
    public void close() throws ProxyCacheException {
        HttpURLConnection current = connection;
        InputStream input = stream;
        connection = null;
        stream = null;
        try {
            if (current != null) current.disconnect();
        } finally {
            ProxyCacheUtils.close(input);
        }
    }

    @Override
    public int read(byte[] buffer) throws ProxyCacheException {
        while (true) {
            InputStream input = stream;
            if (input == null) throw new ProxyCacheException("Closed media transfer");
            try {
                int count = input.read(buffer);
                if (count >= 0) {
                    if (currentRangeEnd >= 0 && count > currentRangeEnd + 1 - currentOffset) {
                        throw new IOException("Oversized range response");
                    }
                    currentOffset += count;
                    return count;
                }
                if (currentRangeEnd < 0) return -1;
                if (currentOffset != currentRangeEnd + 1) throw new IOException("Truncated range response");
                if (currentOffset == info.length) return -1;

                // 16.0.0: EOF of a capped 206 closes one slice only. With an
                // unknown total the next 206 or a matching 416 must confirm EOF.
                String tag = activeValidatorTag;
                if (tag == null) throw new IOException("Unverifiable range continuation");
                close();
                HttpURLConnection next = connect(currentOffset, tag);
                int status = next.getResponseCode();
                if (status == 416 && info.length < 0
                    && ResponseRange.confirmsEnd(next.getHeaderField("Content-Range"), currentOffset)) {
                    String responseTag = next.getHeaderField("ETag");
                    if (responseTag != null && !ResponseRange.canResume(tag, responseTag)) {
                        throw new IOException("Media validator changed");
                    }
                    info = new SourceInfo(info.url, currentOffset, info.mime);
                    storage.put(info.url, info);
                    return -1;
                }
                if (status != 206) throw new IOException("Unexpected slice continuation status");
                accept(next, currentOffset, tag, info.length);
            } catch (InterruptedIOException e) {
                throw new InterruptedProxyCacheException("Interrupted media transfer", e);
            } catch (IOException e) {
                throw new ProxyCacheException("Media read failed", e);
            }
        }
    }

    private void fetchContentInfo() throws ProxyCacheException {
        try {
            accept(connect(0, null), 0, null, -1);
        } catch (IOException e) {
            throw new ProxyCacheException("Cannot obtain media metadata", e);
        } finally {
            close();
        }
    }

    // Post-15.0.0 N10/N11: configure both timeouts for every request, including
    // reads and probes. Never weaken transport trust after an error or redirect.
    private HttpURLConnection connect(long offset, String tag) throws IOException {
        URL original = new URL(info.url);
        URL target = original;
        for (int hop = 0; hop <= MAX_REDIRECTS; hop++) {
            if (Thread.currentThread().isInterrupted()) throw new InterruptedIOException();
            if (!"http".equals(target.getProtocol()) && !"https".equals(target.getProtocol())) {
                throw new IOException("Unsupported media scheme");
            }
            HttpURLConnection request = (HttpURLConnection) target.openConnection();
            connection = request;
            request.setInstanceFollowRedirects(false);
            request.setConnectTimeout(TIMEOUT_MS);
            request.setReadTimeout(TIMEOUT_MS);
            if (request instanceof HttpsURLConnection) {
                HttpsURLConnection secure = (HttpsURLConnection) request;
                if (verifier != null) secure.setHostnameVerifier(verifier);
                if (trustManagers != null) {
                    try {
                        SSLContext context = SSLContext.getInstance("TLS");
                        context.init(null, trustManagers, null);
                        secure.setSSLSocketFactory(context.getSocketFactory());
                    } catch (GeneralSecurityException e) {
                        throw new IOException("Cannot configure TLS", e);
                    }
                }
            }
            if (sameOrigin(original, target)) {
                Map<String, String> headers = injector.addHeaders(target.toString());
                if (headers != null) {
                    for (Map.Entry<String, String> entry : headers.entrySet()) {
                        String key = entry.getKey();
                        if ("allowCrossProtocolRedirects".equals(key) || "Range".equalsIgnoreCase(key)
                            || "If-Range".equalsIgnoreCase(key)) continue;
                        request.setRequestProperty(key, entry.getValue());
                    }
                }
            }
            request.setRequestProperty("Accept-Encoding", "identity");
            if (offset > 0) request.setRequestProperty("Range", "bytes=" + offset + "-");
            if (offset > 0 && tag != null) request.setRequestProperty("If-Range", tag);
            int status = request.getResponseCode();
            if (status != 301 && status != 302 && status != 303 && status != 307 && status != 308) {
                return request;
            }
            String location = request.getHeaderField("Location");
            request.disconnect();
            if (location == null) throw new IOException("Missing redirect location");
            URL next = new URL(target, location);
            if ("https".equals(target.getProtocol()) && !"https".equals(next.getProtocol())) {
                throw new IOException("Refused insecure redirect");
            }
            target = next;
        }
        throw new IOException("Too many redirects");
    }

    static boolean sameOrigin(URL first, URL second) {
        return first.getProtocol().equalsIgnoreCase(second.getProtocol())
            && first.getHost().equalsIgnoreCase(second.getHost())
            && (first.getPort() == -1 ? first.getDefaultPort() : first.getPort())
                == (second.getPort() == -1 ? second.getDefaultPort() : second.getPort());
    }

    public synchronized String getMime() throws ProxyCacheException {
        if (info.length == Integer.MIN_VALUE) fetchContentInfo();
        return info.mime;
    }

    public String getUrl() {
        return info.url;
    }

    @NonNull
    @Override
    public String toString() {
        return "HttpUrlSource";
    }
}
