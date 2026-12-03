package com.vickyplay.app.extractor

import android.util.Log
import com.vickyplay.app.api.InvidiousApi
import com.vickyplay.app.api.PipedApi
import com.vickyplay.app.api.YOUTUBE_FRONTEND_URL
import com.vickyplay.app.api.obj.PipedStream
import com.vickyplay.app.api.obj.RelatedVideo
import com.vickyplay.app.api.obj.Streams
import com.vickyplay.app.api.poToken.PoTokenGenerator
import com.vickyplay.app.util.NewPipeDownloaderImpl
import org.schabi.newpipe.extractor.Page
import org.schabi.newpipe.extractor.ServiceList
import org.schabi.newpipe.extractor.stream.AudioStream
import org.schabi.newpipe.extractor.stream.StreamInfo
import org.schabi.newpipe.extractor.stream.StreamType
import org.schabi.newpipe.extractor.stream.VideoStream
import org.schabi.newpipe.extractor.search.SearchInfo
import java.io.Serializable

data class VideoItem(
    val id: String,
    val title: String,
    val uploader: String,
    val thumbnail: String?,
    val duration: Long,
) : Serializable

data class SearchPage(
    val items: List<VideoItem>,
    val next: Page?,
)

data class HomeCursor(
    val musicNext: Page?,
    val trendNext: Page?,
)

data class HomePage(
    val items: List<VideoItem>,
    val cursor: HomeCursor,
)

object Extractor {
    val downloader = NewPipeDownloaderImpl()
    val poTokenProvider = PoTokenGenerator()

    private val service get() = ServiceList.YouTube

    private const val TAG = "Extractor"
    private const val HOME_MUSIC_QUERY = "trending songs"
    private const val MUSIC_FILTER = "music_songs"

    fun search(query: String): SearchPage {
        val handler = service.searchQHFactory.fromQuery(query, listOf("videos"), null)
        val info = SearchInfo.getInfo(service, handler)
        return SearchPage(items = info.relatedItems.toItems(), next = info.nextPage)
    }

    fun searchNext(query: String, next: Page): SearchPage {
        val handler = service.searchQHFactory.fromQuery(query, listOf("videos"), null)
        val page = SearchInfo.getMoreItems(service, handler, next)
        return SearchPage(items = page.items.toItems(), next = page.nextPage)
    }

    fun searchMusic(query: String): SearchPage {
        val handler = service.searchQHFactory.fromQuery(query, listOf(MUSIC_FILTER), null)
        val info = SearchInfo.getInfo(service, handler)
        return SearchPage(items = info.relatedItems.toItems(), next = info.nextPage)
    }

    fun searchMusicNext(query: String, next: Page): SearchPage {
        val handler = service.searchQHFactory.fromQuery(query, listOf(MUSIC_FILTER), null)
        val page = SearchInfo.getMoreItems(service, handler, next)
        return SearchPage(items = page.items.toItems(), next = page.nextPage)
    }

    fun homeFirst(): HomePage {
        val collected = LinkedHashMap<String, VideoItem>()

        val music = runCatching { searchMusic(HOME_MUSIC_QUERY) }
            .onFailure { Log.w(TAG, "Music feed failed: ${it.message}") }
            .getOrNull()
        val trending = runCatching { trendingFirst() }
            .onFailure { Log.w(TAG, "Trending feed failed: ${it.message}") }
            .getOrNull()

        music?.items?.forEach { collected[it.id] = it }
        trending?.items?.forEach { collected.putIfAbsent(it.id, it) }

        if (collected.isEmpty()) {
            runCatching { search("trending videos") }
                .getOrNull()
                ?.items
                ?.forEach { collected[it.id] = it }
        }

        return HomePage(
            items = collected.values.take(30),
            cursor = HomeCursor(music?.next, trending?.next),
        )
    }

    fun homeMore(cursor: HomeCursor): HomePage {
        val collected = LinkedHashMap<String, VideoItem>()
        var musicNext = cursor.musicNext
        var trendNext = cursor.trendNext

        val musicPage = musicNext
        if (musicPage != null) {
            runCatching { searchMusicNext(HOME_MUSIC_QUERY, musicPage) }
                .onSuccess { page ->
                    page.items.forEach { collected[it.id] = it }
                    musicNext = page.next
                }
                .onFailure {
                    Log.w(TAG, "Music page failed: ${it.message}")
                    musicNext = null
                }
        }

        val trendPage = trendNext
        if (trendPage != null) {
            runCatching { trendingNext(trendPage) }
                .onSuccess { page ->
                    page.items.forEach { collected.putIfAbsent(it.id, it) }
                    trendNext = page.next
                }
                .onFailure {
                    Log.w(TAG, "Trending page failed: ${it.message}")
                    trendNext = null
                }
        }

        return HomePage(items = collected.values.take(30), cursor = HomeCursor(musicNext, trendNext))
    }

    fun trendingFirst(): SearchPage {
        val page = service.kioskList.defaultKioskExtractor.initialPage
        return SearchPage(items = page.items.toItems(), next = page.nextPage)
    }

    fun trendingNext(next: Page): SearchPage {
        val page = service.kioskList.getDefaultKioskExtractor(next).initialPage
        return SearchPage(items = page.items.toItems(), next = page.nextPage)
    }

    suspend fun related(videoId: String): List<VideoItem> {
        runCatching { localRelated(videoId) }
            .getOrNull()
            ?.takeIf { it.isNotEmpty() }
            ?.let { return it }

        runCatching { PipedApi.related(videoId) }
            .getOrNull()
            ?.takeIf { it.isNotEmpty() }
            ?.let { related -> return related.toRelatedItems() }

        runCatching { InvidiousApi.related(videoId) }
            .getOrNull()
            ?.takeIf { it.isNotEmpty() }
            ?.let { related -> return related.toRelatedItems() }

        return emptyList()
    }

    private fun localRelated(videoId: String): List<VideoItem> {
        val info = StreamInfo.getInfo("$YOUTUBE_FRONTEND_URL/watch?v=$videoId")
        return info.relatedItems.toItems().take(20)
    }

    private fun List<RelatedVideo>.toRelatedItems() = map {
        VideoItem(
            id = it.id,
            title = it.title,
            uploader = it.uploader,
            thumbnail = it.thumbnail,
            duration = it.duration,
        )
    }.take(20)

    private fun List<org.schabi.newpipe.extractor.InfoItem>.toItems() = mapNotNull { item ->
        val stream = item as? org.schabi.newpipe.extractor.stream.StreamInfoItem
            ?: return@mapNotNull null
        VideoItem(
            id = stream.url.toVideoId(),
            title = stream.name,
            uploader = stream.uploaderName,
            thumbnail = stream.thumbnails.maxByOrNull { it.height }?.url,
            duration = stream.duration,
        )
    }

    suspend fun streams(videoId: String): Streams {
        tryLocalStreams(videoId)?.let { return it }

        runCatching { poTokenProvider.reset() }
            .onFailure { Log.w(TAG, "poToken reset failed: ${it.message}") }

        tryLocalStreams(videoId)?.let { return it }

        return remoteStreams(videoId)
    }

    private fun tryLocalStreams(videoId: String): Streams? = try {
        localStreams(videoId).takeIf { it.hasPlayableStreams() }
    } catch (localError: Throwable) {
        Log.w(TAG, "Local extraction failed: ${localError.message}")
        null
    }

    /**
     * Skips device-side YouTube extraction and asks the proxy services directly.
     * Used when a locally resolved URL fails during playback.
     */
    suspend fun remoteStreams(videoId: String): Streams {
        runCatching { PipedApi.streams(videoId) }
            .onFailure { Log.w(TAG, "Piped fallback failed: ${it.message}") }
            .getOrNull()
            ?.takeIf { it.hasPlayableStreams() }
            ?.let { return it }

        runCatching { InvidiousApi.streams(videoId) }
            .onFailure { Log.w(TAG, "Invidious fallback failed: ${it.message}") }
            .getOrNull()
            ?.takeIf { it.hasPlayableStreams() }
            ?.let { return it }

        throw IllegalStateException(
            "Could not load this video. YouTube may be blocking this network. " +
                "Try another video or a VPN.",
        )
    }

    private fun Streams.hasPlayableStreams(): Boolean =
        !serverAbrStreamingUrl.isNullOrEmpty() ||
            !hls.isNullOrEmpty() ||
            !dash.isNullOrEmpty() ||
            audioStreams.any { !it.url.isNullOrEmpty() } ||
            videoStreams.any { !it.url.isNullOrEmpty() }

    private fun localStreams(videoId: String): Streams {
        val resp = StreamInfo.getInfo("$YOUTUBE_FRONTEND_URL/watch?v=$videoId")
        return Streams(
            title = resp.name,
            uploader = resp.uploaderName,
            thumbnailUrl = resp.thumbnails.maxByOrNull { it.height }?.url.orEmpty(),
            duration = resp.duration,
            hls = resp.hlsUrl,
            dash = resp.dashMpdUrl,
            audioStreams = resp.audioStreams.map { it.toModel() },
            videoStreams = resp.videoOnlyStreams.map { it.toModel() },
            livestream = resp.streamType == StreamType.LIVE_STREAM ||
                resp.streamType == StreamType.AUDIO_LIVE_STREAM,
            serverAbrStreamingUrl = resp.serverAbrStreamingUrl,
            videoPlaybackUstreamerConfig = resp.ustreamerConfig,
        )
    }

    private fun VideoStream.toModel() = PipedStream(
        url = content,
        format = format?.toString(),
        quality = getResolution(),
        mimeType = format?.mimeType,
        codec = codec,
        bitrate = bitrate,
        initStart = initStart,
        initEnd = initEnd,
        indexStart = indexStart,
        indexEnd = indexEnd,
        contentLength = itagItem?.contentLength ?: -1,
        width = width,
        height = height,
        fps = fps,
        durationMs = itagItem?.approxDurationMs,
        itag = itagItem?.id,
        lastModified = itagItem?.lastModified,
        isDrc = itagItem?.isDrc,
        xtags = itagItem?.xtags,
        videoOnly = true,
    )

    private fun AudioStream.toModel() = PipedStream(
        url = content,
        format = format?.toString(),
        quality = "$averageBitrate bits",
        mimeType = format?.mimeType,
        codec = codec,
        bitrate = bitrate,
        initStart = initStart,
        initEnd = initEnd,
        indexStart = indexStart,
        indexEnd = indexEnd,
        contentLength = itagItem?.contentLength ?: -1,
        durationMs = itagItem?.approxDurationMs,
        audioTrackId = audioTrackId,
        audioTrackType = audioTrackType?.name,
        audioTrackLocale = audioLocale?.toLanguageTag(),
        itag = itagItem?.id,
        lastModified = itagItem?.lastModified,
        isDrc = itagItem?.isDrc,
        xtags = itagItem?.xtags,
        videoOnly = false,
    )
}

private fun String.toVideoId(): String = this
    .removePrefix(YOUTUBE_FRONTEND_URL)
    .removePrefix("https://youtube.com")
    .removePrefix("https://youtu.be/")
    .replace("/watch?v=", "")
    .replace("/shorts/", "")
    .substringBefore('&')
    .substringBefore('?')
    .trimEnd('/')
