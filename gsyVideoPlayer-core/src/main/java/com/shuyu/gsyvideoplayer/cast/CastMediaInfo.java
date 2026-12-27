package com.shuyu.gsyvideoplayer.cast;

/** 17.0.0. Explicit receiver metadata. Never forward local cache paths or request headers. */
public final class CastMediaInfo {

    private final String url;
    private final String title;
    private final String mimeType;
    private final long durationMs;
    private final long startPositionMs;

    public CastMediaInfo(String url, String title, String mimeType, long durationMs) {
        this(url, title, mimeType, durationMs, 0L);
    }

    public CastMediaInfo(String url, String title, String mimeType, long durationMs, long startPositionMs) {
        this.url = url;
        this.title = title;
        this.mimeType = mimeType;
        this.durationMs = durationMs;
        this.startPositionMs = Math.max(0L, startPositionMs);
    }

    public String getUrl() {
        return url;
    }

    public String getTitle() {
        return title;
    }

    public String getMimeType() {
        return mimeType;
    }

    public long getDurationMs() {
        return durationMs;
    }

    public long getStartPositionMs() {
        return startPositionMs;
    }
}
