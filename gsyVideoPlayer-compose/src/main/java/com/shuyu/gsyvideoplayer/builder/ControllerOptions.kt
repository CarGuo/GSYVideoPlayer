package com.shuyu.gsyvideoplayer.builder

import com.shuyu.gsyvideoplayer.video.base.GSYVideoView

internal class ControllerOptions {
    var looping: Boolean? = null
    var startAfterPrepared: Boolean? = null
    var overrideExtension: String? = null
    var showPauseCover: Boolean? = null
    var releaseWhenLossAudio: Boolean? = null
    var seekOnStart: Long? = null
    var cachePath: java.io.File? = null
    var headers: Map<String, String>? = null

    // 17.0.0. Omitting this option preserves decoder-specific settings. Explicit
    // false still needs to turn off a previously enabled SoundTouch mode.
    fun soundTouch(builder: GSYVideoOptionBuilder): Boolean? =
        if (builder.hasSoundTouch()) builder.mSounchTouch else null

    fun releaseOnLoss(request: GSYVideoOptionBuilder?): Boolean =
        request?.mReleaseWhenLossAudio ?: releaseWhenLossAudio ?: true

    fun snapshot(builder: GSYVideoOptionBuilder): GSYVideoOptionBuilder {
        val frozen = builder.snapshotForPlayback()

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

        if (!frozen.hasSeekOnStart()) frozen.setSeekOnStart(seekOnStart ?: 0L)
        seekOnStart = null
        return frozen
    }

    fun applyTo(player: GSYVideoView, request: GSYVideoOptionBuilder?) {
        // 17.0.0. A frozen request includes explicit defaults. Restore them on a reused
        // host and on a new output created for this same selection.
        if (request != null) {
            request.applyWindowOptions(player)
            player.setSpeed(request.speed, request.mSounchTouch, false)
        } else applyTo(player)
    }

    // 17.0.0. Keep the one-argument JVM entry used by binaries built against 16.
    fun applyTo(player: GSYVideoView) {
        looping?.let(player::setLooping)
        startAfterPrepared?.let(player::setStartAfterPrepared)
        overrideExtension?.let(player::setOverrideExtension)
        showPauseCover?.let(player::setShowPauseCover)
        releaseWhenLossAudio?.let(player::setReleaseWhenLossAudio)
    }
}
