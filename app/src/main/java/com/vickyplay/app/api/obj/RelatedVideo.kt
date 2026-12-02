package com.vickyplay.app.api.obj

data class RelatedVideo(
    val id: String,
    val title: String,
    val uploader: String,
    val thumbnail: String?,
    val duration: Long,
)
