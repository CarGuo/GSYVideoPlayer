package com.danikula.videocache;

import com.danikula.videocache.file.FileNameGenerator;
import com.danikula.videocache.headers.HeaderInjector;

import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.util.Collections;
import java.util.Map;
import java.util.TreeMap;

/** Post-15.0.0 N01: freeze request headers before dispatch to any socket or reader thread. */
public final class ProxyRequest implements HeaderInjector {
    final String url;
    final String scope;
    private final Map<String, String> headers;
    private FileNameGenerator generatedBy;
    private String name;

    public ProxyRequest(String url, Map<String, String> headers) {
        this.url = Preconditions.checkNotNull(url);
        TreeMap<String, String> snapshot = new TreeMap<>();
        if (headers != null) {
            for (Map.Entry<String, String> entry : headers.entrySet()) {
                if (entry.getKey() != null && entry.getValue() != null) {
                    snapshot.put(entry.getKey(), entry.getValue());
                }
            }
        }
        this.headers = Collections.unmodifiableMap(snapshot);
        this.scope = snapshot.isEmpty() ? "" : fingerprint(snapshot);
    }

    @Override
    public Map<String, String> addHeaders(String url) {
        // HttpUrlSource additionally strips these across origins on redirects.
        return headers;
    }

    String key() {
        return scope + "|" + url;
    }

    public synchronized String fileName(FileNameGenerator generator) {
        if (generator == generatedBy && name != null) return name;
        // A custom generator always sees the original URL, once per subscription.
        String base = generator.generate(url);
        if (base == null || base.isEmpty() || base.contains("/") || base.equals(".") || base.equals("..")
            || base.endsWith(".download") || base.endsWith(".download.etag")) {
            throw new IllegalArgumentException("Invalid cache file name");
        }
        generatedBy = generator;
        name = scope.isEmpty() ? base : scope + "-" + base;
        return name;
    }

    private static String fingerprint(Map<String, String> headers) {
        try {
            MessageDigest digest = MessageDigest.getInstance("SHA-256");
            for (Map.Entry<String, String> entry : headers.entrySet()) {
                update(digest, entry.getKey());
                update(digest, entry.getValue());
            }
            char[] digits = "0123456789abcdef".toCharArray();
            StringBuilder key = new StringBuilder();
            for (byte b : digest.digest()) {
                key.append(digits[(b & 255) >>> 4]).append(digits[b & 15]);
            }
            return key.toString();
        } catch (NoSuchAlgorithmException impossible) {
            throw new AssertionError(impossible);
        }
    }

    private static void update(MessageDigest digest, String value) {
        byte[] bytes = value.getBytes(StandardCharsets.UTF_8);
        for (int shift = 24; shift >= 0; shift -= 8) digest.update((byte) (bytes.length >>> shift));
        digest.update(bytes);
    }
}
