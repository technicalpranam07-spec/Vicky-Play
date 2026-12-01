package com.vickyplay.app.playback

import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import androidx.media3.common.AudioAttributes
import androidx.media3.common.C
import androidx.media3.common.MediaItem
import androidx.media3.common.MediaMetadata
import androidx.media3.common.util.UnstableApi
import androidx.media3.datasource.DefaultDataSource
import androidx.media3.exoplayer.ExoPlayer
import androidx.media3.exoplayer.hls.HlsMediaSource
import androidx.media3.exoplayer.source.MediaSource
import androidx.media3.exoplayer.source.MergingMediaSource
import androidx.media3.exoplayer.source.ProgressiveMediaSource
import androidx.media3.session.MediaSession
import androidx.media3.session.MediaSessionService
import com.vickyplay.app.api.obj.Streams
import com.vickyplay.app.extractor.Extractor
import com.vickyplay.app.player.SabrMediaSource
import com.vickyplay.app.player.manifest.SabrManifest
import com.vickyplay.app.ui.PlayerActivity
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

@UnstableApi
class PlaybackService : MediaSessionService() {
    private var mediaSession: MediaSession? = null
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main)

    lateinit var player: ExoPlayer
        private set

    private var currentId: String? = null
    private var currentTitle: String? = null
    private var currentUploader: String? = null
    private var currentThumbnail: String? = null
    private var currentAudioOnly = false

    override fun onCreate() {
        super.onCreate()
        player = ExoPlayer.Builder(this)
            .setAudioAttributes(
                AudioAttributes.Builder()
                    .setContentType(C.AUDIO_CONTENT_TYPE_MUSIC)
                    .setUsage(C.USAGE_MEDIA)
                    .build(),
                true,
            )
            .setHandleAudioBecomingNoisy(true)
            .setWakeMode(C.WAKE_MODE_NETWORK)
            .build()

        mediaSession = MediaSession.Builder(this, player)
            .setSessionActivity(openPlayerIntent())
            .build()

        instance = this
        playerFlow.value = player
    }

    override fun onGetSession(controllerInfo: MediaSession.ControllerInfo): MediaSession? = mediaSession

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        super.onStartCommand(intent, flags, startId)
        if (intent?.action == ACTION_PLAY) {
            val id = intent.getStringExtra(EXTRA_ID) ?: return START_NOT_STICKY
            val title = intent.getStringExtra(EXTRA_TITLE).orEmpty()
            val uploader = intent.getStringExtra(EXTRA_UPLOADER).orEmpty()
            val thumbnail = intent.getStringExtra(EXTRA_THUMBNAIL)
            val audioOnly = intent.getBooleanExtra(EXTRA_AUDIO_ONLY, false)
            play(id, title, uploader, thumbnail, audioOnly)
        }
        return START_NOT_STICKY
    }

    private fun play(id: String, title: String, uploader: String, thumbnail: String?, audioOnly: Boolean) {
        currentId = id
        currentTitle = title
        currentUploader = uploader
        currentThumbnail = thumbnail
        currentAudioOnly = audioOnly
        mediaSession?.setSessionActivity(openPlayerIntent(id, title, uploader, thumbnail, audioOnly))
        errorFlow.value = null
        player.trackSelectionParameters = player.trackSelectionParameters.buildUpon()
            .setTrackTypeDisabled(C.TRACK_TYPE_VIDEO, audioOnly)
            .build()

        scope.launch {
            try {
                val streams = withContext(Dispatchers.IO) { Extractor.streams(id) }
                val mediaItem = buildMediaItem(id, streams, title, uploader, thumbnail)
                val source = withContext(Dispatchers.Default) { buildSource(id, streams, mediaItem) }
                player.setMediaSource(source)
                player.prepare()
                player.playWhenReady = true
            } catch (t: Throwable) {
                errorFlow.value = t.message ?: t.javaClass.simpleName
            }
        }
    }

    fun retryWithMode(audioOnly: Boolean) {
        val id = currentId ?: return
        play(id, currentTitle.orEmpty(), currentUploader.orEmpty(), currentThumbnail, audioOnly)
    }

    fun toggleMode() {
        retryWithMode(!currentAudioOnly)
    }

    fun isAudioOnly() = currentAudioOnly

    fun isCurrent(id: String) = currentId == id

    private fun buildMediaItem(
        id: String,
        streams: Streams,
        title: String,
        uploader: String,
        thumbnail: String?,
    ): MediaItem {
        val artworkUrl = streams.thumbnailUrl.ifEmpty { thumbnail ?: "" }
        return MediaItem.Builder()
            .setUri("https://www.youtube.com/watch?v=$id")
            .setMediaId(id)
            .setMediaMetadata(
                MediaMetadata.Builder()
                    .setTitle(streams.title.ifEmpty { title })
                    .setArtist(streams.uploader.ifEmpty { uploader })
                    .setArtworkUri(artworkUrl.takeIf { it.isNotEmpty() }?.let(android.net.Uri::parse))
                    .build(),
            )
            .build()
    }

    private fun buildSource(
        id: String,
        streams: Streams,
        mediaItem: MediaItem,
    ): MediaSource {
        val sabrUrl = streams.serverAbrStreamingUrl
        val ustreamerConfig = streams.videoPlaybackUstreamerConfig
        val hasSabr = sabrUrl != null && ustreamerConfig != null && !streams.isLive

        if (hasSabr && streams.audioStreams.isNotEmpty()) {
            val manifest = SabrManifest(id, streams)
            val sabrItem = mediaItem.buildUpon()
                .setUri(sabrUrl)
                .setMimeType("application/vnd.yt-ump")
                .build()
            return SabrMediaSource.Factory(manifest).createMediaSource(sabrItem)
        }

        val hls = streams.hls
        val dataSourceFactory = DefaultDataSource.Factory(this)
        if (!hls.isNullOrEmpty()) {
            val hlsItem = mediaItem.buildUpon().setUri(hls).build()
            return HlsMediaSource.Factory(dataSourceFactory).createMediaSource(hlsItem)
        }

        val videoUrl = streams.videoStreams
            .filter { !it.url.isNullOrEmpty() }
            .maxByOrNull { it.height ?: 0 }
            ?.url
        val audioUrl = streams.audioStreams
            .filter { !it.url.isNullOrEmpty() }
            .maxByOrNull { it.bitrate ?: 0 }
            ?.url

        if (!videoUrl.isNullOrEmpty() && !audioUrl.isNullOrEmpty() && !currentAudioOnly) {
            val videoSource = ProgressiveMediaSource.Factory(dataSourceFactory)
                .createMediaSource(mediaItem.buildUpon().setUri(videoUrl).build())
            val audioSource = ProgressiveMediaSource.Factory(dataSourceFactory)
                .createMediaSource(mediaItem.buildUpon().setUri(audioUrl).build())
            return MergingMediaSource(videoSource, audioSource)
        }

        if (!audioUrl.isNullOrEmpty()) {
            return ProgressiveMediaSource.Factory(dataSourceFactory)
                .createMediaSource(mediaItem.buildUpon().setUri(audioUrl).build())
        }

        if (!videoUrl.isNullOrEmpty()) {
            return ProgressiveMediaSource.Factory(dataSourceFactory)
                .createMediaSource(mediaItem.buildUpon().setUri(videoUrl).build())
        }

        throw IllegalStateException("No playable stream found for this video")
    }

    private fun openPlayerIntent(
        id: String? = currentId,
        title: String? = currentTitle,
        uploader: String? = currentUploader,
        thumbnail: String? = currentThumbnail,
        audioOnly: Boolean = currentAudioOnly,
    ): PendingIntent {
        val intent = Intent(this, PlayerActivity::class.java)
            .addFlags(Intent.FLAG_ACTIVITY_SINGLE_TOP or Intent.FLAG_ACTIVITY_CLEAR_TOP)
            .putExtra(PlayerActivity.EXTRA_ID, id)
            .putExtra(PlayerActivity.EXTRA_TITLE, title)
            .putExtra(PlayerActivity.EXTRA_UPLOADER, uploader)
            .putExtra(PlayerActivity.EXTRA_THUMBNAIL, thumbnail)
            .putExtra(PlayerActivity.EXTRA_AUDIO_ONLY, audioOnly)
        return PendingIntent.getActivity(
            this,
            0,
            intent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
        )
    }

    override fun onTaskRemoved(rootIntent: Intent?) {
        if (player.mediaItemCount == 0 || !player.playWhenReady) {
            stopSelf()
        }
    }

    override fun onDestroy() {
        scope.cancel()
        mediaSession?.release()
        mediaSession = null
        if (::player.isInitialized) player.release()
        instance = null
        playerFlow.value = null
        super.onDestroy()
    }

    companion object {
        const val ACTION_PLAY = "com.vickyplay.app.action.PLAY"
        const val EXTRA_ID = "id"
        const val EXTRA_TITLE = "title"
        const val EXTRA_UPLOADER = "uploader"
        const val EXTRA_THUMBNAIL = "thumbnail"
        const val EXTRA_AUDIO_ONLY = "audio_only"

        @Volatile
        var instance: PlaybackService? = null
            private set

        val playerFlow = MutableStateFlow<ExoPlayer?>(null)
        val errorFlow = MutableStateFlow<String?>(null)

        fun play(
            context: Context,
            id: String,
            title: String,
            uploader: String,
            thumbnail: String?,
            audioOnly: Boolean,
        ) {
            val instance = instance
            if (instance != null) {
                instance.play(id, title, uploader, thumbnail, audioOnly)
                return
            }
            val intent = Intent(context, PlaybackService::class.java)
                .setAction(ACTION_PLAY)
                .putExtra(EXTRA_ID, id)
                .putExtra(EXTRA_TITLE, title)
                .putExtra(EXTRA_UPLOADER, uploader)
                .putExtra(EXTRA_THUMBNAIL, thumbnail)
                .putExtra(EXTRA_AUDIO_ONLY, audioOnly)
            context.startService(intent)
        }
    }
}
