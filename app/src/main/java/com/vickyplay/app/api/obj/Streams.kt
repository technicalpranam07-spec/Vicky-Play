package com.vickyplay.app.api.obj

data class Streams(
    val title: String,
    val uploader: String,
    val thumbnailUrl: String,
    val duration: Long,
    val hls: String? = null,
    val dash: String? = null,
    val audioStreams: List<PipedStream> = emptyList(),
    val videoStreams: List<PipedStream> = emptyList(),
    val livestream: Boolean = false,
    val serverAbrStreamingUrl: String? = null,
    val videoPlaybackUstreamerConfig: String? = null,
) {
    val isLive: Boolean get() = livestream || duration <= 0
}
