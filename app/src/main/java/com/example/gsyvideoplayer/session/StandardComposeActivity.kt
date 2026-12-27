package com.example.gsyvideoplayer.session

import androidx.activity.compose.setContent
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import com.example.gsyvideoplayer.R
import com.shuyu.gsyvideoplayer.core.PlaybackController
import com.shuyu.gsyvideoplayer.core.PlaybackController.Command
import com.shuyu.gsyvideoplayer.ui.compose.Player
import com.shuyu.gsyvideoplayer.ui.compose.rememberPlaybackState

/** Compose integration. Neither a legacy host nor a View wrapper is needed. */
class StandardComposeActivity : SessionDemoActivity() {
    private var current by mutableStateOf<PlaybackController?>(null)

    private var installed = false

    override fun bind(session: PlaybackController) {
        current = session
        if (installed) return
        installed = true
        setContent {
            MaterialTheme {
                Surface(Modifier.fillMaxSize()) {
                    current?.let { key(it) { Content(it) } }
                }
            }
        }
    }

    @Composable
    private fun Content(session: PlaybackController) {
        val state by rememberPlaybackState(session)
        Column(Modifier.fillMaxSize().safeDrawingPadding().verticalScroll(rememberScrollState())) {
            Row(Modifier.padding(8.dp), verticalAlignment = Alignment.CenterVertically) {
                TextButton(onClick = { finish() }) { Text(stringResource(R.string.feed_back)) }
                Text(stringResource(R.string.demo_standard_compose), style = MaterialTheme.typography.titleLarge)
            }
            Player(session, Modifier.fillMaxWidth().aspectRatio(16f / 9f))
            Column(Modifier.padding(20.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                Text(describe(state), style = MaterialTheme.typography.bodyMedium)
                val button = Modifier.fillMaxWidth().heightIn(min = 52.dp)
                OutlinedButton(modifier = button, onClick = ::chooseEngine) { Text(engineLabel()) }
                OutlinedButton(modifier = button, onClick = ::chooseMedia) { Text(mediaLabel()) }
                OutlinedButton(modifier = button, enabled = session.hasSelectableAudio(state), onClick = ::chooseTrack) {
                    Text(stringResource(R.string.demo_audio_track))
                }
                OutlinedButton(modifier = button, enabled = state.can(Command.STOP), onClick = session::stop) {
                    Text(stringResource(R.string.demo_stop_session))
                }
            }
        }
    }

    override fun unbind() { current = null }
}
