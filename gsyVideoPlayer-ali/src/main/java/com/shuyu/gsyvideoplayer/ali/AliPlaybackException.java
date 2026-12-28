package com.shuyu.gsyvideoplayer.ali;

import com.aliyun.player.bean.ErrorCode;
import com.shuyu.gsyvideoplayer.core.PlaybackEngine;

import java.io.IOException;

/**
 * 17.0.0. A vendor playback failure with a stable numeric code. Vendor messages
 * and extras may contain a signed media URL, so they never enter this exception.
 */
public final class AliPlaybackException extends IOException implements PlaybackEngine.CodedFailure {
    private static final long serialVersionUID = 1L;
    private final int code;

    public AliPlaybackException(int code) {
        super("AliPlayer error " + code);
        this.code = code;
    }

    /** Returns the AliyunPlayer error number, or -1 when the callback omitted it. */
    public int getCode() {
        return code;
    }

    @Override public int what() { return code; }
    @Override public int extra() { return 0; }

    /** Includes license validation and premium feature failures, excluding media credentials. */
    public boolean isLicenseError() {
        return code == ErrorCode.LICENSE_ERROR_INVALID.getValue()
            || code == ErrorCode.PREMIUM_LICENSE_ERROR_INVALID.getValue()
            || code == ErrorCode.ERROR_FORMAT_PREMIUM_INVALID.getValue()
            || code == ErrorCode.ERROR_MEDIALOADER_PREMIUM_INVALID.getValue()
            || code == ErrorCode.LICENSE_ERROR_UNKNOWN.getValue();
    }
}
