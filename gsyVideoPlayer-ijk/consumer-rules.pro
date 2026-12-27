# Post-15.0.0. IJK's JNI registration and callbacks use binary names and descriptors.
-keep class tv.danmaku.ijk.media.player.IjkMediaPlayer {
    native <methods>;
    long mNative*;
    static *** postEventFromNative(...);
    static *** onNativeInvoke(...);
    static *** onSelectCodec(...);
    @tv.danmaku.ijk.media.player.annotations.CalledByNative <methods>;
    @tv.danmaku.ijk.media.player.annotations.AccessedByNative <fields>;
}
-keep interface tv.danmaku.ijk.media.player.misc.IMediaDataSource { *; }
-keep interface tv.danmaku.ijk.media.player.misc.IAndroidIO { *; }
# 16.0.0: JNI FindClass / RegisterNatives targets referenced in libijkplayer.so.
-keep class tv.danmaku.ijk.media.player.exceptions.IjkMediaException {
    <init>(...);
}
-keep class tv.danmaku.ijk.media.player.ffmpeg.FFmpegApi {
    public static native java.lang.String av_base64_encode(byte[]);
}
