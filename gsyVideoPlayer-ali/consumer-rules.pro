# 17.0.0. AliyunPlayer 7.5.0-full and 7.20.0-full both reference these AIO
# annotations but omit their definitions.
# Recheck when upgrading the SDK. Missing runtime classes must still fail the build.
-dontwarn com.aliyun.aio.keep.API
-dontwarn com.aliyun.aio.keep.CalledByNative

# 17.0.0. Both SDK versions register JNI methods on load, including both
# private DomainProcessor methods. R8 may remove them even if Java never calls
# them. Preserve the registration signatures and their referenced types.
-keepclasseswithmembers,includedescriptorclasses class com.aliyun.** {
    native <methods>;
}
-keepclasseswithmembers,includedescriptorclasses class com.cicada.player.** {
    native <methods>;
}
