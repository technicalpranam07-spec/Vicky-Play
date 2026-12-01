package com.vickyplay.app.data

object DjPresets {

    val names: List<String> = listOf(
        "Normal",
        "Bass Boost",
        "Deep Bass",
        "Vocal",
        "Treble",
        "3D Surround",
        "Loudness",
        "Night",
        "Party",
        "Acoustic",
    )

    fun create(name: String, volume: Int): DjSettings {
        val base = DjSettings(preset = name, volume = volume)
        return when (name) {
            "Bass Boost" -> base.copy(bass = 75, deepBass = 35, mid = 50, treble = 20, dynamic = 20)
            "Deep Bass" -> base.copy(bass = 60, deepBass = 90, mid = 45, treble = 10, dynamic = 25)
            "Vocal" -> base.copy(bass = 15, vocal = 80, mid = 60, clarity = 30)
            "Treble" -> base.copy(bass = 10, treble = 80, clarity = 55)
            "3D Surround" -> base.copy(surround = 75, stereo = 80, clarity = 25)
            "Loudness" -> base.copy(bass = 30, treble = 30, loudness = 80, dynamic = 60)
            "Night" -> base.copy(volume = volume.coerceAtMost(300), bass = 10, loudness = 30, dynamic = 50)
            "Party" -> base.copy(
                bass = 70,
                deepBass = 60,
                surround = 60,
                stereo = 70,
                dynamic = 40,
                reverb = 30,
                echo = 35,
            )
            "Acoustic" -> base.copy(mid = 60, vocal = 45, treble = 30, clarity = 35, reverb = 20)
            else -> base
        }
    }
}
