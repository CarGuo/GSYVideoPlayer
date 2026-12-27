package com.shuyu.gsyvideoplayer.builder

import com.shuyu.gsyvideoplayer.video.base.GSYVideoView

/** 16.0.0: 两个 setUp 入口共用同一份控制器默认值。仅在请求副本上合并，保留调用方的 Builder。 */
internal class ControllerOptions {
    var looping: Boolean? = null
    var startAfterPrepared: Boolean? = null
    var overrideExtension: String? = null
    var showPauseCover: Boolean? = null
    var releaseWhenLossAudio: Boolean? = null
    var seekOnStart: Long? = null
    var cachePath: java.io.File? = null
    var headers: Map<String, String>? = null

    fun snapshot(builder: GSYVideoOptionBuilder): GSYVideoOptionBuilder {
        val frozen = builder.snapshotForPlayback()
        // Builder 显式指定的字段取代早先的直设值，换源时也不能让旧值重新生效。
        if (frozen.hasLooping()) looping = null
        else looping?.let(frozen::setLooping)
        if (frozen.hasStartAfterPrepared()) startAfterPrepared = null
        else startAfterPrepared?.let(frozen::setStartAfterPrepared)
        if (frozen.hasOverrideExtension()) overrideExtension = null
        else overrideExtension?.let(frozen::setOverrideExtension)
        if (frozen.hasShowPauseCover()) showPauseCover = null
        else showPauseCover?.let(frozen::setShowPauseCover)
        if (frozen.hasReleaseWhenLossAudio()) releaseWhenLossAudio = null
        else releaseWhenLossAudio?.let(frozen::setReleaseWhenLossAudio)
        if (frozen.hasCachePath()) cachePath = null
        else cachePath?.let(frozen::setCachePath)
        if (!frozen.hasMapHeadData()) headers?.let(frozen::setMapHeadData)
        headers = null

        // 即使没有指定进度，也要在新请求获准后清掉旧 View 上未消费的位置。
        if (!frozen.hasSeekOnStart()) frozen.setSeekOnStart(seekOnStart ?: 0L)
        seekOnStart = null
        return frozen
    }

    fun applyTo(player: GSYVideoView) {
        looping?.let(player::setLooping)
        startAfterPrepared?.let(player::setStartAfterPrepared)
        overrideExtension?.let(player::setOverrideExtension)
        showPauseCover?.let(player::setShowPauseCover)
        releaseWhenLossAudio?.let(player::setReleaseWhenLossAudio)
    }
}
