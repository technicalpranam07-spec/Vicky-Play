package com.vickyplay.app.extractor

import android.util.Log
import com.vickyplay.app.api.PipedApi
import com.vickyplay.app.api.YOUTUBE_FRONTEND_URL
import com.vickyplay.app.api.obj.PipedStream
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

data class VideoItem(
    val id: String,
    val title: String,
    val uploader: String,
    val thumbnail: String?,
    val duration: Long,
)

data class SearchPage(
    val items: List<VideoItem>,
    val next: Page?,
)

object Extractor {
    val downloader = NewPipeDownloaderImpl()
    val poTokenProvider = PoTokenGenerator()

    private val service get() = ServiceList.YouTube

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

    private const val TAG = "Extractor"

    fun streams(videoId: String): Streams {
        return try {
            localStreams(videoId)
        } catch (local: Throwable) {
            Log.w(TAG, "Local extraction failed, trying Piped: ${local.message}")
            try {
                PipedApi.streams(videoId)
            } catch (remote: Throwable) {
                Log.w(TAG, "Piped fallback failed: ${remote.message}")
                throw IllegalStateException(
                    "Could not load this video. YouTube may be blocking this network, " +
                        "please try a different network or a VPN.",
                    local,
                )
            }
        }
    }

    private fun localStreams(videoId: String): Streams {
        val resp = StreamInfo.getInfo("$YOUTUBE_FRONTEND_URL/watch?v=$videoId")
        return Streams(
            title = resp.name,
            uploader = resp.uploaderName,
            thumbnailUrl = resp.thumbnails.maxByOrNull { it.height }?.url.orEmpty(),
            duration = resp.duration,
            hls = resp.hlsUrl,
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
