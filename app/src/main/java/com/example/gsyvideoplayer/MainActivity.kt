package com.example.gsyvideoplayer

import android.content.Intent
import android.os.Bundle
import android.widget.Button
import androidx.appcompat.app.AlertDialog
import androidx.appcompat.app.AppCompatActivity
import com.example.gsyvideoplayer.session.Engine

/** 17.0.0. A selection is copied into the next screen, never into a global SDK factory. */
class MainActivity : AppCompatActivity() {
    private var engine = Engine.MEDIA3

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        engine = Engine.entries.find { it.name == savedInstanceState?.getString("engine") } ?: Engine.MEDIA3
        setContentView(R.layout.activity_main)
        val picker = findViewById<Button>(R.id.open_engine)
        fun refresh() {
            picker.text = getString(R.string.demo_action_label, getString(R.string.demo_engine_picker), getString(engine.title))
        }
        refresh()
        picker.setOnClickListener {
            AlertDialog.Builder(this).setTitle(R.string.demo_engine_picker)
                .setSingleChoiceItems(Engine.entries.map { getString(it.title) }.toTypedArray(), engine.ordinal) { dialog, i ->
                    dialog.dismiss()
                    val next = Engine.entries[i]
                    if (next == Engine.ALI) {
                        AlertDialog.Builder(this).setTitle(next.title).setMessage(R.string.demo_ali_notice)
                            .setNegativeButton(android.R.string.cancel, null)
                            .setPositiveButton(R.string.demo_ali_continue) { _, _ -> engine = next; refresh() }.show()
                    } else {
                        engine = next
                        refresh()
                    }
                }.show()
        }
        fun launch(id: Int, target: Class<*>, mode: String = "") {
            findViewById<Button>(id).setOnClickListener {
                startActivity(Intent(this, target).putExtra("engine", engine.name).putExtra("mode", mode))
            }
        }
        launch(R.id.open_view, com.example.gsyvideoplayer.session.StandardViewActivity::class.java)
        launch(R.id.open_compose, com.example.gsyvideoplayer.session.StandardComposeActivity::class.java)
        launch(R.id.short_feed, com.example.gsyvideoplayer.compose.host.VerticalShortVideoComposeActivity::class.java)
        launch(R.id.open_widget, com.example.gsyvideoplayer.session.WidgetActivity::class.java)
        launch(R.id.open_gl, com.example.gsyvideoplayer.session.effects.EffectsActivity::class.java, "gl")
        launch(R.id.open_danmaku, com.example.gsyvideoplayer.session.effects.EffectsActivity::class.java, "danmaku")
        launch(R.id.open_ads, com.example.gsyvideoplayer.session.effects.EffectsActivity::class.java, "ads")
        launch(R.id.open_cast, com.example.gsyvideoplayer.session.cast.CastActivity::class.java)
        launch(R.id.open_source, com.example.gsyvideoplayer.session.media.MediaActivity::class.java, "source")
        launch(R.id.open_cache, com.example.gsyvideoplayer.session.media.MediaActivity::class.java, "cache")
        launch(R.id.open_subtitles, com.example.gsyvideoplayer.session.media.MediaActivity::class.java, "subtitles")
        launch(R.id.open_tracks, com.example.gsyvideoplayer.session.media.MediaActivity::class.java, "tracks")
        launch(R.id.open_codec, com.example.gsyvideoplayer.session.media.MediaActivity::class.java, "codec")
        launch(R.id.open_playlist, com.example.gsyvideoplayer.session.library.LibraryActivity::class.java, "playlist")
        launch(R.id.open_multi, com.example.gsyvideoplayer.session.library.LibraryActivity::class.java, "multi")
        launch(R.id.open_popup, com.example.gsyvideoplayer.session.library.LibraryActivity::class.java, "popup")
        launch(R.id.open_tv, com.example.gsyvideoplayer.session.library.LibraryActivity::class.java, "tv")
        launch(R.id.open_fold, com.example.gsyvideoplayer.session.library.LibraryActivity::class.java, "fold")
        launch(R.id.open_web, com.example.gsyvideoplayer.session.library.LibraryActivity::class.java, "web")
        launch(R.id.open_compose_widgets, com.example.gsyvideoplayer.session.ComposeWidgetsActivity::class.java)
        launch(R.id.open_list_detail, com.example.gsyvideoplayer.session.ListDetailActivity::class.java)
        launch(R.id.open_toolkit, com.example.gsyvideoplayer.session.ToolkitActivity::class.java)
    }

    override fun onSaveInstanceState(outState: Bundle) {
        outState.putString("engine", engine.name)
        super.onSaveInstanceState(outState)
    }
}
