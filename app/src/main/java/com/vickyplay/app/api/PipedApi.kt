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
 * Piped API client used as a fallback when YouTube blocks anonymous extraction
 * from the device IP ("Sign in to confirm you're not a bot"). Piped instances
 * proxy the media, so the device IP never talks to YouTube directly.
 *
 * Requests are raced across every known instance so a single dead instance can
 * no longer break playback.
 */
object PipedApi {
    private val hardcoded = listOf(
        "https://pipedapi.ducks.party",
        "https://api.piped.private.coffee",
        "https://pipedapi.kavin.rocks",
        "https://pipedapi-libre.kavin.rocks",
        "https://pipedapi.adminforge.de",
        "https://piped-api.privacy.com.de",
        "https://api.piped.yt",
        "https://pipedapi.drgns.space",
        "https://pipedapi.owo.si",
        "https://piped-api.codespace.cz",
        "https://pipedapi.reallyaweso.me",
        "https://pipedapi.darkness.services",
        "https://pipedapi.orangenet.cc",
        "https://pipedapi.leptons.xyz",
        "https://pipedapi.nosebs.ru",
    )

    @Volatile
    private var discovered: List<String> = emptyList()

    @Volatile
    private var discoveredAt = 0L

    @Volatile
    private var discoveryFailedAt = 0L

    private data class Result(
        val streams: Streams,
        val related: List<RelatedVideo>,
    )

    suspend fun streams(videoId: String): Streams = fetch(videoId).streams

    suspend fun related(videoId: String): List<RelatedVideo> = fetch(videoId).related

    private suspend fun fetch(videoId: String): Result = ApiRacer.firstSuccess(
        sources = instances(),
        buildRequest = { base ->
            Request.Builder()
                .url("${base.trimEnd('/')}/streams/$videoId")
                .header("User-Agent", USER_AGENT)
                .build()
        },
        parse = { response -> parse(videoId, response) },
    )

    private fun instances(): List<String> {
        val now = System.currentTimeMillis()
        if (discovered.isNotEmpty() && now - discoveredAt < 10 * 60_000L) {
            return (discovered + hardcoded).distinct()
        }
        if (now - discoveryFailedAt < 60 * 60_000L) {
            return hardcoded
        }
        val fresh = runCatching { fetchInstances() }.getOrNull().orEmpty()
        if (fresh.isNotEmpty()) {
            discovered = fresh
            discoveredAt = now
        } else {
            discoveryFailedAt = now
        }
        return (fresh + hardcoded).distinct()
    }

    private fun fetchInstances(): List<String> {
        val request = Request.Builder()
            .url("https://piped-instances.kavin.rocks/")
            .header("User-Agent", USER_AGENT)
            .build()
        ApiRacer.client.newCall(request).execute().use { response ->
            if (!response.isSuccessful) return emptyList()
            val array = JSONArray(response.body.string())
            val urls = ArrayList<String>(array.length())
            for (i in 0 until array.length()) {
                val item = array.optJSONObject(i) ?: continue
                val api = item.optString("api_url")
                if (api.startsWith("https://")) urls.add(api.trimEnd('/'))
            }
            return urls
        }
    }

    private fun parse(videoId: String, response: Response): Result {
        if (!response.isSuccessful) throw IOException("HTTP ${response.code}")
        val json = JSONObject(response.body.string())
        val error = json.optString("error")
        if (error.isNotBlank()) throw IOException(error)

        val hls = json.optString("hls")
            .takeIf { it.startsWith("http") && isPlayableUrl(it) }
        val audio = parseStreams(json.optJSONArray("audioStreams"), false)
        val video = parseStreams(json.optJSONArray("videoStreams"), true)
        if (hls == null && audio.isEmpty() && video.isEmpty()) {
            throw IOException("No playable streams")
        }

        return Result(
            streams = Streams(
                title = json.optString("title"),
                uploader = json.optString("uploader"),
                thumbnailUrl = json.optString("thumbnailUrl"),
                duration = json.optLong("duration"),
                hls = hls,
                dash = json.optString("dash").takeIf { it.startsWith("http") },
                audioStreams = audio,
                videoStreams = video,
                livestream = json.optBoolean("livestream"),
            ),
            related = parseRelated(json.optJSONArray("relatedStreams"), videoId),
        )
    }

    private fun parseStreams(array: JSONArray?, videoOnly: Boolean): List<PipedStream> {
        if (array == null) return emptyList()
        val streams = ArrayList<PipedStream>(array.length())
        for (i in 0 until array.length()) {
            val item = array.optJSONObject(i) ?: continue
            val url = item.optString("url")
            if (!url.startsWith("http") || !isPlayableUrl(url)) continue
            val format = item.optString("format").takeIf { it.isNotBlank() }
            val mime = item.optString("mimeType")
                .substringBefore(';')
                .trim()
                .takeIf { it.isNotBlank() }
            if (mime != null && !isPlayableMime(mime)) continue
            streams.add(
                PipedStream(
                    url = url,
                    format = format,
                    quality = item.optString("quality").takeIf { it.isNotBlank() },
                    mimeType = mime,
                    codec = item.optString("codec").takeIf { it.isNotBlank() },
                    videoOnly = item.optBoolean("videoOnly", videoOnly),
                    bitrate = item.optInt("bitrate").takeIf { it > 0 },
                    initStart = item.optInt("initStart").takeIf { it >= 0 },
                    initEnd = item.optInt("initEnd").takeIf { it >= 0 },
                    indexStart = item.optInt("indexStart").takeIf { it >= 0 },
                    indexEnd = item.optInt("indexEnd").takeIf { it > 0 },
                    contentLength = item.optLong("contentLength", -1L),
                    width = item.optInt("width").takeIf { it > 0 },
                    height = item.optInt("height").takeIf { it > 0 },
                    fps = item.optInt("fps").takeIf { it > 0 },
                    audioTrackId = item.optString("audioTrackId").takeIf { it.isNotBlank() },
                    audioTrackType = item.optString("audioTrackType").takeIf { it.isNotBlank() },
                    audioTrackLocale = item.optString("audioTrackLocale").takeIf { it.isNotBlank() },
                    itag = item.optInt("itag").takeIf { it > 0 },
                    xtags = item.optString("xtags").takeIf { it.isNotBlank() },
                )
            )
        }
        return streams
    }

    private fun parseRelated(array: JSONArray?, currentId: String): List<RelatedVideo> {
        if (array == null) return emptyList()
        val items = ArrayList<RelatedVideo>(array.length())
        for (i in 0 until array.length()) {
            val item = array.optJSONObject(i) ?: continue
            if (item.optString("type") == "channel") continue
            val id = item.optString("url").toVideoId()
            if (id.isBlank() || id == currentId) continue
            items.add(
                RelatedVideo(
                    id = id,
                    title = item.optString("title"),
                    uploader = item.optString("uploaderName"),
                    thumbnail = item.optString("thumbnail").takeIf { it.startsWith("http") },
                    duration = item.optLong("duration"),
                )
            )
        }
        return items
    }

    private fun isPlayableUrl(url: String): Boolean {
        val lower = url.lowercase()
        return !lower.contains("odycdn") && !lower.contains("lbry")
    }

    private fun isPlayableMime(mime: String): Boolean {
        val lower = mime.lowercase()
        return lower.startsWith("video/") ||
            lower.startsWith("audio/") ||
            lower == "application/x-mpegurl" ||
            lower == "application/vnd.apple.mpegurl"
    }

    private fun String.toVideoId(): String = this
        .removePrefix("/watch?v=")
        .removePrefix("https://www.youtube.com/watch?v=")
        .removePrefix("https://youtube.com/watch?v=")
        .removePrefix("https://youtu.be/")
        .substringBefore('&')
        .substringBefore('?')
        .trim()
}
