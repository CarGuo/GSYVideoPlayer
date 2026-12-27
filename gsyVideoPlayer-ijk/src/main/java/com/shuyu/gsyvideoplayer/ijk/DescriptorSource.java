package com.shuyu.gsyvideoplayer.ijk;

import android.content.Context;
import android.content.res.AssetFileDescriptor;
import android.net.Uri;
import android.os.ParcelFileDescriptor;
import android.system.ErrnoException;
import android.system.Os;
import android.system.OsConstants;

import java.io.FileInputStream;
import java.io.IOException;
import java.nio.ByteBuffer;
import java.util.concurrent.atomic.AtomicBoolean;

import tv.danmaku.ijk.media.player.misc.IMediaDataSource;

/**
 * 17.0.0. The IJK Java FD overload ignores startOffset and declaredLength. APK raw
 * resources and sliced content providers must expose exactly their own byte range.
 */
final class DescriptorSource implements IMediaDataSource {
    private final FileInputStream stream;
    private final long offset;
    private volatile long length;
    private final AtomicBoolean closed = new AtomicBoolean();
    private final byte[] window;
    private long skipped, consumed;

    static DescriptorSource open(Context app, Uri uri) throws IOException {
        AssetFileDescriptor asset;
        if ("assets".equals(uri.getScheme())) {
            String name = (uri.getAuthority() == null ? "" : uri.getAuthority())
                + (uri.getPath() == null ? "" : uri.getPath());
            asset = app.getAssets().openFd(name.startsWith("/") ? name.substring(1) : name);
        } else {
            asset = app.getContentResolver().openAssetFileDescriptor(uri, "r");
        }
        if (asset == null) throw new IOException("Missing media descriptor");
        try {
            boolean pipe = false;
            if ("content".equals(uri.getScheme())) {
                try { Os.lseek(asset.getFileDescriptor(), 0, OsConstants.SEEK_CUR); }
                catch (ErrnoException e) {
                    if (e.errno != OsConstants.ESPIPE) throw new IOException("Invalid descriptor", e);
                    pipe = true;
                }
            }
            long length = pipe ? asset.getDeclaredLength() : asset.getLength();
            return new DescriptorSource(new ParcelFileDescriptor.AutoCloseInputStream(asset.getParcelFileDescriptor()),
                asset.getStartOffset(), length, pipe);
        } catch (IOException | RuntimeException e) {
            try { asset.close(); } catch (IOException close) { e.addSuppressed(close); }
            throw e;
        }
    }

    DescriptorSource(FileInputStream stream, long offset, long length, boolean pipe) {
        this.stream = stream;
        this.offset = offset;
        this.length = length;
        // A non-seekable provider can support bounded backtracking during format probing.
        window = pipe ? new byte[1024 * 1024] : null;
    }

    @Override public long getSize() { return length; }

    @Override public synchronized int readAt(long position, byte[] dst, int start, int size) throws IOException {
        if (closed.get()) throw new IOException("Closed descriptor");
        if (position < 0 || position > Long.MAX_VALUE - offset || start < 0 || size < 0
            || size > dst.length - start) throw new IOException("Invalid read range");
        if (size == 0) return 0;
        if (length >= 0 && position >= length) return -1;
        if (length >= 0) size = (int) Math.min(size, length - position);
        if (window == null) {
            return stream.getChannel().read(ByteBuffer.wrap(dst, start, size), offset + position);
        }
        while (skipped < offset) {
            int read = stream.read(window, 0, (int) Math.min(window.length, offset - skipped));
            if (read <= 0) throw new IOException("Missing pipe prefix");
            skipped += read;
        }
        while (consumed <= position) {
            int cursor = (int) (consumed % window.length);
            int count = window.length - cursor;
            if (length >= 0) count = (int) Math.min(count, length - consumed);
            int read = stream.read(window, cursor, count);
            if (read < 0) {
                if (length >= 0 && consumed < length) throw new IOException("Truncated pipe");
                length = consumed;
                return -1;
            }
            if (read == 0) throw new IOException("Pipe did not advance");
            consumed += read;
        }
        if (consumed - position > window.length) throw new IOException("Outside the rewind window");
        int cursor = (int) (position % window.length);
        int count = (int) Math.min(size, Math.min(consumed - position, window.length - cursor));
        System.arraycopy(window, cursor, dst, start, count);
        return count;
    }

    @Override public void close() throws IOException {
        // Do not wait for a blocking provider read on the native release path.
        if (closed.compareAndSet(false, true)) stream.close();
    }
}
