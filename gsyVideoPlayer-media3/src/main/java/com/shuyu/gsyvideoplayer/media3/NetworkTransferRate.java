package com.shuyu.gsyvideoplayer.media3;

import android.os.SystemClock;

import androidx.media3.datasource.DataSource;
import androidx.media3.datasource.DataSpec;
import androidx.media3.datasource.TransferListener;

/** Post-15.0.0. Count this source's network bytes, excluding file and SimpleCache reads. */
final class NetworkTransferRate implements TransferListener {
    private long sinceMs = -1;
    private long pendingBytes;
    private long lastRate;

    DataSource.Factory observe(DataSource.Factory factory) {
        return () -> {
            DataSource source = factory.createDataSource();
            source.addTransferListener(this);
            return source;
        };
    }

    @Override public void onTransferInitializing(DataSource source, DataSpec spec, boolean network) {}
    @Override public void onTransferEnd(DataSource source, DataSpec spec, boolean network) {}

    @Override public void onTransferStart(DataSource source, DataSpec spec, boolean network) {
        if (network) begin(SystemClock.elapsedRealtime());
    }

    synchronized void begin(long nowMs) {
        if (sinceMs < 0) sinceMs = nowMs;
    }

    @Override public synchronized void onBytesTransferred(DataSource source, DataSpec spec,
                                                          boolean network, int bytes) {
        if (network && bytes > 0) pendingBytes += bytes;
    }

    synchronized long sample(long nowMs) {
        if (sinceMs < 0) return 0;
        long elapsed = nowMs - sinceMs;
        if (elapsed < 250) return lastRate;
        lastRate = (long) (pendingBytes * 1000d / elapsed);
        sinceMs = nowMs;
        pendingBytes = 0;
        return lastRate;
    }
}
