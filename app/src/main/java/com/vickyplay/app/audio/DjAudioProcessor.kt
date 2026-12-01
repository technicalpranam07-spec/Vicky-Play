package com.vickyplay.app.audio

import androidx.media3.common.C
import androidx.media3.common.audio.AudioProcessor
import androidx.media3.common.util.UnstableApi
import java.nio.ByteBuffer
import java.nio.ByteOrder
import java.nio.ShortBuffer
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.exp
import kotlin.math.tanh

/**
 * Real-time DSP stage plugged into ExoPlayer's audio sink.
 *
 * The audible shaping happens here so every feature keeps working even when a
 * device refuses to create system audio effects. System effects (BassBoost,
 * Virtualizer, ...) are layered on top by [DjEngine].
 */
@UnstableApi
class DjAudioProcessor : AudioProcessor {

    @Volatile var enabled: Boolean = true

    @Volatile var masterGain: Float = 1f
    @Volatile var bassGain: Float = 1f
    @Volatile var midGain: Float = 1f
    @Volatile var trebleGain: Float = 1f
    @Volatile var stereoWidth: Float = 0f
    @Volatile var echoMix: Float = 0f
    @Volatile var echoFeedback: Float = 0.25f
    @Volatile var echoDelayMs: Float = 320f
    @Volatile var compression: Float = 0f

    private var outputFormat: AudioProcessor.AudioFormat = AudioProcessor.AudioFormat.NOT_SET
    private var active = false
    private var ended = false

    private var buffer: ByteBuffer = AudioProcessor.EMPTY_BUFFER

    private var channels = 2
    private var sampleRate = 44100

    private val lowState = FloatArray(MAX_CHANNELS)
    private val bandState = FloatArray(MAX_CHANNELS)
    private val frame = FloatArray(MAX_CHANNELS)

    private var echoBuffer = FloatArray(0)
    private var echoSize = 0
    private var echoIndex = 0
    private var currentEchoMs = -1f
    private var envelope = 0f

    override fun configure(inputAudioFormat: AudioProcessor.AudioFormat): AudioProcessor.AudioFormat {
        require(inputAudioFormat.encoding == C.ENCODING_PCM_16BIT) {
            "DjAudioProcessor only supports 16-bit PCM"
        }
        outputFormat = inputAudioFormat
        if (inputAudioFormat.channelCount !in 1..MAX_CHANNELS) {
            active = false
            return outputFormat
        }
        channels = inputAudioFormat.channelCount
        sampleRate = inputAudioFormat.sampleRate
        active = true
        ended = false
        lowState.fill(0f)
        bandState.fill(0f)
        currentEchoMs = -1f
        return outputFormat
    }

    override fun isActive(): Boolean = active

    override fun queueInput(inputBuffer: ByteBuffer) {
        if (!active || !enabled) return
        val remaining = inputBuffer.remaining()
        if (remaining < 2) {
            inputBuffer.position(inputBuffer.limit())
            return
        }
        ended = false
        val input = inputBuffer.order(ByteOrder.nativeOrder()).asShortBuffer()
        val totalSamples = input.remaining()
        val frames = totalSamples / channels
        if (frames <= 0) {
            inputBuffer.position(inputBuffer.limit())
            return
        }
        val bytes = frames * channels * 2
        if (buffer === AudioProcessor.EMPTY_BUFFER || buffer.capacity() < bytes) {
            buffer = ByteBuffer.allocateDirect(bytes).order(ByteOrder.nativeOrder())
        }
        buffer.clear()
        process(input, frames)
        buffer.flip()
        inputBuffer.position(inputBuffer.limit())
    }

    private fun process(input: ShortBuffer, frames: Int) {
        val output = buffer.asShortBuffer()
        val ch = channels
        updateEchoBuffer()
        val lowCoef = (1.0 - exp(-2.0 * PI * 180.0 / sampleRate)).toFloat()
        val highCoef = (1.0 - exp(-2.0 * PI * 4200.0 / sampleRate)).toFloat()

        val master = masterGain
        val bassG = bassGain
        val midG = midGain
        val trebleG = trebleGain
        val width = stereoWidth
        val mix = echoMix
        val feedback = echoFeedback
        val comp = compression
        val softClip = master > 1.0001f
        val softNorm = if (softClip) tanh((0.8 * master).toDouble()).toFloat() else 1f

        for (frameIndex in 0 until frames) {
            var peak = 0f
            for (c in 0 until ch) {
                val raw = input.get() / 32768f
                val low = lowState[c] + lowCoef * (raw - lowState[c])
                lowState[c] = low
                val band = bandState[c] + highCoef * (low - bandState[c])
                bandState[c] = band
                val mid = band - low
                val high = raw - band

                var value = low * bassG + mid * midG + high * trebleG
                val delayed = echoBuffer[echoIndex + c]
                echoBuffer[echoIndex + c] = value + delayed * feedback
                value += delayed * mix

                frame[c] = value
                val magnitude = abs(value)
                if (magnitude > peak) peak = magnitude
            }

            if (comp > 0f) {
                envelope = if (peak > envelope) {
                    envelope + (peak - envelope) * 0.3f
                } else {
                    envelope * 0.998f
                }
                if (envelope > 0.6f) {
                    val reduction = 1f / (1f + (envelope - 0.6f) * 6f * comp)
                    for (c in 0 until ch) frame[c] *= reduction
                }
            }

            if (ch == 2 && width > 0.001f) {
                val left = frame[0]
                val right = frame[1]
                val middle = (left + right) * 0.5f
                val side = (left - right) * 0.5f * (1f + width)
                frame[0] = middle + side
                frame[1] = middle - side
            }

            for (c in 0 until ch) {
                var out = frame[c] * master
                if (softClip) {
                    out = (tanh((out * 0.8).toDouble()) / softNorm).toFloat()
                }
                output.put((out * 32767f).toInt().coerceIn(-32768, 32767).toShort())
            }

            echoIndex += ch
            if (echoIndex >= echoSize) echoIndex = 0
        }
    }

    private fun updateEchoBuffer() {
        if (echoBuffer.isNotEmpty() && abs(currentEchoMs - echoDelayMs) < 0.5f) return
        currentEchoMs = echoDelayMs
        val delayFrames = ((echoDelayMs / 1000f) * sampleRate).toInt().coerceAtLeast(1)
        echoSize = delayFrames * channels
        if (echoBuffer.size != echoSize) {
            echoBuffer = FloatArray(echoSize)
        } else {
            echoBuffer.fill(0f)
        }
        echoIndex = 0
    }

    override fun queueEndOfStream() {
        ended = true
    }

    override fun getOutput(): ByteBuffer {
        val out = buffer
        buffer = AudioProcessor.EMPTY_BUFFER
        return out
    }

    override fun isEnded(): Boolean = ended && buffer === AudioProcessor.EMPTY_BUFFER

    override fun flush() {
        buffer = AudioProcessor.EMPTY_BUFFER
        ended = false
        lowState.fill(0f)
        bandState.fill(0f)
        echoBuffer.fill(0f)
        echoIndex = 0
        envelope = 0f
    }

    override fun reset() {
        active = false
        ended = false
        buffer = AudioProcessor.EMPTY_BUFFER
        lowState.fill(0f)
        bandState.fill(0f)
        echoBuffer = FloatArray(0)
        echoSize = 0
        echoIndex = 0
        currentEchoMs = -1f
        envelope = 0f
    }

    private companion object {
        const val MAX_CHANNELS = 8
    }
}
