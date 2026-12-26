package com.shuyu.gsyvideoplayer.utils;

import java.io.BufferedOutputStream;
import java.io.File;
import java.io.FileOutputStream;
import java.io.IOException;
import java.io.OutputStream;

/** 16.0.0: Bound even a single frame, reserving the GIF trailer and keeping complete frames. */
final class GifStagingStream extends OutputStream {
    private final FileOutputStream file;
    private final BufferedOutputStream out;
    private final long limit;
    private long written;
    private long committed;
    private boolean overflow;
    private boolean finishing;

    GifStagingStream(File staging, long limit) throws IOException {
        this.limit = limit;
        file = new FileOutputStream(staging);
        out = new BufferedOutputStream(file);
    }

    private void checkSpace(int count) throws IOException {
        if (count > limit - written - (finishing ? 0 : 1)) {
            overflow = true;
            throw new IOException("GIF staging limit reached");
        }
    }

    @Override public void write(int value) throws IOException {
        checkSpace(1);
        out.write(value);
        written++;
    }

    @Override public void write(byte[] data, int offset, int length) throws IOException {
        checkSpace(length);
        out.write(data, offset, length);
        written += length;
    }

    boolean endFrame(boolean encoded) throws IOException {
        if (overflow) {
            out.flush();
            file.getChannel().truncate(committed).position(committed);
            written = committed;
            return false;
        }
        if (!encoded) throw new IOException("Failed to encode GIF frame");
        committed = written;
        return true;
    }

    void beginTrailer() { finishing = true; }
    @Override public void flush() throws IOException { out.flush(); }
    @Override public void close() throws IOException { out.close(); }
}
