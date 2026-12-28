package com.shuyu.gsyvideoplayer.core;

/** 17.0.0. Actual decoder chosen by the backend, independent of the requested preference. */
public interface VideoDecoderInfo {
    /** Empty until the active selection reports a video decoder. */
    String getVideoDecoderName();

    /** 17.0.0. Match actual component names only. MediaCodec can also host software. */
    default boolean isHardwareVideoDecoder() {
        String name = getVideoDecoderName();
        if (name == null) return false;
        String component = name.substring(name.lastIndexOf('/') + 1).trim().toLowerCase(java.util.Locale.ROOT);
        // Some IJK builds prefix the component field with an underscore.
        if (component.startsWith("_")) component = component.substring(1).trim();
        if (component.startsWith("c2.android.") || component.startsWith("c2.google.")
                || component.startsWith("omx.google.") || component.startsWith("omx.ffmpeg.")
                || component.startsWith("omx.sec.") && component.contains(".sw.")
                || component.startsWith("omx.qcom.video.decoder.hevcswvdec")) return false;
        return component.startsWith("c2.") || component.startsWith("omx.");
    }
}
