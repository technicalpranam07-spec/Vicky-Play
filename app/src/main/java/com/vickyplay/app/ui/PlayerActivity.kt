package com.vickyplay.app.ui

import android.app.PictureInPictureParams
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.content.res.Configuration
import android.os.Build
import android.os.Bundle
import android.util.Rational
import android.view.View
import android.view.ViewGroup
import android.widget.ImageView
import android.widget.TextView
import android.widget.Toast
import androidx.activity.OnBackPressedCallback
import androidx.appcompat.app.AppCompatActivity
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.lifecycleScope
import androidx.lifecycle.repeatOnLifecycle
import androidx.media3.common.util.UnstableApi
import androidx.media3.ui.PlayerView
import androidx.recyclerview.widget.LinearLayoutManager
import androidx.recyclerview.widget.RecyclerView
import com.vickyplay.app.R
import com.vickyplay.app.data.FavItem
import com.vickyplay.app.data.FavouriteStore
import com.vickyplay.app.extractor.Extractor
import com.vickyplay.app.extractor.VideoItem
import com.vickyplay.app.playback.PlaybackService
import com.vickyplay.app.ui.theme.ThemeManager
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

@UnstableApi
class PlayerActivity : AppCompatActivity() {

    private lateinit var playerView: PlayerView
    private lateinit var titleText: TextView
    private lateinit var uploaderText: TextView
    private lateinit var heart: ImageView
    private lateinit var modeButton: TextView
    private lateinit var relatedLabel: TextView
    private lateinit var relatedAdapter: VideoAdapter

    private var videoId: String? = null
    private var title: String = ""
    private var uploader: String = ""
    private var thumbnail: String? = null
    private var relatedJob: Job? = null
    private var inPip = false
    private var allowPipOnLeave = true

    override fun onCreate(savedInstanceState: Bundle?) {
        ThemeManager.apply(this)
        super.onCreate(savedInstanceState)
        setContentView(R.layout.activity_player)
        ThemeManager.applyBackground(findViewById(R.id.root))

        videoId = intent.getStringExtra(EXTRA_ID)
        title = intent.getStringExtra(EXTRA_TITLE).orEmpty()
        uploader = intent.getStringExtra(EXTRA_UPLOADER).orEmpty()
        thumbnail = intent.getStringExtra(EXTRA_THUMBNAIL)

        val id = videoId
        if (id.isNullOrEmpty()) {
            finish()
            return
        }

        playerView = findViewById(R.id.player)
        titleText = findViewById(R.id.playerTitle)
        uploaderText = findViewById(R.id.playerUploader)
        heart = findViewById(R.id.heart)
        modeButton = findViewById(R.id.modeButton)
        relatedLabel = findViewById(R.id.relatedLabel)
        val relatedList = findViewById<RecyclerView>(R.id.relatedList)

        relatedAdapter = VideoAdapter(
            layoutRes = R.layout.item_video_large,
            onClick = ::openVideo,
        )
        relatedList.layoutManager = LinearLayoutManager(this)
        relatedList.adapter = relatedAdapter

        findViewById<View>(R.id.back).setOnClickListener { handleBack() }
        onBackPressedDispatcher.addCallback(this, object : OnBackPressedCallback(true) {
            override fun handleOnBackPressed() {
                handleBack()
            }
        })
        heart.setOnClickListener { toggleFavourite() }
        modeButton.setOnClickListener { switchToAudio() }

        bindUi()
        updateHeart()
        loadRelated(id)

        if (PlaybackService.instance?.isCurrent(id) != true) {
            PlaybackService.play(this, id, title, uploader, thumbnail, false)
        }

        lifecycleScope.launch {
            repeatOnLifecycle(Lifecycle.State.STARTED) {
                launch {
                    PlaybackService.playerFlow.collect { player ->
                        if (player == null) {
                            playerView.player = null
                        } else if (playerView.player !== player) {
                            playerView.player = player
                        }
                    }
                }
                launch {
                    PlaybackService.nowPlayingFlow.collect { np ->
                        if (np != null && np.id == videoId) {
                            if (np.title.isNotEmpty()) title = np.title
                            if (np.uploader.isNotEmpty()) uploader = np.uploader
                            if (np.thumbnail != null) thumbnail = np.thumbnail
                            bindUi()
                            updateHeart()
                        }
                    }
                }
                launch {
                    PlaybackService.errorFlow.collect { message ->
                        if (!message.isNullOrEmpty()) {
                            Toast.makeText(this@PlayerActivity, message, Toast.LENGTH_LONG).show()
                        }
                    }
                }
            }
        }
    }

    private fun bindUi() {
        titleText.text = title
        uploaderText.text = uploader
        modeButton.setText(R.string.switch_to_audio)
        playerView.keepScreenOn = true
    }

    private fun openVideo(item: VideoItem) {
        videoId = item.id
        title = item.title
        uploader = item.uploader
        thumbnail = item.thumbnail
        bindUi()
        updateHeart()
        if (PlaybackService.instance?.isCurrent(item.id) != true) {
            PlaybackService.play(this, item.id, item.title, item.uploader, item.thumbnail, false)
        }
        loadRelated(item.id)
    }

    private fun loadRelated(id: String) {
        relatedJob?.cancel()
        relatedJob = lifecycleScope.launch {
            val items = runCatching {
                withContext(Dispatchers.IO) { Extractor.related(id) }
            }.getOrDefault(emptyList())
            if (videoId != id) return@launch
            relatedAdapter.submit(items, false)
            val hasItems = items.isNotEmpty()
            relatedLabel.visibility = if (hasItems) View.VISIBLE else View.GONE
            relatedLabel.parent?.let { parent ->
                if (parent is View) parent.requestLayout()
            }
        }
    }

    private fun toggleFavourite() {
        val id = videoId ?: return
        val added = FavouriteStore.toggle(
            FavItem(
                id = id,
                title = title,
                uploader = uploader,
                thumbnail = thumbnail,
                duration = 0L,
                type = FavItem.TYPE_VIDEO,
            ),
        )
        updateHeart()
        Toast.makeText(
            this,
            if (added) R.string.added_fav else R.string.removed_fav,
            Toast.LENGTH_SHORT,
        ).show()
    }

    private fun updateHeart() {
        val id = videoId
        val fav = id != null && FavouriteStore.isFavourite(id)
        heart.setImageResource(if (fav) R.drawable.ic_favourite_filled else R.drawable.ic_favourite)
        heart.imageTintList = android.content.res.ColorStateList.valueOf(
            if (fav) ThemeManager.accent(this) else ThemeManager.text(this),
        )
    }

    private fun switchToAudio() {
        val id = videoId ?: return
        val svc = PlaybackService.instance
        val wasPlaying = svc?.isAudioOnly() == false
        allowPipOnLeave = false
        if (svc != null) {
            svc.retryWithMode(true)
        } else {
            PlaybackService.play(this, id, title, uploader, thumbnail, true)
        }
        if (wasPlaying || svc == null) {
            startActivity(Intent(this, AudioPlayerActivity::class.java))
        }
        finish()
    }

    private fun handleBack() {
        if (enterPipIfPlaying()) return
        finish()
    }

    private fun enterPipIfPlaying(): Boolean {
        val service = PlaybackService.instance ?: return false
        if (!service.isPlaying()) return false
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.O) return false
        if (!packageManager.hasSystemFeature(PackageManager.FEATURE_PICTURE_IN_PICTURE)) return false
        return try {
            val params = PictureInPictureParams.Builder()
                .setAspectRatio(Rational(16, 9))
                .build()
            enterPictureInPictureMode(params)
        } catch (t: Throwable) {
            false
        }
    }

    override fun onUserLeaveHint() {
        super.onUserLeaveHint()
        if (allowPipOnLeave) enterPipIfPlaying()
    }

    override fun onPictureInPictureModeChanged(
        isInPictureInPictureMode: Boolean,
        newConfig: Configuration,
    ) {
        super.onPictureInPictureModeChanged(isInPictureInPictureMode, newConfig)
        applyPipUi(isInPictureInPictureMode)
    }

    private fun applyPipUi(pip: Boolean) {
        inPip = pip
        val container = findViewById<View>(R.id.videoContainer)
        val content = findViewById<View>(R.id.content)
        findViewById<View>(R.id.back).visibility = if (pip) View.GONE else View.VISIBLE
        content.visibility = if (pip) View.GONE else View.VISIBLE
        playerView.useController = !pip
        val params = container.layoutParams
        params.height = if (pip) ViewGroup.LayoutParams.MATCH_PARENT else ViewGroup.LayoutParams.WRAP_CONTENT
        container.layoutParams = params
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        setIntent(intent)
        val id = intent.getStringExtra(EXTRA_ID) ?: return
        videoId = id
        title = intent.getStringExtra(EXTRA_TITLE).orEmpty()
        uploader = intent.getStringExtra(EXTRA_UPLOADER).orEmpty()
        thumbnail = intent.getStringExtra(EXTRA_THUMBNAIL)
        bindUi()
        updateHeart()
        loadRelated(id)
        if (PlaybackService.instance?.isCurrent(id) != true) {
            PlaybackService.play(this, id, title, uploader, thumbnail, false)
        }
    }

    override fun onStart() {
        super.onStart()
        ThemeManager.setBackgroundActive(findViewById(R.id.root), true)
        PlaybackService.playerFlow.value?.let { playerView.player = it }
    }

    override fun onStop() {
        ThemeManager.setBackgroundActive(findViewById(R.id.root), false)
        if (!inPip) playerView.player = null
        super.onStop()
    }

    override fun onDestroy() {
        relatedJob?.cancel()
        super.onDestroy()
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
