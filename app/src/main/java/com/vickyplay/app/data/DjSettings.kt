package com.vickyplay.app.data

import org.json.JSONObject

data class DjSettings(
    val preset: String = PRESET_NORMAL,
    val volume: Int = 100,
    val bass: Int = 0,
    val deepBass: Int = 0,
    val mid: Int = 50,
    val treble: Int = 0,
    val vocal: Int = 0,
    val surround: Int = 0,
    val stereo: Int = 0,
    val clarity: Int = 0,
    val loudness: Int = 0,
    val dynamic: Int = 0,
    val reverb: Int = 0,
    val echo: Int = 0,
) {
    fun toJson(): JSONObject = JSONObject()
        .put("preset", preset)
        .put("volume", volume)
        .put("bass", bass)
        .put("deepBass", deepBass)
        .put("mid", mid)
        .put("treble", treble)
        .put("vocal", vocal)
        .put("surround", surround)
        .put("stereo", stereo)
        .put("clarity", clarity)
        .put("loudness", loudness)
        .put("dynamic", dynamic)
        .put("reverb", reverb)
        .put("echo", echo)

    companion object {
        const val PRESET_NORMAL = "Normal"

        fun fromJson(obj: JSONObject): DjSettings {
            val defaults = DjSettings()
            return DjSettings(
                preset = obj.optString("preset", defaults.preset),
                volume = obj.optInt("volume", defaults.volume).coerceIn(0, 1000),
                bass = obj.optInt("bass", defaults.bass).coerceIn(0, 100),
                deepBass = obj.optInt("deepBass", defaults.deepBass).coerceIn(0, 100),
                mid = obj.optInt("mid", defaults.mid).coerceIn(0, 100),
                treble = obj.optInt("treble", defaults.treble).coerceIn(0, 100),
                vocal = obj.optInt("vocal", defaults.vocal).coerceIn(0, 100),
                surround = obj.optInt("surround", defaults.surround).coerceIn(0, 100),
                stereo = obj.optInt("stereo", defaults.stereo).coerceIn(0, 100),
                clarity = obj.optInt("clarity", defaults.clarity).coerceIn(0, 100),
                loudness = obj.optInt("loudness", defaults.loudness).coerceIn(0, 100),
                dynamic = obj.optInt("dynamic", defaults.dynamic).coerceIn(0, 100),
                reverb = obj.optInt("reverb", defaults.reverb).coerceIn(0, 100),
                echo = obj.optInt("echo", defaults.echo).coerceIn(0, 100),
            )
        }
    }
}
