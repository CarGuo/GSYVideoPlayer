# Post-15.0.0. AliyunPlayer 7.5.0-full ships AIO members with these annotation
# descriptors and its own native keep rules, but omits the two annotation classes.
# Recheck when upgrading the SDK. Missing runtime classes must still fail the build.
-dontwarn com.aliyun.aio.keep.API
-dontwarn com.aliyun.aio.keep.CalledByNative
