package com.example.gsyvideoplayer.session

import com.example.gsyvideoplayer.databinding.ActivityStandardPlayerBinding
import com.shuyu.gsyvideoplayer.core.PlaybackController
import com.shuyu.gsyvideoplayer.core.PlaybackController.Command

/** XML integration. Both the View and the host can observe one controller. */
class StandardViewActivity : SessionDemoActivity() {
    private val binding by lazy { ActivityStandardPlayerBinding.inflate(layoutInflater) }
    private var subscription: PlaybackController.Subscription? = null

    override fun bind(session: PlaybackController) {
        if (binding.root.parent == null) {
            setContentView(binding.root)
            binding.back.setOnClickListener { finish() }
            binding.engine.setOnClickListener { chooseEngine() }
            binding.media.setOnClickListener { chooseMedia() }
            binding.tracks.setOnClickListener { chooseTrack() }
            binding.video.addOnLayoutChangeListener { view, _, _, _, _, _, _, _, _ ->
                val targetHeight = view.width * 9 / 16
                if (targetHeight > 0 && view.layoutParams.height != targetHeight) {
                    view.layoutParams = view.layoutParams.apply { height = targetHeight }
                }
            }
        }
        binding.video.controller = session
        binding.engine.text = engineLabel()
        binding.stop.setOnClickListener { session.stop() }
        subscription = session.addObserver { state ->
            binding.media.text = mediaLabel()
            binding.metrics.text = describe(state)
            binding.tracks.isEnabled = session.hasSelectableAudio(state)
            binding.stop.isEnabled = state.can(Command.STOP)
        }
    }

    override fun unbind() {
        subscription?.close()
        binding.video.controller = null
    }
}
