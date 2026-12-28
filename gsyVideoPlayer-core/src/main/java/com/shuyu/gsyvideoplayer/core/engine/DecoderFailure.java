package com.shuyu.gsyvideoplayer.core.engine;

import com.shuyu.gsyvideoplayer.core.PlaybackEngine;

import java.io.IOException;

/** 17.0.0. Keep the backend's numeric diagnostics independent of its message. */
public final class DecoderFailure extends IOException implements PlaybackEngine.CodedFailure {
    private static final long serialVersionUID = 1L;
    private final int what, extra;

    public DecoderFailure(String backend, int what, int extra, Throwable cause) {
        super(backend + " error " + what + " (" + extra + ")", cause);
        this.what = what;
        this.extra = extra;
    }

    @Override public int what() { return what; }
    @Override public int extra() { return extra; }
}
