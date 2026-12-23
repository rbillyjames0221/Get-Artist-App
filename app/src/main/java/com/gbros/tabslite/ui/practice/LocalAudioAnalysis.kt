package com.gbros.tabslite.ui.practice

import java.io.InputStream
import java.io.DataInputStream
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.withContext

internal data class TimedChord(val milliseconds: Long, val chord: ChordEstimate)

private fun DataInputStream.le16(): Int = readUnsignedByte() or (readUnsignedByte() shl 8)
private fun DataInputStream.le32(): Long = le16().toLong() or (le16().toLong() shl 16)
private fun DataInputStream.tag(): String = ByteArray(4).also { readFully(it) }.toString(Charsets.US_ASCII)
private fun DataInputStream.skipExact(count: Long) {
    var remaining = count
    while (remaining > 0) {
        val skipped = skip(remaining)
        if (skipped > 0) remaining -= skipped else { readByte(); remaining-- }
    }
}

/** Streaming PCM16 WAV reader; bounded memory, no network or native dependencies. */
internal suspend fun analyzeWav(input: InputStream): List<TimedChord> = withContext(Dispatchers.IO) {
    DataInputStream(input.buffered()).use { stream ->
        require(stream.tag() == "RIFF") { "Expected RIFF WAV" }
        var remaining = stream.le32()
        require(remaining >= 4 && stream.tag() == "WAVE")
        remaining -= 4
        var rate = 0
        var channels = 0
        while (remaining >= 8) {
            currentCoroutineContext().ensureActive()
            val tag = stream.tag()
            val size = stream.le32()
            val padded = size + size % 2
            remaining -= 8
            require(padded <= remaining) { "Invalid WAV chunk size" }
            when (tag) {
                "fmt " -> {
                    require(size >= 16)
                    require(stream.le16() == 1) { "Only uncompressed PCM WAV is supported" }
                    channels = stream.le16()
                    val sampleRate = stream.le32()
                    stream.le32()
                    val alignment = stream.le16()
                    require(stream.le16() == 16 && channels in 1..2 && sampleRate in 8000L..96000L && alignment == channels * 2) { "Use 16-bit mono or stereo PCM WAV" }
                    rate = sampleRate.toInt()
                    stream.skipExact(padded - 16)
                }
                "data" -> {
                    require(rate > 0 && channels > 0)
                    val frames = size / (channels * 2)
                    require(frames <= rate.toLong() * 1800) { "Maximum audio length is 30 minutes" }
                    val result = mutableListOf<TimedChord>()
                    val window = ShortArray(rate)
                    var position = 0L
                    while (position < frames) {
                        currentCoroutineContext().ensureActive()
                        val count = minOf(window.size.toLong(), frames - position).toInt()
                        for (i in 0 until count) {
                            var sum = 0
                            repeat(channels) { sum += stream.le16().toShort().toInt() }
                            window[i] = (sum / channels).toShort()
                        }
                        val estimate = estimateChord(if (count == window.size) window else window.copyOf(count), rate)
                        result.add(TimedChord(position * 1000 / rate, estimate))
                        position += count
                    }
                    return@withContext result
                }
                else -> stream.skipExact(padded)
            }
            remaining -= padded
        }
        error("No WAV audio data found")
    }
}
