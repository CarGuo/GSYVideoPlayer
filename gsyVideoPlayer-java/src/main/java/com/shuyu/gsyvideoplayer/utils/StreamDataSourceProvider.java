package com.shuyu.gsyvideoplayer.utils;

import java.io.BufferedInputStream;
import java.io.File;
import java.io.IOException;
import java.io.RandomAccessFile;
import java.util.concurrent.atomic.AtomicBoolean;

import tv.danmaku.ijk.media.player.misc.IMediaDataSource;

/** Random access over a one-shot IJK input. Data is spooled on demand on the reader thread. */
public class StreamDataSourceProvider implements IMediaDataSource {
    private static final int BUFFER_SIZE = 64 * 1024;
    private final BufferedInputStream input;
    private final File directory;
    private final long rewindBytes;
    private final byte[] scratch = new byte[BUFFER_SIZE];
    private final AtomicBoolean closed = new AtomicBoolean();
    private final Object storageLock = new Object();
    private RandomAccessFile spool;
    private File temporary;
    private long loaded;
    private volatile long length = -1;

    public StreamDataSourceProvider(BufferedInputStream bufferedInputStream) {
        this(bufferedInputStream, null);
    }

    public StreamDataSourceProvider(BufferedInputStream bufferedInputStream, File directory) {
        this(bufferedInputStream, directory, 512L * 1024 * 1024);
    }

    /** A bounded rewind window keeps long sequential streams playable on small disks. */
    public StreamDataSourceProvider(BufferedInputStream bufferedInputStream, File directory, long rewindBytes) {
        if (rewindBytes < BUFFER_SIZE) throw new IllegalArgumentException("Rewind window is too small");
        this.input = bufferedInputStream;
        this.directory = directory;
        this.rewindBytes = rewindBytes;
    }

    // Post-15.0.0 N03 / #3582: available() is not the resource length. Keep only a
    // bounded buffer in RAM and map each decoder request to its absolute byte offset.
    @Override
    public synchronized int readAt(long position, byte[] buffer, int offset, int size) throws IOException {
        if (closed.get()) throw new IOException("Closed data source");
        if (position < 0 || offset < 0 || size < 0 || size > buffer.length - offset) {
            throw new IOException("Invalid read range");
        }
        if (size == 0) return 0;
        synchronized (storageLock) {
            if (closed.get()) throw new IOException("Closed data source");
            if (spool == null) {
                temporary = File.createTempFile("gsy-stream-", ".tmp", directory);
                try {
                    spool = new RandomAccessFile(temporary, "rw");
                } finally {
                    // Unlink private scratch data immediately. It is reclaimed on last close.
                    if (temporary.delete()) temporary = null;
                }
            }
        }
        while (loaded <= position && length < 0) {
            if (closed.get()) throw new IOException("Closed data source");
            long cursor = loaded % rewindBytes;
            int count = input.read(scratch, 0, (int) Math.min(scratch.length, rewindBytes - cursor));
            if (count < 0) {
                length = loaded;
                break;
            }
            if (count == 0) throw new IOException("Stream made no progress");
            spool.seek(cursor);
            spool.write(scratch, 0, count);
            loaded += count;
        }
        if (position >= loaded) return -1;
        if (position < loaded - rewindBytes) throw new IOException("Position outside rewind window");
        long cursor = position % rewindBytes;
        spool.seek(cursor);
        return spool.read(buffer, offset, (int) Math.min(size, Math.min(loaded - position, rewindBytes - cursor)));
    }

    @Override
    public long getSize() throws IOException {
        return length;
    }

    @Override
    public void close() throws IOException {
        if (!closed.compareAndSet(false, true)) return;
        try {
            input.close();
        } finally {
            // Never wait for a blocking readAt() on the player thread.
            synchronized (storageLock) {
                try {
                    if (spool != null) spool.close();
                } finally {
                    if (temporary != null) temporary.delete();
                }
            }
        }
    }
}
