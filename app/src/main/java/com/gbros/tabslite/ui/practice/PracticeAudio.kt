package com.gbros.tabslite.ui.practice

import android.media.AudioAttributes
import android.media.AudioFormat
import android.media.AudioTrack
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.withContext
import kotlin.math.*

/** Generates continuous PCM; beat timing follows the audio sample clock. */
internal suspend fun playMetronome(bpm: Int, meter: Int) = withContext(Dispatchers.IO) {
    require(bpm in 30..240 && meter in 2..6)
    val rate = 44100
    val minimum = AudioTrack.getMinBufferSize(rate, AudioFormat.CHANNEL_OUT_MONO, AudioFormat.ENCODING_PCM_16BIT)
    check(minimum > 0)
    val track = AudioTrack.Builder()
        .setAudioAttributes(AudioAttributes.Builder().setUsage(AudioAttributes.USAGE_MEDIA).setContentType(AudioAttributes.CONTENT_TYPE_MUSIC).build())
        .setAudioFormat(AudioFormat.Builder().setSampleRate(rate).setChannelMask(AudioFormat.CHANNEL_OUT_MONO).setEncoding(AudioFormat.ENCODING_PCM_16BIT).build())
        .setBufferSizeInBytes(max(minimum, 4096))
        .setTransferMode(AudioTrack.MODE_STREAM).build()
    try {
        check(track.state == AudioTrack.STATE_INITIALIZED)
        val buffer = ShortArray(512)
        val period = rate * 60.0 / bpm
        var sample = 0L
        track.play()
        while (true) {
            currentCoroutineContext().ensureActive()
            for (i in buffer.indices) {
                val beat = floor(sample / period).toLong()
                val phase = sample - beat * period
                val seconds = phase / rate
                val hz = if (beat % meter == 0L) 1600.0 else 1000.0
                buffer[i] = if (seconds < 0.045) (10000 * exp(-seconds * 100) * sin(2 * PI * hz * seconds)).toInt().toShort() else 0
                sample++
            }
            var offset = 0
            while (offset < buffer.size) {
                currentCoroutineContext().ensureActive()
                val written = track.write(buffer, offset, buffer.size - offset, AudioTrack.WRITE_BLOCKING)
                check(written > 0) { "Audio output failed: $written" }
                offset += written
            }
        }
    } finally { runCatching { track.stop() }; track.release() }
}

internal data class ChordEstimate(val label: String, val confidence: Double)

/** Baseline major/minor recognition from a 12-bin chroma vector. Not a full transcription model. */
internal object ChordRecognition {
    private val names = listOf("C","C#","D","D#","E","F","F#","G","G#","A","A#","B")
    fun classify(chroma: DoubleArray): ChordEstimate {
        require(chroma.size == 12 && chroma.all { it.isFinite() && it >= 0 })
        val total = chroma.sum()
        if (total <= 1e-9) return ChordEstimate("N", 0.0)
        val candidates = (0..11).flatMap { root ->
            listOf(false, true).map { minor ->
                val third = (root + if (minor) 3 else 4) % 12
                val fifth = (root + 7) % 12
                val score = (chroma[root] + chroma[third] + chroma[fifth]) / total
                ChordEstimate(names[root] + if (minor) "m" else "", score)
            }
        }.sortedByDescending { it.confidence }
        val best = candidates.first()
        return if (best.confidence < 0.55 || best.confidence - candidates[1].confidence < 0.04) ChordEstimate("N", 0.0) else best
    }
}

/** Analyze a mono PCM window using windowed Goertzel filters across guitar-range notes. */
internal fun estimateChord(samples: ShortArray, sampleRate: Int): ChordEstimate {
    require(sampleRate > 0 && samples.isNotEmpty())
    val rms = sqrt(samples.sumOf { it.toDouble() * it } / samples.size)
    if (rms < 80) return ChordEstimate("N", 0.0)
    val window = DoubleArray(samples.size) { i -> samples[i] * (0.5 - 0.5 * cos(2 * PI * i / max(1, samples.size - 1))) }
    val chroma = DoubleArray(12)
    for (midi in 40..83) {
        val frequency = 440.0 * 2.0.pow((midi - 69) / 12.0)
        if (frequency >= sampleRate / 2.0) continue
        val coefficient = 2 * cos(2 * PI * frequency / sampleRate)
        var previous = 0.0
        var older = 0.0
        for (value in window) {
            val next = value + coefficient * previous - older
            older = previous
            previous = next
        }
        val power = max(0.0, previous * previous + older * older - coefficient * previous * older)
        chroma[midi % 12] += sqrt(power)
    }
    return ChordRecognition.classify(chroma)
}
