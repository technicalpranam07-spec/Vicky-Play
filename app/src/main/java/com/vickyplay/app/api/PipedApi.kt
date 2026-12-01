package com.vickyplay.app.api

import com.vickyplay.app.api.obj.PipedStream
import com.vickyplay.app.api.obj.Streams
import okhttp3.OkHttpClient
import okhttp3.Request
import org.json.JSONArray
import org.json.JSONObject
import java.io.IOException
import java.util.concurrent.TimeUnit

/**
 * Minimal Piped API client used as a fallback when YouTube blocks anonymous
 * extraction from the device IP ("Sign in to confirm you're not a bot").
 * Piped instances proxy the streams, so the device IP never talks to YouTube.
 */
object PipedApi {
    private val client = OkHttpClient.Builder()
        .connectTimeout(10, TimeUnit.SECONDS)
        .readTimeout(20, TimeUnit.SECONDS)
        .build()

    @Volatile
    private var discovered: List<String> = emptyList()

    @Volatile
    private var discoveredAt = 0L

    private val hardcoded = listOf(
        "https://pipedapi.kavin.rocks",
        "https://api.piped.private.coffee",
        "https://pipedapi.adminforge.de",
        "https://pipedapi.reallyaweso.me",
        "https://pipedapi.ducks.party",
        "https://api.piped.yt",
    )

    fun streams(videoId: String): Streams {
        var last: Throwable? = null
        for (base in instances()) {
            try {
                return streamsFrom(base, videoId)
            } catch (t: Throwable) {
                last = t
            }
        }
        throw IOException("All Piped instances failed", last)
    }

    private fun instances(): List<String> {
        val now = System.currentTimeMillis()
        if (discovered.isNotEmpty() && now - discoveredAt < 10 * 60_000L) return discovered
        val fresh = runCatching { fetchInstances() }.getOrDefault(emptyList())
        if (fresh.isNotEmpty()) {
            discovered = (fresh + hardcoded).distinct()
            discoveredAt = now
        }
        return (fresh + hardcoded).distinct()
    }

    private fun fetchInstances(): List<String> {
        val request = Request.Builder()
            .url("https://piped-instances.kavin.rocks/")
            .header("User-Agent", USER_AGENT)
            .build()
        client.newCall(request).execute().use { response ->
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

    private fun streamsFrom(base: String, videoId: String): Streams {
        val request = Request.Builder()
            .url("${base.trimEnd('/')}/streams/$videoId")
            .header("User-Agent", USER_AGENT)
            .build()
        client.newCall(request).execute().use { response ->
            if (!response.isSuccessful) throw IOException("HTTP ${response.code} from $base")
            val json = JSONObject(response.body.string())
            val hls = json.optString("hls").takeIf { it.isNotBlank() }
            val audio = parseStreams(json.optJSONArray("audioStreams"), false)
            val video = parseStreams(json.optJSONArray("videoStreams"), true)
            if (hls == null && audio.isEmpty() && video.isEmpty()) {
                throw IOException("No playable streams from $base")
            }
            return Streams(
                title = json.optString("title"),
                uploader = json.optString("uploader"),
                thumbnailUrl = json.optString("thumbnailUrl"),
                duration = json.optLong("duration"),
                hls = hls,
                audioStreams = audio,
                videoStreams = video,
                livestream = json.optBoolean("livestream"),
            )
        }
    }

    private fun parseStreams(array: JSONArray?, videoOnly: Boolean): List<PipedStream> {
        if (array == null) return emptyList()
        val streams = ArrayList<PipedStream>(array.length())
        for (i in 0 until array.length()) {
            val item = array.optJSONObject(i) ?: continue
            val url = item.optString("url").takeIf { it.isNotBlank() } ?: continue
            streams.add(
                PipedStream(
                    url = url,
                    format = item.optString("format").takeIf { it.isNotBlank() },
                    quality = item.optString("quality").takeIf { it.isNotBlank() },
                    mimeType = item.optString("mimeType").takeIf { it.isNotBlank() },
                    codec = item.optString("codec").takeIf { it.isNotBlank() },
                    videoOnly = videoOnly,
                    bitrate = item.optInt("bitrate").takeIf { it > 0 },
                    width = item.optInt("width").takeIf { it > 0 },
                    height = item.optInt("height").takeIf { it > 0 },
                    fps = item.optInt("fps").takeIf { it > 0 },
                    itag = item.optInt("itag").takeIf { it > 0 },
                )
            )
        }
        return streams
    }
}
