package com.vickyplay.app.ui

import android.content.Intent
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.widget.ImageView
import android.widget.SeekBar
import android.widget.TextView
import androidx.appcompat.app.AppCompatActivity
import androidx.core.view.isVisible
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.lifecycleScope
import androidx.lifecycle.repeatOnLifecycle
import com.vickyplay.app.R
import com.vickyplay.app.data.FavItem
import com.vickyplay.app.data.FavouriteStore
import com.vickyplay.app.playback.NowPlaying
import com.vickyplay.app.playback.PlaybackService
import com.vickyplay.app.ui.theme.ThemeManager
import com.vickyplay.app.util.Format
import kotlinx.coroutines.launch

class AudioPlayerActivity : AppCompatActivity() {

    private lateinit var art: ImageView
    private lateinit var songTitle: TextView
    private lateinit var songUploader: TextView
    private lateinit var heart: ImageView
    private lateinit var playPause: ImageView
    private lateinit var seekBar: SeekBar
    private lateinit var currentTime: TextView
    private lateinit var totalTime: TextView
    private lateinit var queueText: TextView
    private lateinit var errorText: TextView

    private val handler = Handler(Looper.getMainLooper())
    private var dragging = false

    private val ticker = object : Runnable {
        override fun run() {
            updateProgress()
            handler.postDelayed(this, 500)
        }
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        ThemeManager.apply(this)
        super.onCreate(savedInstanceState)
        setContentView(R.layout.activity_audio_player)
        ThemeManager.applyBackground(findViewById(R.id.root))

        art = findViewById(R.id.art)
        songTitle = findViewById(R.id.songTitle)
        songUploader = findViewById(R.id.songUploader)
        heart = findViewById(R.id.heart)
        playPause = findViewById(R.id.playPause)
        seekBar = findViewById(R.id.seekBar)
        currentTime = findViewById(R.id.currentTime)
        totalTime = findViewById(R.id.totalTime)
        queueText = findViewById(R.id.queueText)
        errorText = findViewById(R.id.errorText)

        findViewById<ImageView>(R.id.back).setOnClickListener { finish() }

        playPause.setOnClickListener {
            PlaybackService.instance?.togglePlayPause()
            handler.postDelayed({ updateProgress() }, 150)
        }
        findViewById<ImageView>(R.id.prev).setOnClickListener {
            PlaybackService.instance?.previous()
        }
        findViewById<ImageView>(R.id.next).setOnClickListener {
            PlaybackService.instance?.next()
        }
        heart.setOnClickListener { toggleFavourite() }

        seekBar.setOnSeekBarChangeListener(object : SeekBar.OnSeekBarChangeListener {
            override fun onProgressChanged(sb: SeekBar, progress: Int, fromUser: Boolean) {
                if (fromUser) {
                    val duration = PlaybackService.instance?.duration() ?: 0L
                    currentTime.text = Format.durationMillis(duration * progress / 1000)
                }
            }

            override fun onStartTrackingTouch(sb: SeekBar) {
                dragging = true
            }

            override fun onStopTrackingTouch(sb: SeekBar) {
                dragging = false
                val duration = PlaybackService.instance?.duration() ?: 0L
                if (duration > 0) {
                    PlaybackService.instance?.seekTo(duration * sb.progress / 1000)
                }
            }
        })

        findViewById<TextView>(R.id.switchVideo).setOnClickListener {
            val np = PlaybackService.nowPlayingFlow.value
            PlaybackService.instance?.retryWithMode(false)
            startActivity(
                Intent(this, PlayerActivity::class.java)
                    .putExtra(PlayerActivity.EXTRA_ID, np?.id)
                    .putExtra(PlayerActivity.EXTRA_TITLE, np?.title)
                    .putExtra(PlayerActivity.EXTRA_UPLOADER, np?.uploader)
                    .putExtra(PlayerActivity.EXTRA_THUMBNAIL, np?.thumbnail)
                    .putExtra(PlayerActivity.EXTRA_AUDIO_ONLY, false),
            )
            finish()
        }

        lifecycleScope.launch {
            repeatOnLifecycle(Lifecycle.State.STARTED) {
                PlaybackService.nowPlayingFlow.collect { bind(it) }
            }
        }
        lifecycleScope.launch {
            repeatOnLifecycle(Lifecycle.State.STARTED) {
                PlaybackService.errorFlow.collect { message ->
                    errorText.isVisible = !message.isNullOrBlank()
                    errorText.text = message.orEmpty()
                }
            }
        }
    }

    override fun onStart() {
        super.onStart()
        ThemeManager.setBackgroundActive(findViewById(R.id.root), true)
        handler.post(ticker)
    }

    override fun onStop() {
        ThemeManager.setBackgroundActive(findViewById(R.id.root), false)
        handler.removeCallbacks(ticker)
        super.onStop()
    }

    private fun bind(np: NowPlaying?) {
        if (np == null) {
            songTitle.text = getString(R.string.nothing_playing)
            songUploader.text = ""
            queueText.text = ""
            return
        }
        songTitle.text = np.title
        songUploader.text = np.uploader
        ThumbLoader.load(np.thumbnail, art)
        queueText.text = if (np.total > 1) "${np.index + 1} of ${np.total}" else ""
        updateHeart(np)
        updateProgress()
    }

    private fun updateHeart(np: NowPlaying) {
        val fav = FavouriteStore.isFavourite(np.id)
        heart.setImageResource(if (fav) R.drawable.ic_favourite_filled else R.drawable.ic_favourite)
        heart.setColorFilter(if (fav) ThemeManager.accent(this) else ThemeManager.text(this))
    }

    private fun toggleFavourite() {
        val np = PlaybackService.nowPlayingFlow.value ?: return
        FavouriteStore.toggle(
            FavItem(
                id = np.id,
                title = np.title,
                uploader = np.uploader,
                thumbnail = np.thumbnail,
                duration = 0,
                type = if (np.audioOnly) FavItem.TYPE_AUDIO else FavItem.TYPE_VIDEO,
            ),
        )
        updateHeart(np)
    }

    private fun updateProgress() {
        val service = PlaybackService.instance ?: return
        val duration = service.duration()
        val position = service.currentPosition()
        if (!dragging && duration > 0) {
            seekBar.progress = (position * 1000 / duration).toInt().coerceIn(0, 1000)
            currentTime.text = Format.durationMillis(position)
        }
        totalTime.text = Format.durationMillis(duration)
        playPause.setImageResource(if (service.isPlaying()) R.drawable.ic_pause else R.drawable.ic_play)
    }
}
