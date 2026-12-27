package com.example.gsyvideoplayer.session

import com.shuyu.gsyvideoplayer.core.PlaybackController
import com.shuyu.gsyvideoplayer.core.TrackSelection

// 17.0.0: SELECT_TRACK also covers video and text. The audio menu needs an audio track.
internal fun PlaybackController.hasSelectableAudio(state: PlaybackController.State): Boolean =
    !isReleased && state.can(PlaybackController.Command.SELECT_TRACK) &&
        capability(TrackSelection::class.java)?.tracks()?.any {
            it.type == TrackSelection.AUDIO && it.supported
        } == true
