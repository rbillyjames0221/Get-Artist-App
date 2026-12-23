package com.gbros.tabslite.ui.practice

import android.content.Context
import android.net.Uri
import android.media.MediaCodec
import android.media.MediaExtractor
import android.media.MediaFormat
import android.media.AudioFormat
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.withContext
import java.nio.ByteOrder

internal suspend fun analyzeAudio(context: Context, uri: Uri): List<TimedChord> = withContext(Dispatchers.IO) {
    val extractor = MediaExtractor()
    var codec: MediaCodec? = null
    try {
        extractor.setDataSource(context, uri, null)
        val index = (0 until extractor.trackCount).firstOrNull {
            extractor.getTrackFormat(it).getString(MediaFormat.KEY_MIME)?.startsWith("audio/") == true
        } ?: error("No audio track")
        extractor.selectTrack(index)
        val format = extractor.getTrackFormat(index)
        val decoder = MediaCodec.createDecoderByType(format.getString(MediaFormat.KEY_MIME)!!)
        codec = decoder
        decoder.configure(format, null, null, 0)
        decoder.start()
        var rate = format.getInteger(MediaFormat.KEY_SAMPLE_RATE)
        var channels = format.getInteger(MediaFormat.KEY_CHANNEL_COUNT)
        require(rate in 8000..96000 && channels in 1..8)
        var window = ShortArray(rate)
        var used = 0
        var frames = 0L
        var inputDone = false
        var outputDone = false
        val info = MediaCodec.BufferInfo()
        val result = mutableListOf<TimedChord>()
        while (!outputDone) {
            currentCoroutineContext().ensureActive()
            if (!inputDone) {
                val slot = decoder.dequeueInputBuffer(10000)
                if (slot >= 0) {
                    val buffer = decoder.getInputBuffer(slot) ?: error("Missing input buffer")
                    buffer.clear()
                    val count = extractor.readSampleData(buffer, 0)
                    if (count < 0) {
                        decoder.queueInputBuffer(slot, 0, 0, 0, MediaCodec.BUFFER_FLAG_END_OF_STREAM)
                        inputDone = true
                    } else {
                        decoder.queueInputBuffer(slot, 0, count, extractor.sampleTime, 0)
                        extractor.advance()
                    }
                }
            }
            val slot = decoder.dequeueOutputBuffer(info, 10000)
            if (slot == MediaCodec.INFO_OUTPUT_FORMAT_CHANGED) {
                val output = decoder.outputFormat
                val newRate = output.getInteger(MediaFormat.KEY_SAMPLE_RATE)
                val newChannels = output.getInteger(MediaFormat.KEY_CHANNEL_COUNT)
                require(newRate in 8000..96000 && newChannels in 1..8)
                require(!output.containsKey(MediaFormat.KEY_PCM_ENCODING) || output.getInteger(MediaFormat.KEY_PCM_ENCODING) == AudioFormat.ENCODING_PCM_16BIT)
                require(frames == 0L || (newRate == rate && newChannels == channels))
                rate = newRate; channels = newChannels; window = ShortArray(rate)
            } else if (slot >= 0) {
                try {
                    val buffer = decoder.getOutputBuffer(slot)
                    if (buffer != null && info.size > 0) {
                        buffer.position(info.offset)
                        buffer.limit(info.offset + info.size)
                        buffer.order(ByteOrder.LITTLE_ENDIAN)
                        while (buffer.remaining() >= channels * 2) {
                            var sum = 0
                            repeat(channels) { sum += buffer.short.toInt() }
                            window[used++] = (sum / channels).toShort()
                            frames++
                            require(frames <= rate.toLong() * 1800) { "Maximum duration is 30 minutes" }
                            if (used == window.size) {
                                result.add(TimedChord((frames - used) * 1000 / rate, estimateChord(window, rate)))
                                used = 0
                            }
                        }
                    }
                    outputDone = info.flags and MediaCodec.BUFFER_FLAG_END_OF_STREAM != 0
                } finally { decoder.releaseOutputBuffer(slot, false) }
            }
        }
        if (used > 0) result.add(TimedChord((frames - used) * 1000 / rate, estimateChord(window.copyOf(used), rate)))
        result
    } finally {
        codec?.let { runCatching { it.stop() }; it.release() }
        extractor.release()
    }
}
