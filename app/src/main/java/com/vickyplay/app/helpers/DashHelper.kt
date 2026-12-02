package com.vickyplay.app.helpers

import com.vickyplay.app.api.obj.PipedStream
import com.vickyplay.app.api.obj.Streams
import org.w3c.dom.Document
import org.w3c.dom.Element
import java.io.StringWriter
import javax.xml.parsers.DocumentBuilderFactory
import javax.xml.transform.TransformerFactory
import javax.xml.transform.dom.DOMSource
import javax.xml.transform.stream.StreamResult

/**
 * Builds a DASH manifest out of the separated audio/video streams that the
 * YouTube extractor returns. YouTube does not always expose an `hls` or `dash`
 * URL, but the progressive URLs are usually throttled/blocked, so generating a
 * DASH manifest from the ranged streams is what makes playback work.
 *
 * Based on LibreTube's DashHelper (which itself is based on Piped's DashUtils.js).
 */
object DashHelper {

    private val builderFactory: DocumentBuilderFactory = DocumentBuilderFactory.newInstance()
    private val transformerFactory: TransformerFactory = TransformerFactory.newInstance()

    private data class AdapSetInfo(
        val mimeType: String,
        val formats: MutableList<PipedStream> = mutableListOf(),
        val audioTrackId: String? = null,
        val audioTrackType: String? = null,
        val audioLocale: String? = null,
    )

    fun canBuild(streams: Streams): Boolean = streams.videoStreams.any {
        it.videoOnly == true &&
            isDirectUrl(it.url) &&
            !it.mimeType.isNullOrEmpty() &&
            !it.codec.isNullOrEmpty() &&
            (it.indexEnd ?: 0) > 0 &&
            (it.initEnd ?: 0) > 0
    }

    private fun isDirectUrl(url: String?): Boolean {
        if (url.isNullOrBlank()) return false
        val lower = url.lowercase()
        return lower.startsWith("http://") ||
            lower.startsWith("https://") ||
            lower.startsWith("//")
    }

    fun createManifest(streams: Streams, supportsHdr: Boolean): String {
        val builder = builderFactory.newDocumentBuilder()

        val doc = builder.newDocument()
        val mpd = doc.createElement("MPD")
        mpd.setAttribute("xmlns", "urn:mpeg:dash:schema:mpd:2011")
        mpd.setAttribute("profiles", "urn:mpeg:dash:profile:full:2011")
        mpd.setAttribute("minBufferTime", "PT1.5S")
        mpd.setAttribute("type", "static")
        mpd.setAttribute("mediaPresentationDuration", "PT${streams.duration}S")

        val period = doc.createElement("Period")

        val adapSetInfos = ArrayList<AdapSetInfo>()

        for (stream in streams.videoStreams) {
            val mimeType = stream.mimeType ?: continue
            val codec = stream.codec ?: continue
            val url = stream.url ?: continue

            // HDR is only supported by some new devices
            if (!supportsHdr && stream.quality.orEmpty().uppercase().contains("HDR")) {
                continue
            }

            // ignore dual format and OTF streams, and SABR placeholder URLs
            if (stream.videoOnly != true || (stream.indexEnd ?: 0) <= 0) {
                continue
            }

            if (codec.isBlank() || !isDirectUrl(url)) continue

            val adapSetInfo = adapSetInfos.find { it.mimeType == mimeType }
            if (adapSetInfo != null) {
                adapSetInfo.formats.add(stream)
                continue
            }
            adapSetInfos.add(AdapSetInfo(mimeType, mutableListOf(stream)))
        }

        for (stream in streams.audioStreams) {
            val mimeType = stream.mimeType ?: continue
            if (stream.codec.isNullOrEmpty() || !isDirectUrl(stream.url)) continue
            if ((stream.indexEnd ?: 0) <= 0) continue

            val adapSetInfo = adapSetInfos.find {
                it.mimeType == mimeType && it.audioTrackId == stream.audioTrackId
            }
            if (adapSetInfo != null) {
                adapSetInfo.formats.add(stream)
                continue
            }

            adapSetInfos.add(
                AdapSetInfo(
                    mimeType,
                    mutableListOf(stream),
                    stream.audioTrackId,
                    stream.audioTrackType,
                    stream.audioTrackLocale,
                ),
            )
        }

        if (adapSetInfos.isEmpty()) return ""

        for (adapSet in adapSetInfos) {
            val adapSetElement = doc.createElement("AdaptationSet")
            adapSetElement.setAttribute("mimeType", adapSet.mimeType)
            adapSetElement.setAttribute("startWithSAP", "1")
            adapSetElement.setAttribute("subsegmentAlignment", "true")

            if (adapSet.audioTrackId != null) {
                adapSetElement.setAttribute("lang", adapSet.audioTrackId.split('.')[0])
            } else if (adapSet.audioLocale != null) {
                adapSetElement.setAttribute("lang", adapSet.audioLocale)
            }

            if (adapSet.audioTrackType != null) {
                val roleElement = doc.createElement("Role")
                roleElement.setAttribute("schemeIdUri", "urn:mpeg:dash:role:2011")
                roleElement.setAttribute(
                    "value",
                    getRoleValueFromAudioTrackType(adapSet.audioTrackType),
                )
                adapSetElement.appendChild(roleElement)
            }

            val isVideo = adapSet.mimeType.contains("video")

            if (isVideo) {
                adapSetElement.setAttribute("scanType", "progressive")
            }

            for (stream in adapSet.formats) {
                val rep = if (isVideo) {
                    createVideoRepresentation(doc, stream)
                } else {
                    createAudioRepresentation(doc, stream)
                }
                adapSetElement.appendChild(rep)
            }

            period.appendChild(adapSetElement)
        }

        mpd.appendChild(period)

        doc.appendChild(mpd)

        val domSource = DOMSource(doc)
        val writer = StringWriter()

        val transformer = transformerFactory.newTransformer()
        transformer.transform(domSource, StreamResult(writer))

        return writer.toString()
    }

    private fun createAudioRepresentation(doc: Document, stream: PipedStream): Element {
        val representation = doc.createElement("Representation")
        representation.setAttribute("bandwidth", (stream.bitrate ?: 0).toString())
        representation.setAttribute("codecs", stream.codec)
        representation.setAttribute("mimeType", stream.mimeType)

        val audioChannelConfiguration = doc.createElement("AudioChannelConfiguration")
        audioChannelConfiguration.setAttribute(
            "schemeIdUri",
            "urn:mpeg:dash:23003:3:audio_channel_configuration:2011",
        )
        audioChannelConfiguration.setAttribute("value", "2")

        val baseUrl = doc.createElement("BaseURL")
        baseUrl.appendChild(doc.createTextNode(stream.url))

        representation.appendChild(audioChannelConfiguration)
        representation.appendChild(baseUrl)
        representation.appendChild(createSegmentBaseElement(doc, stream))

        return representation
    }

    private fun createSegmentBaseElement(document: Document, stream: PipedStream): Element {
        val segmentBase = document.createElement("SegmentBase")
        segmentBase.setAttribute("indexRange", "${stream.indexStart ?: 0}-${stream.indexEnd ?: 0}")

        val initialization = document.createElement("Initialization")
        initialization.setAttribute("range", "${stream.initStart ?: 0}-${stream.initEnd ?: 0}")
        segmentBase.appendChild(initialization)

        return segmentBase
    }

    private fun getRoleValueFromAudioTrackType(audioTrackType: String): String = when (
        audioTrackType.lowercase()
    ) {
        "descriptive" -> "description"
        "dubbed" -> "dub"
        "original" -> "main"
        else -> "alternate"
    }

    private fun createVideoRepresentation(doc: Document, stream: PipedStream): Element {
        val representation = doc.createElement("Representation")
        representation.setAttribute("codecs", stream.codec)
        representation.setAttribute("bandwidth", (stream.bitrate ?: 0).toString())
        representation.setAttribute("width", (stream.width ?: 0).toString())
        representation.setAttribute("height", (stream.height ?: 0).toString())
        representation.setAttribute("maxPlayoutRate", "1")
        representation.setAttribute("frameRate", (stream.fps ?: 30).toString())

        val baseUrl = doc.createElement("BaseURL")
        baseUrl.appendChild(doc.createTextNode(stream.url))

        val segmentBase = doc.createElement("SegmentBase")
        segmentBase.setAttribute("indexRange", "${stream.indexStart ?: 0}-${stream.indexEnd ?: 0}")

        val initialization = doc.createElement("Initialization")
        initialization.setAttribute("range", "${stream.initStart ?: 0}-${stream.initEnd ?: 0}")
        segmentBase.appendChild(initialization)

        representation.appendChild(baseUrl)
        representation.appendChild(segmentBase)

        return representation
    }
}
