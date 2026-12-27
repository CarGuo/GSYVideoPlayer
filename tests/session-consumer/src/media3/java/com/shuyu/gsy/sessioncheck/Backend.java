package com.shuyu.gsy.sessioncheck;

import android.content.Context;
import com.shuyu.gsyvideoplayer.core.PlaybackEngine;

final class Backend {
    static PlaybackEngine create(Context context) { return new com.shuyu.gsyvideoplayer.media3.Media3Engine(context); }
    static final String NAME = "media3";
}
