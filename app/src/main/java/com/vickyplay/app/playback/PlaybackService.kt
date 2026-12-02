package com.vickyplay.app.playback

import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.util.Base64
import androidx.media3.common.AudioAttributes
import androidx.media3.common.C
import androidx.media3.common.MediaItem
import androidx.media3.common.MediaMetadata
import androidx.media3.common.MimeTypes
import androidx.media3.common.Player
import androidx.media3.common.audio.AudioProcessor
import androidx.media3.common.util.UnstableApi
import androidx.media3.datasource.DefaultDataSource
import androidx.media3.exoplayer.DefaultRenderersFactory
import androidx.media3.exoplayer.ExoPlayer
import androidx.media3.exoplayer.audio.DefaultAudioSink
import androidx.media3.exoplayer.dash.DashMediaSource
import androidx.media3.exoplayer.hls.HlsMediaSource
import androidx.media3.exoplayer.source.MediaSource
import androidx.media3.exoplayer.source.MergingMediaSource
import androidx.media3.exoplayer.source.ProgressiveMediaSource
import androidx.media3.session.MediaSession
import androidx.media3.session.MediaSessionService
import com.vickyplay.app.api.obj.Streams
import com.vickyplay.app.audio.DjEngine
import com.vickyplay.app.extractor.Extractor
import com.vickyplay.app.extractor.VideoItem
import com.vickyplay.app.helpers.DashHelper
import com.vickyplay.app.helpers.DisplayHelper
import com.vickyplay.app.player.SabrMediaSource
import com.vickyplay.app.player.manifest.SabrManifest
import com.vickyplay.app.ui.AudioPlayerActivity
import com.vickyplay.app.ui.PlayerActivity
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

data class NowPlaying(
    val id: String,
    val title: String,
    val uploader: String,
    val thumbnail: String?,
    val audioOnly: Boolean,
    val index: Int,
    val total: Int,
)

@UnstableApi
class PlaybackService : MediaSessionService() {
    private var mediaSession: MediaSession? = null
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main)

    lateinit var player: ExoPlayer
        private set

    private val queue = mutableListOf<VideoItem>()
    private var queueIndex = -1
    private var loadToken = 0

    private var currentId: String? = null
    private var currentTitle: String? = null
    private var currentUploader: String? = null
    private var currentThumbnail: String? = null
    private var currentAudioOnly = false
    private var currentStreams: Streams? = null
    private var currentSourceUsedSabr = false
    private var fallbackStage = 0

    override fun onCreate() {
        super.onCreate()
        val audioSink = DefaultAudioSink.Builder(this)
            .setAudioProcessors(arrayOf<AudioProcessor>(DjEngine.processor))
            .setEnableFloatOutput(false)
            .build()
        val renderersFactory = object : DefaultRenderersFactory(this) {
            override fun buildAudioSink(
                context: Context,
                enableFloatOutput: Boolean,
                enableAudioTrackPlaybackParams: Boolean,
            ) = audioSink
        }

        player = ExoPlayer.Builder(this, renderersFactory)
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

        player.addListener(object : Player.Listener {
            override fun onAudioSessionIdChanged(audioSessionId: Int) {
                DjEngine.onAudioSessionIdChanged(audioSessionId)
            }

            override fun onPlayerError(error: androidx.media3.common.PlaybackException) {
                val item = queue.getOrNull(queueIndex)
                val streams = currentStreams

                if (fallbackStage == 0 && currentSourceUsedSabr &&
                    item != null && streams != null
                ) {
                    fallbackStage = 1
                    runCatching {
                        val mediaItem = buildMediaItem(item.id, streams, item.title, item.uploader, item.thumbnail)
                        player.setMediaSource(buildWithoutSabr(streams, mediaItem, currentAudioOnly))
                        player.prepare()
                        player.playWhenReady = true
                    }.onSuccess {
                        return
                    }.onFailure {
                        errorFlow.value = it.message ?: error.message
                    }
                }

                if (fallbackStage <= 1 && item != null) {
                    fallbackStage = 2
                    val token = loadToken
                    val audioOnly = currentAudioOnly
                    scope.launch {
                        try {
                            val remote = withContext(Dispatchers.IO) { Extractor.remoteStreams(item.id) }
                            if (token != loadToken) return@launch
                            currentStreams = remote
                            currentSourceUsedSabr = false
                            val mediaItem = buildMediaItem(item.id, remote, item.title, item.uploader, item.thumbnail)
                            val source = withContext(Dispatchers.Default) {
                                buildSource(item.id, remote, mediaItem, audioOnly)
                            }
                            if (token != loadToken) return@launch
                            player.setMediaSource(source)
                            player.prepare()
                            player.playWhenReady = true
                        } catch (t: Throwable) {
                            errorFlow.value = t.message ?: error.message
                        }
                    }
                    return
                }

                errorFlow.value = error.message ?: error.errorCodeName
            }

            override fun onPlaybackStateChanged(playbackState: Int) {
                if (playbackState == Player.STATE_ENDED) {
                    next()
                }
            }
        })

        mediaSession = MediaSession.Builder(this, player)
            .setSessionActivity(openPlayerIntent())
            .build()

        instance = this
        playerFlow.value = player
    }

    override fun onGetSession(controllerInfo: MediaSession.ControllerInfo): MediaSession? = mediaSession

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        super.onStartCommand(intent, flags, startId)
        when (intent?.action) {
            ACTION_PLAY -> {
                val id = intent.getStringExtra(EXTRA_ID) ?: return START_NOT_STICKY
                play(
                    id = id,
                    title = intent.getStringExtra(EXTRA_TITLE).orEmpty(),
                    uploader = intent.getStringExtra(EXTRA_UPLOADER).orEmpty(),
                    thumbnail = intent.getStringExtra(EXTRA_THUMBNAIL),
                    audioOnly = intent.getBooleanExtra(EXTRA_AUDIO_ONLY, false),
                )
            }

            ACTION_PLAY_QUEUE -> {
                @Suppress("DEPRECATION")
                val items = intent.getSerializableExtra(EXTRA_QUEUE) as? ArrayList<VideoItem>
                if (!items.isNullOrEmpty()) {
                    playQueue(
                        items = items,
                        index = intent.getIntExtra(EXTRA_INDEX, 0),
                        audioOnly = intent.getBooleanExtra(EXTRA_AUDIO_ONLY, false),
                    )
                }
            }
        }
        return START_NOT_STICKY
    }

    private fun play(id: String, title: String, uploader: String, thumbnail: String?, audioOnly: Boolean) {
        queue.clear()
        queue.add(VideoItem(id, title, uploader, thumbnail, 0))
        queueIndex = 0
        currentAudioOnly = audioOnly
        playCurrent()
    }

    fun playQueue(items: List<VideoItem>, index: Int, audioOnly: Boolean) {
        if (items.isEmpty()) return
        queue.clear()
        queue.addAll(items)
        queueIndex = index.coerceIn(0, queue.lastIndex)
        currentAudioOnly = audioOnly
        playCurrent()
    }

    private fun playCurrent() {
        val item = queue.getOrNull(queueIndex) ?: return
        val token = ++loadToken

        currentId = item.id
        currentTitle = item.title
        currentUploader = item.uploader
        currentThumbnail = item.thumbnail
        errorFlow.value = null
        fallbackStage = 0
        mediaSession?.setSessionActivity(
            openPlayerIntent(item.id, item.title, item.uploader, item.thumbnail, currentAudioOnly),
        )
        player.trackSelectionParameters = player.trackSelectionParameters.buildUpon()
            .setTrackTypeDisabled(C.TRACK_TYPE_VIDEO, currentAudioOnly)
            .build()
        nowPlayingFlow.value = NowPlaying(
            id = item.id,
            title = item.title,
            uploader = item.uploader,
            thumbnail = item.thumbnail,
            audioOnly = currentAudioOnly,
            index = queueIndex,
            total = queue.size,
        )

        scope.launch {
            try {
                val streams = withContext(Dispatchers.IO) { Extractor.streams(item.id) }
                if (token != loadToken) return@launch
                currentStreams = streams
                currentSourceUsedSabr = streams.serverAbrStreamingUrl != null &&
                    streams.videoPlaybackUstreamerConfig != null &&
                    !streams.isLive
                val mediaItem = buildMediaItem(item.id, streams, item.title, item.uploader, item.thumbnail)
                val source = withContext(Dispatchers.Default) {
                    buildSource(item.id, streams, mediaItem, currentAudioOnly)
                }
                if (token != loadToken) return@launch
                player.setMediaSource(source)
                player.prepare()
                player.playWhenReady = true
            } catch (t: Throwable) {
                if (token == loadToken) {
                    errorFlow.value = t.message ?: t.javaClass.simpleName
                }
            }
        }
    }

    fun retryWithMode(audioOnly: Boolean) {
        currentAudioOnly = audioOnly
        playCurrent()
    }

    fun toggleMode() {
        retryWithMode(!currentAudioOnly)
    }

    fun next() {
        if (queueIndex < queue.lastIndex) {
            queueIndex += 1
            playCurrent()
        }
    }

    fun previous() {
        if (queueIndex > 0) {
            queueIndex -= 1
            playCurrent()
        } else if (::player.isInitialized) {
            player.seekTo(0)
        }
    }

    fun togglePlayPause() {
        if (!::player.isInitialized) return
        if (player.isPlaying) player.pause() else player.play()
    }

    fun pause() {
        if (::player.isInitialized) player.pause()
    }

    fun seekTo(positionMs: Long) {
        if (::player.isInitialized) player.seekTo(positionMs)
    }

    fun currentPosition(): Long = if (::player.isInitialized) player.currentPosition else 0L

    fun duration(): Long = if (::player.isInitialized) player.duration.coerceAtLeast(0L) else 0L

    fun isPlaying(): Boolean = ::player.isInitialized && player.isPlaying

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
        audioOnly: Boolean,
    ): MediaSource {
        val sabrUrl = streams.serverAbrStreamingUrl
        val ustreamerConfig = streams.videoPlaybackUstreamerConfig
        val hasSabr = sabrUrl != null && ustreamerConfig != null && !streams.isLive

        if (hasSabr) {
            val manifest = SabrManifest(id, streams)
            val sabrItem = mediaItem.buildUpon()
                .setUri(sabrUrl)
                .setMimeType("application/vnd.yt-ump")
                .build()
            return SabrMediaSource.Factory(manifest).createMediaSource(sabrItem)
        }

        return buildWithoutSabr(streams, mediaItem, audioOnly)
    }

    private fun buildWithoutSabr(
        streams: Streams,
        mediaItem: MediaItem,
        audioOnly: Boolean,
    ): MediaSource {
        // DASH generated from the separated audio/video streams. This is the
        // main path in LibreTube and is what actually plays when SABR is
        // unavailable and the progressive URLs are blocked.
        buildDashSource(streams, mediaItem)?.let { return it }

        // HLS is the last adaptive fallback before progressive playback.
        // Audio-only playback uses the same adaptive sources as the video
        // player and simply disables the video track in the track selector.
        if (!streams.hls.isNullOrEmpty()) {
            val hlsItem = mediaItem.buildUpon()
                .setUri(streams.hls)
                .setMimeType(MimeTypes.APPLICATION_M3U8)
                .build()
            return HlsMediaSource.Factory(DefaultDataSource.Factory(this))
                .createMediaSource(hlsItem)
        }

        return buildProgressiveSource(streams, mediaItem, audioOnly)
    }

    private fun buildDashSource(
        streams: Streams,
        mediaItem: MediaItem,
    ): MediaSource? {
        // Audio-only playback keeps using DASH and just disables the video
        // track, exactly like LibreTube. This was the main reason audio mode
        // fell back to blocked progressive URLs before.
        if (streams.isLive) {
            val liveDash = streams.dash
            if (liveDash.isNullOrBlank()) return null
            val dashItem = mediaItem.buildUpon()
                .setUri(liveDash)
                .setMimeType(MimeTypes.APPLICATION_MPD)
                .build()
            return DashMediaSource.Factory(DefaultDataSource.Factory(this))
                .createMediaSource(dashItem)
        }

        if (!DashHelper.canBuild(streams)) return null

        val dashUri = runCatching {
            val manifest = DashHelper.createManifest(
                streams,
                DisplayHelper.supportsHdr(this),
            )
            if (manifest.isEmpty()) return@runCatching null
            val encoded = Base64.encodeToString(
                manifest.toByteArray(Charsets.UTF_8),
                Base64.NO_WRAP,
            )
            "data:application/dash+xml;charset=utf-8;base64,$encoded"
        }.getOrNull()

        if (dashUri.isNullOrEmpty()) return null

        val dashItem = mediaItem.buildUpon()
            .setUri(dashUri)
            .setMimeType(MimeTypes.APPLICATION_MPD)
            .build()
        return DashMediaSource.Factory(DefaultDataSource.Factory(this))
            .createMediaSource(dashItem)
    }

    private fun buildProgressiveSource(
        streams: Streams,
        mediaItem: MediaItem,
        audioOnly: Boolean,
    ): MediaSource {
        val dataSourceFactory = DefaultDataSource.Factory(this)

        val audioUrl = streams.audioStreams
            .filter { !it.url.isNullOrEmpty() }
            .maxByOrNull { it.bitrate ?: 0 }
            ?.url
        val separateVideoUrl = streams.videoStreams
            .filter { it.videoOnly == true && !it.url.isNullOrEmpty() }
            .maxByOrNull { it.height ?: 0 }
            ?.url
        val muxedUrl = streams.videoStreams
            .filter { it.videoOnly != true && !it.url.isNullOrEmpty() }
            .maxByOrNull { it.height ?: 0 }
            ?.url

        if (!audioOnly) {
            if (!separateVideoUrl.isNullOrEmpty() && !audioUrl.isNullOrEmpty()) {
                val videoSource = ProgressiveMediaSource.Factory(dataSourceFactory)
                    .createMediaSource(mediaItem.buildUpon().setUri(separateVideoUrl).build())
                val audioSource = ProgressiveMediaSource.Factory(dataSourceFactory)
                    .createMediaSource(mediaItem.buildUpon().setUri(audioUrl).build())
                return MergingMediaSource(videoSource, audioSource)
            }
            if (!muxedUrl.isNullOrEmpty()) {
                return ProgressiveMediaSource.Factory(dataSourceFactory)
                    .createMediaSource(mediaItem.buildUpon().setUri(muxedUrl).build())
            }
        }

        if (!audioUrl.isNullOrEmpty()) {
            return ProgressiveMediaSource.Factory(dataSourceFactory)
                .createMediaSource(mediaItem.buildUpon().setUri(audioUrl).build())
        }

        if (!muxedUrl.isNullOrEmpty()) {
            return ProgressiveMediaSource.Factory(dataSourceFactory)
                .createMediaSource(mediaItem.buildUpon().setUri(muxedUrl).build())
        }

        if (!separateVideoUrl.isNullOrEmpty()) {
            return ProgressiveMediaSource.Factory(dataSourceFactory)
                .createMediaSource(mediaItem.buildUpon().setUri(separateVideoUrl).build())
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
        val target = if (audioOnly) AudioPlayerActivity::class.java else PlayerActivity::class.java
        val intent = Intent(this, target)
            .addFlags(Intent.FLAG_ACTIVITY_SINGLE_TOP or Intent.FLAG_ACTIVITY_CLEAR_TOP)
            .putExtra(PlayerActivity.EXTRA_ID, id)
            .putExtra(PlayerActivity.EXTRA_TITLE, title)
            .putExtra(PlayerActivity.EXTRA_UPLOADER, uploader)
            .putExtra(PlayerActivity.EXTRA_THUMBNAIL, thumbnail)
            .putExtra(PlayerActivity.EXTRA_AUDIO_ONLY, audioOnly)
        return PendingIntent.getActivity(
            this,
            if (audioOnly) 1 else 0,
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
        DjEngine.detach()
        mediaSession?.release()
        mediaSession = null
        if (::player.isInitialized) player.release()
        instance = null
        playerFlow.value = null
        nowPlayingFlow.value = null
        super.onDestroy()
    }

    companion object {
        const val ACTION_PLAY = "com.vickyplay.app.action.PLAY"
        const val ACTION_PLAY_QUEUE = "com.vickyplay.app.action.PLAY_QUEUE"
        const val EXTRA_ID = "id"
        const val EXTRA_TITLE = "title"
        const val EXTRA_UPLOADER = "uploader"
        const val EXTRA_THUMBNAIL = "thumbnail"
        const val EXTRA_AUDIO_ONLY = "audio_only"
        const val EXTRA_QUEUE = "queue"
        const val EXTRA_INDEX = "index"

        @Volatile
        var instance: PlaybackService? = null
            private set

        val playerFlow = MutableStateFlow<ExoPlayer?>(null)
        val errorFlow = MutableStateFlow<String?>(null)
        val nowPlayingFlow = MutableStateFlow<NowPlaying?>(null)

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

        fun playQueue(context: Context, items: List<VideoItem>, index: Int, audioOnly: Boolean) {
            if (items.isEmpty()) return
            val instance = instance
            if (instance != null) {
                instance.playQueue(items, index, audioOnly)
                return
            }
            val intent = Intent(context, PlaybackService::class.java)
                .setAction(ACTION_PLAY_QUEUE)
                .putExtra(EXTRA_QUEUE, ArrayList(items))
                .putExtra(EXTRA_INDEX, index)
                .putExtra(EXTRA_AUDIO_ONLY, audioOnly)
            context.startService(intent)
        }
    }
}
