package com.vickyplay.app.data

import android.content.Context
import android.content.SharedPreferences
import com.vickyplay.app.audio.DjEngine
import kotlinx.coroutines.flow.MutableStateFlow
import org.json.JSONObject

object DjStore {
    private const val FILE = "vicky_dj"
    private const val KEY = "settings"

    private lateinit var prefs: SharedPreferences

    val settings = MutableStateFlow(DjSettings())

    fun init(context: Context) {
        prefs = context.applicationContext.getSharedPreferences(FILE, Context.MODE_PRIVATE)
        val raw = prefs.getString(KEY, null)
        val loaded = if (raw.isNullOrBlank()) {
            DjSettings()
        } else {
            runCatching { DjSettings.fromJson(JSONObject(raw)) }.getOrDefault(DjSettings())
        }
        settings.value = loaded
        DjEngine.apply(loaded)
    }

    fun update(value: DjSettings, persist: Boolean = true) {
        settings.value = value
        DjEngine.apply(value)
        if (persist && ::prefs.isInitialized) {
            prefs.edit().putString(KEY, value.toJson().toString()).apply()
        }
    }

    fun reset() {
        update(DjSettings())
    }
}
