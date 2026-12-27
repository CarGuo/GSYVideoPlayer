package com.shuyu.gsyvideoplayer.core;

import android.content.Context;
import android.os.CancellationSignal;

import java.io.IOException;

/**
 * 17.0.0. Storage for one immutable VOD request. Operations other than supports
 * belong on a worker thread. Downloads are foreground jobs owned by the caller.
 * Use a fresh cancellation signal per job. A status of READY proves local bytes,
 * never a decoder or DRM license. Use PlaybackItem.Builder.offlineOnly(true)
 * to enforce playback without an origin request.
 */
public interface OfflineMediaStore {
    enum Status { MISSING, PARTIAL, READY }

    interface Progress {
        /** Called on the downloader thread. A negative total means the size is unknown. */
        void update(long bytes, long total);
    }

    boolean supports(PlaybackItem item);

    Status inspect(Context context, PlaybackItem item) throws IOException, InterruptedException;

    void download(Context context, PlaybackItem item, CancellationSignal signal, Progress progress)
        throws IOException, InterruptedException;

    /** Stop the associated playback before removing its data. Never remove another request's files. */
    void remove(Context context, PlaybackItem item) throws IOException;
}
