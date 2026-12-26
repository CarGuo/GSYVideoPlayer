package com.shuyu.gsyvideoplayer.model;

import java.io.BufferedInputStream;
import java.io.File;
import java.util.HashMap;
import java.util.Map;

/**
 * 视频内部接受数据model
 * Created by shuyu on 2016/11/11.
 */

public class GSYModel {

    String url;

    File mCachePath;

    Map<String, String> mapHeadData;

    float speed = 1;

    // 16.0.0: 未显式设置时保留内核或 optionModelList 的默认值。
    private Boolean soundTouch;

    public static boolean isValidSpeed(float speed) {
        return speed > 0 && !Float.isInfinite(speed);
    }

    public Boolean getSoundTouch() {
        return soundTouch;
    }

    public void setSoundTouch(Boolean soundTouch) {
        this.soundTouch = soundTouch;
    }

    boolean looping;

    boolean isCache;

    String overrideExtension;

    /**
     * 内部重试标记：本次播放即使全局开启了 MediaCodec，也强制走软解。
     */
    boolean mediaCodecDisabled;

    // 15.0.0 之后：队列中的请求和软解重试不能读取下一次播放的全局开关。
    private boolean mediaCodecEnabled;
    private boolean smartMediaCodecEnabled;

    public void setMediaCodecOptions(boolean enabled, boolean smart) {
        mediaCodecEnabled = enabled;
        smartMediaCodecEnabled = smart;
    }

    public boolean isMediaCodecEnabled() {
        return mediaCodecEnabled;
    }

    public boolean isSmartMediaCodecEnabled() {
        return smartMediaCodecEnabled;
    }

    /**
     * 视频元数据输入流
     */
    BufferedInputStream videoBufferedInputStream;

    public GSYModel(String url, Map<String, String> mapHeadData, boolean loop, float speed, boolean isCache, File cachePath, String overrideExtension) {
        this.url = url;
        this.mapHeadData = mapHeadData == null ? null : new HashMap<>(mapHeadData);
        this.looping = loop;
        if (isValidSpeed(speed)) this.speed = speed;
        this.isCache = isCache;
        this.mCachePath = cachePath;
        this.overrideExtension = overrideExtension;
    }

    public GSYModel(BufferedInputStream videoBufferedInputStream, Map<String, String> mapHeadData, boolean loop, float speed, boolean isCache, File cachePath, String overrideExtension) {
        this.mapHeadData = mapHeadData == null ? null : new HashMap<>(mapHeadData);
        this.looping = loop;
        if (isValidSpeed(speed)) this.speed = speed;
        this.isCache = isCache;
        this.mCachePath = cachePath;
        this.overrideExtension = overrideExtension;
        this.videoBufferedInputStream = videoBufferedInputStream;
    }

    public String getUrl() {
        return url;
    }

    public void setUrl(String url) {
        this.url = url;
    }

    public Map<String, String> getMapHeadData() {
        return mapHeadData;
    }

    public void setMapHeadData(Map<String, String> mapHeadData) {
        this.mapHeadData = mapHeadData == null ? null : new HashMap<>(mapHeadData);
    }

    public boolean isLooping() {
        return looping;
    }

    public void setLooping(boolean looping) {
        this.looping = looping;
    }

    public float getSpeed() {
        return speed;
    }

    public void setSpeed(float speed) {
        if (isValidSpeed(speed)) this.speed = speed;
    }

    public boolean isCache() {
        return isCache;
    }

    public void setCache(boolean cache) {
        isCache = cache;
    }

    public File getCachePath() {
        return mCachePath;
    }

    public void setCachePath(File cachePath) {
        this.mCachePath = cachePath;
    }

    public String getOverrideExtension() {
        return overrideExtension;
    }

    public void setOverrideExtension(String overrideExtension) {
        this.overrideExtension = overrideExtension;
    }

    public BufferedInputStream getVideoBufferedInputStream() {
        return videoBufferedInputStream;
    }

    public void setVideoBufferedInputStream(BufferedInputStream videoBufferedInputStream) {
        this.videoBufferedInputStream = videoBufferedInputStream;
    }

    public boolean isMediaCodecDisabled() {
        return mediaCodecDisabled;
    }

    public void setMediaCodecDisabled(boolean mediaCodecDisabled) {
        this.mediaCodecDisabled = mediaCodecDisabled;
    }
}
