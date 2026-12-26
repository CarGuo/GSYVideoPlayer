package com.shuyu.gsyvideoplayer.player;

/**
 * 播放内核工厂
 * Created by guoshuyu on 2018/5/21.
 */
public class PlayerFactory {

    private static volatile Class<? extends IPlayerManager> sPlayerManager;

    public static void setPlayManager(Class<? extends IPlayerManager> playManager) {
        sPlayerManager = playManager;
    }

    public static Class<? extends IPlayerManager> getManagerClass() {
        Class<? extends IPlayerManager> configured = sPlayerManager;
        return configured == null ? IjkPlayerManager.class : configured;
    }

    public static IPlayerManager getPlayManager() {
        return create(getManagerClass());
    }

    public static IPlayerManager create(Class<? extends IPlayerManager> type) {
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
