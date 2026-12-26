package com.shuyu.gsyvideoplayer.cache;

/**
 * 缓存到本地服务工厂
 * Created by guoshuyu on 2018/5/21.
 */
public class CacheFactory {

    private static volatile Class<? extends ICacheManager> sICacheManager;

    public static void setCacheManager(Class<? extends ICacheManager>  cacheManager) {
        sICacheManager = cacheManager;
    }

    public static Class<? extends ICacheManager> getManagerClass() {
        Class<? extends ICacheManager> configured = sICacheManager;
        return configured == null ? ProxyCacheManager.class : configured;
    }

    public static ICacheManager getCacheManager() {
        return create(getManagerClass());
    }

    public static ICacheManager create(Class<? extends ICacheManager> type) {
        try {
            return type.newInstance();
        } catch (InstantiationException e) {
            e.printStackTrace();
        } catch (IllegalAccessException e) {
            e.printStackTrace();
        }
        return null;
    }
}
