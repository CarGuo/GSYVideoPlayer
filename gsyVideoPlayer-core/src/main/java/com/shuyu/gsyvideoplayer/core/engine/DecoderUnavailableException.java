package com.shuyu.gsyvideoplayer.core.engine;

/** 17.0.0. The caller-owned looper stopped accepting decoder commands. */
public final class DecoderUnavailableException extends IllegalStateException {
    public DecoderUnavailableException() { super("Decoder looper unavailable"); }
}
