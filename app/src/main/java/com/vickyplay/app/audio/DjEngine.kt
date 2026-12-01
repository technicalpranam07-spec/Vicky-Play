package com.vickyplay.app.audio

import android.media.audiofx.BassBoost
import android.media.audiofx.Equalizer
import android.media.audiofx.LoudnessEnhancer
import android.media.audiofx.PresetReverb
import android.media.audiofx.Virtualizer
import androidx.media3.common.util.UnstableApi
import com.vickyplay.app.data.DjSettings
import com.vickyplay.app.data.DjStore
import kotlin.math.abs

/**
 * Applies DJ settings to the live audio session.
 *
 * [processor] always runs and provides the audible character; the platform
 * effects are optional enhancements and are created defensively so a device
 * that refuses them never breaks playback.
 */
@UnstableApi
object DjEngine {

    val processor = DjAudioProcessor()

    private var sessionId = 0

    private var equalizer: Equalizer? = null
    private var bassBoost: BassBoost? = null
    private var virtualizer: Virtualizer? = null
    private var loudness: LoudnessEnhancer? = null
    private var reverb: PresetReverb? = null

    @Synchronized
    fun onAudioSessionIdChanged(id: Int) {
        if (id == sessionId) {
            apply(DjStore.settings.value)
            return
        }
        releaseEffects()
        sessionId = id
        if (id > 0) createEffects(id)
        apply(DjStore.settings.value)
    }

    @Synchronized
    fun detach() {
        releaseEffects()
        sessionId = 0
    }

    private fun createEffects(id: Int) {
        equalizer = runCatching { Equalizer(0, id) }.getOrNull()
        bassBoost = runCatching { BassBoost(0, id) }.getOrNull()
        virtualizer = runCatching { Virtualizer(0, id) }.getOrNull()
        loudness = runCatching { LoudnessEnhancer(id) }.getOrNull()
        reverb = runCatching { PresetReverb(0, id) }.getOrNull()

        runCatching { equalizer?.enabled = false }
        runCatching { bassBoost?.enabled = false }
        runCatching { virtualizer?.enabled = false }
        runCatching { loudness?.enabled = false }
        runCatching { reverb?.enabled = false }
    }

    private fun releaseEffects() {
        runCatching { equalizer?.release() }
        runCatching { bassBoost?.release() }
        runCatching { virtualizer?.release() }
        runCatching { loudness?.release() }
        runCatching { reverb?.release() }
        equalizer = null
        bassBoost = null
        virtualizer = null
        loudness = null
        reverb = null
    }

    @Synchronized
    fun apply(settings: DjSettings) {
        val p = processor
        p.enabled = true
        p.masterGain = (settings.volume / 100f).coerceIn(0f, 10f)
        p.bassGain = 1f + (settings.bass + settings.deepBass * 1.4f) / 100f * 1.6f
        p.midGain = (settings.mid / 50f) * (1f + settings.vocal / 150f)
        p.trebleGain = 1f + (settings.treble + settings.clarity * 0.7f) / 100f * 1.4f
        p.stereoWidth = settings.stereo / 100f * 0.9f
        p.echoMix = settings.echo / 100f * 0.55f
        p.echoFeedback = 0.2f + settings.echo / 100f * 0.25f
        p.echoDelayMs = 300f + settings.echo / 100f * 220f
        p.compression = settings.dynamic / 100f

        applySystem(settings)
    }

    private fun applySystem(settings: DjSettings) {
        equalizer?.let { eq ->
            runCatching {
                val range = eq.bandLevelRange
                val maxLevel = if (range != null && range.size > 1) range[1].toInt() else 0
                if (maxLevel > 0) {
                    var anyBand = false
                    for (band in 0 until eq.numberOfBands.toInt()) {
                        val freqHz = eq.getCenterFreq(band.toShort()) / 1000
                        val desired = when {
                            freqHz < 200 -> settings.deepBass / 100f * 0.8f + settings.bass / 100f * 0.6f
                            freqHz < 600 -> settings.bass / 100f * 0.7f
                            freqHz < 2000 ->
                                (settings.mid - 50) / 50f * 0.5f + settings.vocal / 100f * 0.4f
                            freqHz < 6000 -> settings.clarity / 100f * 0.6f + settings.treble / 100f * 0.4f
                            else -> settings.treble / 100f * 0.7f
                        }.coerceIn(-1f, 1f)
                        if (abs(desired) > 0.01f) anyBand = true
                        val level = (desired * maxLevel).toInt()
                        eq.setBandLevel(band.toShort(), level.toShort())
                    }
                    eq.enabled = anyBand
                }
            }
        }

        bassBoost?.let { bb ->
            runCatching {
                val strength = (settings.bass * 10 + settings.deepBass * 4).coerceIn(0, 1000)
                bb.setStrength(strength.toShort())
                bb.enabled = strength > 0
            }
        }

        virtualizer?.let { v ->
            runCatching {
                val strength = (settings.surround * 10).coerceIn(0, 1000)
                v.setStrength(strength.toShort())
                v.enabled = strength > 0
            }
        }

        loudness?.let { le ->
            runCatching {
                val gain = settings.loudness * 12
                le.setTargetGain(gain)
                le.enabled = gain > 0
            }
        }

        reverb?.let { rv ->
            runCatching {
                if (settings.reverb > 0) {
                    val preset = when {
                        settings.reverb < 25 -> PresetReverb.PRESET_SMALLROOM
                        settings.reverb < 55 -> PresetReverb.PRESET_MEDIUMROOM
                        settings.reverb < 80 -> PresetReverb.PRESET_LARGEROOM
                        else -> PresetReverb.PRESET_PLATE
                    }
                    rv.preset = preset
                    rv.enabled = true
                } else {
                    rv.enabled = false
                }
            }
        }
    }
}
