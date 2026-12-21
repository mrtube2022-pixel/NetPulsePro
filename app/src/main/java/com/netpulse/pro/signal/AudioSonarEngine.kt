package com.netpulse.pro.signal

import android.media.AudioAttributes
import android.media.AudioFormat
import android.media.AudioTrack
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlin.math.PI
import kotlin.math.sin

/**
 * Pure-Kotlin AudioTrack sonar ping synthesizer whose pitch and cadence scale
 * smoothly with composite signal score (0..100) for eyes-free antenna hunting.
 */
class AudioSonarEngine {

    private var job: Job? = null
    @Volatile
    private var currentScore: Int = 50

    fun updateScore(score: Int) {
        currentScore = score.coerceIn(0, 100)
    }

    fun isRunning(): Boolean = job?.isActive == true

    fun start(scope: CoroutineScope) {
        if (job?.isActive == true) return
        job = scope.launch(Dispatchers.Default) {
            val sampleRate = 22050
            val minBuf = AudioTrack.getMinBufferSize(
                sampleRate,
                AudioFormat.CHANNEL_OUT_MONO,
                AudioFormat.ENCODING_PCM_16BIT
            ).coerceAtLeast(2048)

            val track = runCatching {
                AudioTrack.Builder()
                    .setAudioAttributes(
                        AudioAttributes.Builder()
                            .setUsage(AudioAttributes.USAGE_ASSISTANCE_SONIFICATION)
                            .setContentType(AudioAttributes.CONTENT_TYPE_SONIFICATION)
                            .build()
                    )
                    .setAudioFormat(
                        AudioFormat.Builder()
                            .setSampleRate(sampleRate)
                            .setEncoding(AudioFormat.ENCODING_PCM_16BIT)
                            .setChannelMask(AudioFormat.CHANNEL_OUT_MONO)
                            .build()
                    )
                    .setBufferSizeInBytes(minBuf)
                    .setTransferMode(AudioTrack.MODE_STREAM)
                    .build()
            }.getOrNull() ?: return@launch

            try {
                track.play()
                while (isActive) {
                    val s = currentScore
                    val freqHz = 380.0 + (s / 100.0) * 770.0 // 380 Hz (poor) -> 1150 Hz (excellent)
                    val intervalMs = (900L - (s * 7.2f).toLong()).coerceIn(180L, 900L)
                    val toneMs = 70
                    val numSamples = (sampleRate * toneMs) / 1000
                    val buffer = ShortArray(numSamples)

                    for (i in 0 until numSamples) {
                        // Smooth fade-in/fade-out envelope to eliminate clicks
                        val env = when {
                            i < numSamples / 10 -> i.toDouble() / (numSamples / 10.0)
                            i > numSamples * 7 / 10 -> (numSamples - i).toDouble() / (numSamples * 3 / 10.0)
                            else -> 1.0
                        }
                        val sample = sin(2.0 * PI * i * freqHz / sampleRate) * env * 0.28
                        buffer[i] = (sample * Short.MAX_VALUE).toInt().toShort()
                    }

                    track.write(buffer, 0, buffer.size)
                    delay(intervalMs)
                }
            } finally {
                runCatching {
                    track.stop()
                    track.release()
                }
            }
        }
    }

    fun stop() {
        job?.cancel()
        job = null
    }
}
