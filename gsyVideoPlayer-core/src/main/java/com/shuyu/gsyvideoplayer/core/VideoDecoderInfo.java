package com.shuyu.gsyvideoplayer.core;

/** 17.0.0. Actual decoder chosen by the backend, independent of the requested preference. */
public interface VideoDecoderInfo {
    /** Empty until the active selection reports a video decoder. */
    String getVideoDecoderName();
}
