package com.example.player

import androidx.annotation.OptIn
import androidx.media3.common.C
import androidx.media3.common.audio.AudioProcessor
import androidx.media3.common.audio.BaseAudioProcessor
import androidx.media3.common.util.UnstableApi
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import java.nio.ByteBuffer
import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.abs
import kotlin.math.exp
import kotlin.math.sqrt

/**
 * Publishes real-time 12-band PCM audio spectrum amplitudes [0f..1f] directly from ExoPlayer's
 * decoded audio stream without requiring dangerous RECORD_AUDIO permissions.
 */
object RealtimeSpectrumBus {
    private val _bands = MutableStateFlow(List(12) { 0.06f })
    val bands: StateFlow<List<Float>> = _bands.asStateFlow()

    @Volatile
    private var lastPublishMs: Long = 0L

    private val smoothed = FloatArray(12) { 0.06f }
    private val bandFreqs = doubleArrayOf(
        55.0, 95.0, 150.0, 240.0, 380.0, 620.0,
        1000.0, 1600.0, 2500.0, 4000.0, 6400.0, 10000.0,
    )

    fun hasSubscribers(): Boolean = _bands.subscriptionCount.value > 0

    fun publishFrame(monoWindow: FloatArray, count: Int, sampleRate: Int) {
        if (_bands.subscriptionCount.value == 0 || count < 64 || sampleRate <= 0) return
        val now = android.os.SystemClock.elapsedRealtime()
        if (now - lastPublishMs < 40L) return
        lastPublishMs = now

        val n = minOf(count, monoWindow.size)
        for (b in 0 until 12) {
            val freq = bandFreqs[b]
            if (freq >= sampleRate * 0.45) {
                smoothed[b] = (smoothed[b] * 0.72f).coerceAtLeast(0.05f)
                continue
            }
            val omega = (2.0 * PI * freq) / sampleRate
            val coeff = 2.0 * cos(omega)
            var q1 = 0.0
            var q2 = 0.0
            for (i in 0 until n) {
                val q0 = coeff * q1 - q2 + monoWindow[i]
                q2 = q1
                q1 = q0
            }
            val mag = sqrt((q1 * q1 + q2 * q2 - q1 * q2 * coeff).coerceAtLeast(0.0))
            // Normalize Goertzel magnitude relative to window length & gentle log-like compression
            val norm = ((mag / (n * 0.16)).toFloat()).coerceIn(0f, 1.35f)
            val target = sqrt(norm.coerceIn(0f, 1f)).coerceIn(0.05f, 1.0f)
            smoothed[b] = if (target > smoothed[b]) {
                smoothed[b] * 0.35f + target * 0.65f
            } else {
                smoothed[b] * 0.74f + target * 0.26f
            }.coerceIn(0.05f, 1.0f)
        }
        _bands.value = smoothed.toList()
    }

    fun reset() {
        for (i in 0 until 12) smoothed[i] = 0.06f
        _bands.value = List(12) { 0.06f }
    }
}

object RealtimeWaveformBus {
    private val _deckA = MutableStateFlow(List(96) { 0f })
    private val _deckB = MutableStateFlow(List(96) { 0f })
    val deckA: StateFlow<List<Float>> = _deckA.asStateFlow()
    val deckB: StateFlow<List<Float>> = _deckB.asStateFlow()
    fun publish(deckIndex: Int, samples: FloatArray) {
        val frame = samples.toList()
        if (deckIndex == 0) _deckA.value = frame else _deckB.value = frame
    }
    fun clear(deckIndex: Int) {
        if (deckIndex == 0) _deckA.value = List(96) { 0f } else _deckB.value = List(96) { 0f }
    }
    fun reset() {
        clear(0)
        clear(1)
    }
}

@OptIn(UnstableApi::class)
class BalanceAudioProcessor : BaseAudioProcessor() {

    @Volatile
    private var balance: Float = 0.0f // -1.0f = full left, 0.0f = center, +1.0f = full right

    @Volatile
    private var normalizationGain: Float = 1.0f

    @Volatile
    var emitSpectrum: Boolean = true

    @Volatile
    var deckIndex: Int = 0

    @Volatile private var lowBandGain: Float = 1.0f
    @Volatile private var midBandGain: Float = 1.0f
    @Volatile private var highBandGain: Float = 1.0f

    private var lowStateLeft = 0f
    private var lowStateRight = 0f
    private var upperStateLeft = 0f
    private var upperStateRight = 0f
    private var lowAlpha = 0.025f
    private var upperAlpha = 0.35f

    private val spectrumWindow = FloatArray(256)
    private var windowFill = 0
    private val waveformWindow = FloatArray(96)
    private var waveformFill = 0
    private var waveformSampleCounter = 0
    private var configuredSampleRate = 44100

    fun setBalance(value: Float) {
        balance = value.coerceIn(-1.0f, 1.0f)
    }

    fun getBalance(): Float = balance

    /** Three-band DJ EQ gains, applied to decoded PCM on this deck. */
    fun setDjEq(low: Float, mid: Float, high: Float) {
        lowBandGain = low.coerceIn(0f, 1.8f)
        midBandGain = mid.coerceIn(0f, 1.8f)
        highBandGain = high.coerceIn(0f, 1.8f)
    }

    fun resetDjEq() = setDjEq(1f, 1f, 1f)

    fun setNormalizationGain(gain: Float) {
        normalizationGain = gain.coerceIn(0.35f, 1.65f)
    }

    override fun onConfigure(inputAudioFormat: AudioProcessor.AudioFormat): AudioProcessor.AudioFormat {
        if (inputAudioFormat.channelCount != 2 || inputAudioFormat.encoding != C.ENCODING_PCM_16BIT) {
            return AudioProcessor.AudioFormat.NOT_SET
        }
        configuredSampleRate = inputAudioFormat.sampleRate.coerceAtLeast(8000)
        lowAlpha = (1.0 - exp(-2.0 * PI * 180.0 / configuredSampleRate)).toFloat()
        upperAlpha = (1.0 - exp(-2.0 * PI * 4200.0 / configuredSampleRate)).toFloat()
        lowStateLeft = 0f
        lowStateRight = 0f
        upperStateLeft = 0f
        upperStateRight = 0f
        return inputAudioFormat
    }

    override fun isActive(): Boolean {
        return super.isActive()
    }

    override fun queueInput(inputBuffer: ByteBuffer) {
        val remaining = inputBuffer.remaining()
        if (remaining == 0) return

        val currentBalance = balance
        val normGain = normalizationGain
        val lowGain = lowBandGain
        val midGain = midBandGain
        val highGain = highBandGain
        val leftGain = (if (currentBalance > 0f) (1f - currentBalance).coerceIn(0f, 1f) else 1f) * normGain
        val rightGain = (if (currentBalance < 0f) (1f + currentBalance).coerceIn(0f, 1f) else 1f) * normGain
        val shouldEmit = emitSpectrum && RealtimeSpectrumBus.hasSubscribers()

        val outputBuffer = replaceOutputBuffer(remaining)
        while (inputBuffer.remaining() >= 4) {
            val leftSample = inputBuffer.short
            val rightSample = inputBuffer.short
            val left = leftSample / 32768f
            val right = rightSample / 32768f
            lowStateLeft += lowAlpha * (left - lowStateLeft)
            lowStateRight += lowAlpha * (right - lowStateRight)
            upperStateLeft += upperAlpha * (left - upperStateLeft)
            upperStateRight += upperAlpha * (right - upperStateRight)

            val leftLow = lowStateLeft
            val rightLow = lowStateRight
            val leftHigh = left - upperStateLeft
            val rightHigh = right - upperStateRight
            val leftMid = upperStateLeft - lowStateLeft
            val rightMid = upperStateRight - lowStateRight
            val equalizedLeft = (leftLow * lowGain + leftMid * midGain + leftHigh * highGain) * 32768f
            val equalizedRight = (rightLow * lowGain + rightMid * midGain + rightHigh * highGain) * 32768f
            val adjustedLeft = (equalizedLeft * leftGain).toInt()
                .coerceIn(Short.MIN_VALUE.toInt(), Short.MAX_VALUE.toInt()).toShort()
            val adjustedRight = (equalizedRight * rightGain).toInt()
                .coerceIn(Short.MIN_VALUE.toInt(), Short.MAX_VALUE.toInt()).toShort()
            outputBuffer.putShort(adjustedLeft)
            outputBuffer.putShort(adjustedRight)

            waveformSampleCounter++
            if (waveformSampleCounter >= 64) {
                waveformSampleCounter = 0
                waveformWindow[waveformFill++] = maxOf(abs(adjustedLeft.toFloat()), abs(adjustedRight.toFloat())) / 32768f
                if (waveformFill >= waveformWindow.size) {
                    RealtimeWaveformBus.publish(deckIndex, waveformWindow)
                    waveformFill = 0
                }
            }

            if (shouldEmit) {
                spectrumWindow[windowFill++] = ((adjustedLeft + adjustedRight) * 0.5f) / 32768f
                if (windowFill >= spectrumWindow.size) {
                    RealtimeSpectrumBus.publishFrame(spectrumWindow, windowFill, configuredSampleRate)
                    windowFill = 0
                }
            }
        }
        while (inputBuffer.hasRemaining()) {
            outputBuffer.put(inputBuffer.get())
        }
        outputBuffer.flip()
    }
}
