# Post-15.0.0 / #4257. getClass().getConstructor() on the actual host subclass.
# Keep only the overloads used by fullscreen and small-window transitions.
-keepclassmembers,allowoptimization class * extends com.shuyu.gsyvideoplayer.video.base.GSYBaseVideoPlayer {
    public <init>(android.content.Context);
    public <init>(android.content.Context, java.lang.Boolean);
}

# Factories accept Class tokens, including classes provided by the consuming app.
# 16.0.0: use -keepclassmembers so unused backends/caches can still be tree-shaken by R8.
-keepclassmembers,allowoptimization class * implements com.shuyu.gsyvideoplayer.player.IPlayerManager {
    public <init>();
}
-keepclassmembers,allowoptimization class * implements com.shuyu.gsyvideoplayer.cache.ICacheManager {
    public <init>();
}
