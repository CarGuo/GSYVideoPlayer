package com.shuyu.gsyvideoplayer.compose.native_

sealed class GSYPlayerEvent {

    data object StartPrepared : GSYPlayerEvent()

    data object Prepared : GSYPlayerEvent()

    data object AutoComplete : GSYPlayerEvent()

    data object Complete : GSYPlayerEvent()

    data class Error(val what: Int, val extra: Int) : GSYPlayerEvent() {

        var hasBackendCodes: Boolean = true
            private set

        internal companion object {
            fun fromCallback(args: Array<out Any?>): Error {

                val offset = if (args.size >= 4) 2 else 0
                val what = args.getOrNull(offset) as? Int
                val extra = args.getOrNull(offset + 1) as? Int
                return Error(what ?: 0, extra ?: 0).also {
                    it.hasBackendCodes = what != null && extra != null
                }
            }
        }
    }

    data object EnterFull : GSYPlayerEvent()

    data object QuitFull : GSYPlayerEvent()

    data object EnterSmall : GSYPlayerEvent()

    data object QuitSmall : GSYPlayerEvent()

    data object ClickStartIcon : GSYPlayerEvent()

    data object ClickStartError : GSYPlayerEvent()

    data object ClickStartThumb : GSYPlayerEvent()

    data object ClickResume : GSYPlayerEvent()

    data object ClickResumeFullscreen : GSYPlayerEvent()

    data object ClickStop : GSYPlayerEvent()

    data object ClickStopFullscreen : GSYPlayerEvent()

    data object ClickSeekbar : GSYPlayerEvent()

    data object ClickSeekbarFullscreen : GSYPlayerEvent()

    data object ClickBlank : GSYPlayerEvent()

    data object ClickBlankFullscreen : GSYPlayerEvent()

    data object TouchScreenSeekVolume : GSYPlayerEvent()

    data object TouchScreenSeekPosition : GSYPlayerEvent()

    data object TouchScreenSeekLight : GSYPlayerEvent()

    data class BufferingProgress(val percent: Int) : GSYPlayerEvent()

    data object SeekComplete : GSYPlayerEvent()
}
