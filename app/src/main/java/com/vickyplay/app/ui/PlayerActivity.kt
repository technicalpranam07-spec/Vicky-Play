package com.vickyplay.app.ui

import android.content.Context
import android.content.Intent
import android.os.Bundle
import android.view.View
import android.widget.Button
import android.widget.ImageView
import android.widget.TextView
import android.widget.Toast
import androidx.appcompat.app.AppCompatActivity
import androidx.media3.common.util.UnstableApi
import androidx.media3.ui.PlayerView
import com.vickyplay.app.R
import com.vickyplay.app.extractor.VideoItem
import com.vickyplay.app.playback.PlaybackService
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.launch

@UnstableApi
class PlayerActivity : AppCompatActivity() {
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main)

    private lateinit var playerView: PlayerView
    private lateinit var audioInfo: View
    private lateinit var modeButton: Button
    private lateinit var titleText: TextView
    private lateinit var uploaderText: TextView
    private lateinit var audioThumb: ImageView
    private lateinit var audioTitle: TextView
    private lateinit var audioUploader: TextView

    private var videoId: String? = null
    private var title: String = ""
    private var uploader: String = ""
    private var thumbnail: String? = null
    private var audioOnly: Boolean = false

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setContentView(R.layout.activity_player)

        videoId = intent.getStringExtra(EXTRA_ID)
        title = intent.getStringExtra(EXTRA_TITLE).orEmpty()
        uploader = intent.getStringExtra(EXTRA_UPLOADER).orEmpty()
        thumbnail = intent.getStringExtra(EXTRA_THUMBNAIL)
        audioOnly = intent.getBooleanExtra(EXTRA_AUDIO_ONLY, false)

        val id = videoId
        if (id.isNullOrEmpty()) {
            finish()
            return
        }

        playerView = findViewById(R.id.player)
        audioInfo = findViewById(R.id.audioInfo)
        modeButton = findViewById(R.id.modeButton)
        titleText = findViewById(R.id.playerTitle)
        uploaderText = findViewById(R.id.playerUploader)
        audioThumb = findViewById(R.id.audioThumb)
        audioTitle = findViewById(R.id.audioTitle)
        audioUploader = findViewById(R.id.audioUploader)

        titleText.text = title
        uploaderText.text = uploader
        audioTitle.text = title
        audioUploader.text = uploader
        ThumbLoader.load(thumbnail, audioThumb)

        findViewById<View>(R.id.back).setOnClickListener { finish() }
        modeButton.setOnClickListener {
            audioOnly = !audioOnly
            applyMode()
            PlaybackService.play(this, id, title, uploader, thumbnail, audioOnly)
        }

        applyMode()
        if (PlaybackService.instance?.isCurrent(id) != true) {
            PlaybackService.play(this, id, title, uploader, thumbnail, audioOnly)
        }

        scope.launch {
            PlaybackService.playerFlow.collect { player ->
                if (player == null) {
                    playerView.player = null
                } else if (playerView.player !== player) {
                    playerView.player = player
                }
            }
        }
        scope.launch {
            PlaybackService.errorFlow.collect { message ->
                if (!message.isNullOrEmpty()) {
                    Toast.makeText(this@PlayerActivity, message, Toast.LENGTH_LONG).show()
                }
            }
        }
    }

    private fun applyMode() {
        audioInfo.visibility = if (audioOnly) View.VISIBLE else View.GONE
        playerView.keepScreenOn = !audioOnly
        modeButton.text = getString(if (audioOnly) R.string.switch_to_video else R.string.switch_to_audio)
    }

    override fun onStart() {
        super.onStart()
        PlaybackService.playerFlow.value?.let { playerView.player = it }
    }

    override fun onStop() {
        playerView.player = null
        super.onStop()
    }

    override fun onDestroy() {
        scope.cancel()
        super.onDestroy()
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        setIntent(intent)
        val id = intent.getStringExtra(EXTRA_ID) ?: return
        videoId = id
        title = intent.getStringExtra(EXTRA_TITLE).orEmpty()
        uploader = intent.getStringExtra(EXTRA_UPLOADER).orEmpty()
        thumbnail = intent.getStringExtra(EXTRA_THUMBNAIL)
        audioOnly = intent.getBooleanExtra(EXTRA_AUDIO_ONLY, false)
        titleText.text = title
        uploaderText.text = uploader
        audioTitle.text = title
        audioUploader.text = uploader
        ThumbLoader.load(thumbnail, audioThumb)
        applyMode()
        if (PlaybackService.instance?.isCurrent(id) != true) {
            PlaybackService.play(this, id, title, uploader, thumbnail, audioOnly)
        }
    }

    companion object {
        const val EXTRA_ID = "id"
        const val EXTRA_TITLE = "title"
        const val EXTRA_UPLOADER = "uploader"
        const val EXTRA_THUMBNAIL = "thumbnail"
        const val EXTRA_AUDIO_ONLY = "audio_only"

        fun start(context: Context, item: VideoItem, audioOnly: Boolean) {
            val intent = Intent(context, PlayerActivity::class.java)
                .putExtra(EXTRA_ID, item.id)
                .putExtra(EXTRA_TITLE, item.title)
                .putExtra(EXTRA_UPLOADER, item.uploader)
                .putExtra(EXTRA_THUMBNAIL, item.thumbnail)
                .putExtra(EXTRA_AUDIO_ONLY, audioOnly)
            context.startActivity(intent)
        }
    }
}
