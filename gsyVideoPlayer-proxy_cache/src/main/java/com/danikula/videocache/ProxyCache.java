package com.danikula.videocache;

import static com.danikula.videocache.Preconditions.checkNotNull;

/** A single writer and any number of blocking readers over a persistent resource. */
class ProxyCache {
    private final Source source;
    private final Cache cache;
    private final Object dataReady = new Object();
    private final Object stopLock = new Object();
    private Thread sourceReaderThread;
    private volatile boolean stopped;
    private boolean endOfInput; // guarded by dataReady
    private volatile long expectedLength = -1;
    private volatile ProxyCacheException failure;
    private int percentsAvailable = -1;

    ProxyCache(Source source, Cache cache) {
        this.source = checkNotNull(source);
        this.cache = checkNotNull(cache);
    }

    public int read(byte[] buffer, long offset, int length) throws ProxyCacheException {
        ProxyCacheUtils.assertBuffer(buffer, offset, length);
        if (length == 0) return 0;
        synchronized (dataReady) {
            while (!stopped) {
                // Post-15.0.0: bytes already written must win over EOF. Wait for the writer
                // to validate a known-length final block, including a restarted 200 response.
                long available = cache.available();
                // 16.0.0: for a live writer the final notification is part of
                // completion. Do not let the rename alone race ahead of it.
                if (cache.isCompleted() && (sourceReaderThread == null || endOfInput)) break;
                if (available > offset && (expectedLength <= 0 || available < expectedLength)) break;
                if (failure != null) throw failure;
                if (endOfInput) {
                    if (available > offset) break;
                    return -1;
                }
                if (sourceReaderThread == null) {
                    sourceReaderThread = new Thread(this::readSource, "GSY proxy source");
                    sourceReaderThread.start();
                }
                try {
                    dataReady.wait();
                } catch (InterruptedException e) {
                    Thread.currentThread().interrupt();
                    throw new ProxyCacheException("Interrupted while waiting for media", e);
                }
            }
        }
        if (stopped) return -1;
        return cache.read(buffer, offset, length);
    }

    public void shutdown() {
        synchronized (dataReady) {
            if (stopped) return;
            stopped = true;
            if (sourceReaderThread != null) sourceReaderThread.interrupt();
            dataReady.notifyAll();
        }
        closeSource();
        synchronized (stopLock) {
            try {
                cache.close();
            } catch (ProxyCacheException e) {
                onError(e);
            }
        }
    }

    protected final boolean isStopped() {
        return stopped;
    }

    final boolean failed() {
        return failure != null;
    }

    private void wakeReaders() {
        synchronized (dataReady) {
            dataReady.notifyAll();
        }
    }

    // Post-15.0.0 N04: a last read is not a commit. Never signal 100 for a
    // truncated, unbounded or interrupted response, even after rounding.
    protected void onCacheAvailable(long available, long length) {
        if (length <= 0) return;
        int percent = Math.min(99, (int) (100d * available / length));
        if (percent != percentsAvailable) {
            percentsAvailable = percent;
            onCachePercentsAvailableChanged(percent);
        }
    }

    protected void onCachePercentsAvailableChanged(int percent) {
    }

    private void readSource() {
        try {
            long offset = cache.available();
            source.open(offset);
            long total = source.length();
            expectedLength = total;
            byte[] buffer = new byte[ProxyCacheUtils.DEFAULT_BUFFER_SIZE];
            int count;
            while (!stopped && (count = source.read(buffer)) != -1) {
                if (count == 0 || (total >= 0 && count > total - offset)) {
                    throw new ProxyCacheException("Inconsistent response length");
                }
                synchronized (stopLock) {
                    if (stopped) return;
                    cache.append(buffer, count);
                }
                offset += count;
                wakeReaders();
                onCacheAvailable(offset, total);
            }
            synchronized (stopLock) {
                if (stopped) return;
                // 16.0.0: an initially unknown total can be established by a later 206/416.
                if (total < 0 && source instanceof HttpUrlSource) total = source.length();
                if (total >= 0 && offset != total) throw new ProxyCacheException("Truncated response");
                if (total > 0 && cache.available() == total) {
                    cache.complete();
                    onCachePercentsAvailableChanged(100);
                }
            }
        } catch (Exception error) {
            if (!stopped) {
                failure = new ProxyCacheException("Media transfer failed", error);
                onError(error);
            }
        } finally {
            synchronized (dataReady) {
                endOfInput = true;
                dataReady.notifyAll();
            }
            closeSource();
        }
    }

    private void closeSource() {
        try {
            source.close();
        } catch (ProxyCacheException error) {
            onError(error);
        }
    }

    protected final void onError(Throwable error) {
        if (!stopped) HttpProxyCacheDebuger.printfError("ProxyCache error: " + error.getClass().getSimpleName());
    }
}
