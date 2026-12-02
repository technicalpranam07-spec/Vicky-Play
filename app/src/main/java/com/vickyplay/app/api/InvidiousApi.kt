package com.vickyplay.app.api

import com.vickyplay.app.api.obj.PipedStream
import com.vickyplay.app.api.obj.RelatedVideo
import com.vickyplay.app.api.obj.Streams
import okhttp3.Request
import okhttp3.Response
import org.json.JSONArray
import org.json.JSONObject
import java.io.IOException

/**
 * Second fallback provider. Invidious exposes both adaptive streams and a list
 * of recommended videos from a single endpoint, so it also repairs the
 * "suggested videos" row when NewPipe extraction is blocked.
 */
object InvidiousApi {
    private val instances = listOf(
        "https://inv.nadeko.net",
        "https://invidious.nerdvpn.de",
        "https://invidious.f5.si",
        "https://iv.melmac.space",
        "https://yewtu.be",
        "https://inv.tux.pizza",
        "https://invidious.privacyredirect.com",
        "https://iv.ggtyler.dev",
        "https://invidious.jing.rocks",
        "https://invidious.adminforge.de",
        "https://invidious.reallyaweso.me",
    )

    private data class Result(
        val streams: Streams,
        val related: List<RelatedVideo>,
    )

    suspend fun streams(videoId: String): Streams = fetch(videoId).streams

    suspend fun related(videoId: String): List<RelatedVideo> = fetch(videoId).related

    private suspend fun fetch(videoId: String): Result = ApiRacer.firstSuccess(
        sources = instances,
        buildRequest = { base ->
            Request.Builder()
                .url("${base.trimEnd('/')}/api/v1/videos/$videoId?local=true")
                .header("User-Agent", USER_AGENT)
                .build()
        },
        parse = { response -> parse(videoId, response) },
    )

    private fun parse(videoId: String, response: Response): Result {
        if (!response.isSuccessful) throw IOException("HTTP ${response.code}")
        val json = JSONObject(response.body.string())
        val error = json.optString("error")
        if (error.isNotBlank()) throw IOException(error)

        val audio = ArrayList<PipedStream>()
        val video = ArrayList<PipedStream>()
        parseAdaptive(json.optJSONArray("adaptiveFormats"), audio, video)
        parseMuxed(json.optJSONArray("formatStreams"), video)

        if (audio.isEmpty() && video.isEmpty()) {
            throw IOException("No playable streams")
        }

        return Result(
            streams = Streams(
                title = json.optString("title"),
                uploader = json.optString("author"),
                thumbnailUrl = thumbnail(json.optJSONArray("videoThumbnails")).orEmpty(),
                duration = json.optLong("lengthSeconds"),
                audioStreams = audio,
                videoStreams = video,
                livestream = json.optBoolean("liveNow"),
            ),
            related = parseRelated(json.optJSONArray("recommendedVideos"), videoId),
        )
    }

    private fun parseAdaptive(
        array: JSONArray?,
        audio: MutableList<PipedStream>,
        video: MutableList<PipedStream>,
    ) {
        if (array == null) return
        for (i in 0 until array.length()) {
            val item = array.optJSONObject(i) ?: continue
            val url = item.optString("url")
            if (!url.startsWith("http")) continue
            val mime = item.optString("type")
                .substringBefore(';')
                .trim()
                .lowercase()
            if (mime.startsWith("audio/")) {
                audio.add(stream(item, url, mime, videoOnly = false))
            } else if (mime.startsWith("video/")) {
                video.add(stream(item, url, mime, videoOnly = true))
            }
        }
    }

    private fun parseMuxed(array: JSONArray?, video: MutableList<PipedStream>) {
        if (array == null) return
        for (i in 0 until array.length()) {
            val item = array.optJSONObject(i) ?: continue
            val url = item.optString("url")
            if (!url.startsWith("http")) continue
            val mime = item.optString("type").substringBefore(';').trim().lowercase()
            video.add(stream(item, url, mime, videoOnly = false))
        }
    }

    private fun stream(
        item: JSONObject,
        url: String,
        mime: String,
        videoOnly: Boolean,
    ): PipedStream {
        val init = range(item, "initStart", "initEnd", "init")
        val index = range(item, "indexStart", "indexEnd", "index")
        return PipedStream(
            url = url,
            format = item.optString("container").takeIf { it.isNotBlank() },
            quality = item.optString("qualityLabel").takeIf { it.isNotBlank() },
            mimeType = mime.takeIf { it.isNotBlank() },
            codec = item.optString("encoding").takeIf { it.isNotBlank() },
            videoOnly = videoOnly,
            bitrate = item.optString("bitrate").toIntOrNull()?.takeIf { it > 0 },
            initStart = init?.first,
            initEnd = init?.second,
            indexStart = index?.first,
            indexEnd = index?.second,
            contentLength = item.optLong("contentLength", item.optLong("clen", -1L)),
            width = item.optInt("width").takeIf { it > 0 },
            height = item.optInt("height").takeIf { it > 0 },
            fps = item.optInt("fps").takeIf { it > 0 },
            itag = item.optString("itag").toIntOrNull()?.takeIf { it > 0 },
        )
    }

    private fun range(
        item: JSONObject,
        startKey: String,
        endKey: String,
        rangeKey: String,
    ): Pair<Int, Int>? {
        val start = item.optInt(startKey, -1)
        val end = item.optInt(endKey, -1)
        if (start >= 0 && end >= start) return start to end

        val parts = item.optString(rangeKey).split('-', limit = 2)
        if (parts.size != 2) return null
        val rangeStart = parts[0].trim().toIntOrNull() ?: return null
        val rangeEnd = parts[1].trim().toIntOrNull() ?: return null
        if (rangeStart < 0 || rangeEnd < rangeStart) return null
        return rangeStart to rangeEnd
    }

    private fun parseRelated(array: JSONArray?, currentId: String): List<RelatedVideo> {
        if (array == null) return emptyList()
        val items = ArrayList<RelatedVideo>(array.length())
        for (i in 0 until array.length()) {
            val item = array.optJSONObject(i) ?: continue
            val id = item.optString("videoId")
            if (id.isBlank() || id == currentId) continue
            items.add(
                RelatedVideo(
                    id = id,
                    title = item.optString("title"),
                    uploader = item.optString("author"),
                    thumbnail = thumbnail(item.optJSONArray("videoThumbnails")),
                    duration = item.optLong("lengthSeconds"),
                )
            )
        }
        return items
    }

    private fun thumbnail(array: JSONArray?): String? {
        if (array == null) return null
        var best: String? = null
        var bestWidth = -1
        for (i in 0 until array.length()) {
            val item = array.optJSONObject(i) ?: continue
            val url = item.optString("url")
            if (!url.startsWith("http")) continue
            val width = item.optInt("width", 0)
            if (width >= bestWidth) {
                bestWidth = width
                best = url
            }
        }
        return best
    }
}
