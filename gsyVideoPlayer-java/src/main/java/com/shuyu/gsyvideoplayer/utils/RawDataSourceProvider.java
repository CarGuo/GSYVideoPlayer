package com.shuyu.gsyvideoplayer.utils;

import android.content.Context;
import android.content.res.AssetFileDescriptor;
import android.net.Uri;

import java.io.FileInputStream;
import java.io.IOException;
import java.nio.ByteBuffer;

import tv.danmaku.ijk.media.player.misc.IMediaDataSource;

public class RawDataSourceProvider implements IMediaDataSource {
    private final AssetFileDescriptor descriptor;
    private final FileInputStream input;
    private final long length;
    private boolean closed;

    public RawDataSourceProvider(AssetFileDescriptor descriptor) {
        this.descriptor = descriptor;
        input = new FileInputStream(descriptor.getFileDescriptor());
        length = descriptor.getLength();
    }

    // Post-15.0.0 N03: an APK asset is a slice of a file. Never read past its last byte
    // or rely on getSize() having materialized the entire asset before the first read.
    @Override
    public synchronized int readAt(long position, byte[] buffer, int offset, int size) throws IOException {
        if (closed) throw new IOException("Closed data source");
        if (size == 0) return 0;
        if (position < 0 || position > Long.MAX_VALUE - descriptor.getStartOffset()) {
            throw new IOException("Invalid read position");
        }
        if (length >= 0) {
            if (position >= length) return -1;
            size = (int) Math.min(size, length - position);
        }
        return input.getChannel().read(ByteBuffer.wrap(buffer, offset, size),
            descriptor.getStartOffset() + position);
    }

    @Override
    public long getSize() throws IOException {
        return length;
    }

    @Override
    public synchronized void close() throws IOException {
        if (closed) return;
        closed = true;
        try {
            input.close();
        } finally {
            descriptor.close();
        }
    }

    public static RawDataSourceProvider create(Context context, Uri uri) {
        // 17.0.0: a cancelled document picker has no URI. Match the other open failures.
        if (uri == null) return null;
        try {
            AssetFileDescriptor descriptor;
            if ("assets".equals(uri.getScheme())) {
                String path = resolveAssetPath(uri);
                if (path == null || path.isEmpty()) return null;
                descriptor = context.getAssets().openFd(path);
            } else {
                descriptor = context.getContentResolver().openAssetFileDescriptor(uri, "r");
            }
            return descriptor == null ? null : new RawDataSourceProvider(descriptor);
        } catch (IOException | SecurityException error) {
            return null;
        }
    }

    public static String resolveAssetPath(Uri uri) {
        if (uri == null) return null;
        String authority = uri.getAuthority();
        String path = uri.getPath();
        String combined;
        if (authority != null && !authority.isEmpty()) {
            combined = authority + (path == null ? "" : path);
        } else {
            combined = path;
        }
        if (combined == null) return null;
        while (combined.startsWith("/")) combined = combined.substring(1);
        return combined;
    }
}
