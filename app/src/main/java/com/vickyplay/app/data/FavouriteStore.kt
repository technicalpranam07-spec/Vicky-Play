package com.vickyplay.app.data

import android.content.Context
import android.content.SharedPreferences
import kotlinx.coroutines.flow.MutableStateFlow
import org.json.JSONArray
import org.json.JSONObject

data class FavItem(
    val id: String,
    val title: String,
    val uploader: String,
    val thumbnail: String?,
    val duration: Long,
    val type: String,
) {
    val isAudio: Boolean get() = type == TYPE_AUDIO

    companion object {
        const val TYPE_AUDIO = "audio"
        const val TYPE_VIDEO = "video"
    }
}

object FavouriteStore {
    private const val FILE = "vicky_favourites"
    private const val KEY = "items"

    private lateinit var prefs: SharedPreferences

    val items = MutableStateFlow<List<FavItem>>(emptyList())

    fun init(context: Context) {
        prefs = context.applicationContext.getSharedPreferences(FILE, Context.MODE_PRIVATE)
        items.value = load()
    }

    fun isFavourite(id: String): Boolean = items.value.any { it.id == id }

    fun toggle(item: FavItem): Boolean {
        val list = items.value.toMutableList()
        val index = list.indexOfFirst { it.id == item.id }
        val added: Boolean
        if (index >= 0) {
            list.removeAt(index)
            added = false
        } else {
            list.add(0, item)
            added = true
        }
        items.value = list
        save(list)
        return added
    }

    fun remove(id: String) {
        val list = items.value.filterNot { it.id == id }
        items.value = list
        save(list)
    }

    private fun load(): List<FavItem> {
        val raw = prefs.getString(KEY, null) ?: return emptyList()
        return runCatching {
            val array = JSONArray(raw)
            (0 until array.length()).mapNotNull { index ->
                val obj = array.optJSONObject(index) ?: return@mapNotNull null
                val id = obj.optString("id")
                if (id.isBlank()) return@mapNotNull null
                FavItem(
                    id = id,
                    title = obj.optString("title"),
                    uploader = obj.optString("uploader"),
                    thumbnail = obj.optString("thumbnail").takeIf { it.isNotBlank() },
                    duration = obj.optLong("duration"),
                    type = obj.optString("type", FavItem.TYPE_VIDEO),
                )
            }
        }.getOrDefault(emptyList())
    }

    private fun save(list: List<FavItem>) {
        val array = JSONArray()
        list.forEach { item ->
            array.put(
                JSONObject()
                    .put("id", item.id)
                    .put("title", item.title)
                    .put("uploader", item.uploader)
                    .put("thumbnail", item.thumbnail.orEmpty())
                    .put("duration", item.duration)
                    .put("type", item.type),
            )
        }
        prefs.edit().putString(KEY, array.toString()).apply()
    }
}
