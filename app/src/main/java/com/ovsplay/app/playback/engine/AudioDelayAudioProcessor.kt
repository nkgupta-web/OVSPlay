package com.ovsplay.app.playback.engine

import androidx.media3.common.C
import androidx.media3.common.audio.AudioProcessor
import androidx.media3.common.audio.BaseAudioProcessor
import androidx.media3.common.util.UnstableApi
import androidx.media3.common.util.Util
import java.nio.ByteBuffer

/**
 * Sample-accurate, non-cumulative PCM audio delay processor supporting -5.0s to +5.0s.
 *
 * Positive delay (+ms) buffers PCM frames in a bounded ring buffer and emits silence while filling,
 * making audio play later than video.
 * Negative delay (-ms) drops PCM frames once for the delta to advance audio earlier than video.
 * Every [setDelayMs] update is treated as an absolute target offset so repeated adjustments
 * never accumulate timestamp drift.
 */
@UnstableApi
internal class AudioDelayAudioProcessor : BaseAudioProcessor() {

    @Volatile
    private var targetDelayMs: Long = 0L

    private var ringBuffer: ByteArray = ByteArray(0)
    private var ringReadPos: Int = 0
    private var ringWritePos: Int = 0
    private var ringBufferedBytes: Int = 0
    private var currentAppliedBytes: Long = 0L

    fun getDelayMs(): Long = targetDelayMs

    fun setDelayMs(ms: Long) {
        targetDelayMs = ms.coerceIn(MIN_DELAY_MS, MAX_DELAY_MS)
    }

    internal fun currentBufferedBytesForTest(): Int = ringBufferedBytes
    internal fun currentAppliedBytesForTest(): Long = currentAppliedBytes

    override fun onConfigure(inputAudioFormat: AudioProcessor.AudioFormat): AudioProcessor.AudioFormat {
        // Support 16-bit, 24-bit, 32-bit, and float linear PCM from both MediaCodec and FfmpegAudioRenderer.
        if (!Util.isEncodingLinearPcm(inputAudioFormat.encoding) ||
            inputAudioFormat.encoding == C.ENCODING_PCM_8BIT ||
            inputAudioFormat.bytesPerFrame <= 0
        ) {
            return AudioProcessor.AudioFormat.NOT_SET
        }
        return inputAudioFormat
    }

    override fun onFlush(streamMetadata: AudioProcessor.StreamMetadata) {
        resetDelayState()
    }

    override fun onReset() {
        resetDelayState()
        ringBuffer = ByteArray(0)
    }

    override fun onQueueEndOfStream() {
        val buffered = ringBufferedBytes
        if (buffered > 0) {
            val out = replaceOutputBuffer(buffered)
            drainRingTo(out, buffered)
            out.flip()
        }
        currentAppliedBytes = 0L
    }

    private fun resetDelayState() {
        ringReadPos = 0
        ringWritePos = 0
        ringBufferedBytes = 0
        currentAppliedBytes = 0L
    }

    override fun queueInput(inputBuffer: ByteBuffer) {
        val remaining = inputBuffer.remaining()
        if (remaining <= 0) return

        val fmt = inputAudioFormat
        if (fmt.bytesPerFrame <= 0 || fmt.sampleRate <= 0) {
            val out = replaceOutputBuffer(remaining)
            out.put(inputBuffer)
            out.flip()
            return
        }

        val maxCap = maxRingBytesForFormat(fmt)
        val targetBytes = computeTargetBytes(targetDelayMs, fmt, maxCap)
        val deltaBytes = targetBytes - currentAppliedBytes

        // Step A: Advance audio when deltaBytes < 0 (drop from ring first, then from input).
        if (deltaBytes < 0L) {
            var needToDrop = -deltaBytes
            if (ringBufferedBytes > 0) {
                val rawDropRing = minOf(ringBufferedBytes.toLong(), needToDrop).toInt()
                val alignedDropRing = (rawDropRing / fmt.bytesPerFrame) * fmt.bytesPerFrame
                if (alignedDropRing > 0) {
                    val cap = ringBuffer.size
                    if (cap > 0) {
                        ringReadPos = (ringReadPos + alignedDropRing) % cap
                    }
                    ringBufferedBytes -= alignedDropRing
                    currentAppliedBytes -= alignedDropRing
                    needToDrop -= alignedDropRing
                }
            }
            if (needToDrop > 0L && inputBuffer.hasRemaining()) {
                val rawDropInput = minOf(inputBuffer.remaining().toLong(), needToDrop).toInt()
                val alignedDropInput = (rawDropInput / fmt.bytesPerFrame) * fmt.bytesPerFrame
                if (alignedDropInput > 0) {
                    inputBuffer.position(inputBuffer.position() + alignedDropInput)
                    currentAppliedBytes -= alignedDropInput
                }
            }
        }

        val left = inputBuffer.remaining()
        if (left <= 0) return

        // Step B: Target is <= 0ms (zero or negative delay).
        if (targetBytes <= 0L) {
            val positiveDelta = (targetBytes - currentAppliedBytes).coerceAtLeast(0L)
            val silenceBytes = if (positiveDelta > 0L) {
                val capped = minOf(positiveDelta, maxCap.toLong()).toInt()
                (capped / fmt.bytesPerFrame) * fmt.bytesPerFrame
            } else {
                0
            }
            val totalOut = ringBufferedBytes + silenceBytes + left
            val out = replaceOutputBuffer(totalOut)
            if (ringBufferedBytes > 0) {
                drainRingTo(out, ringBufferedBytes)
            }
            if (silenceBytes > 0) {
                for (i in 0 until silenceBytes) out.put(0.toByte())
                currentAppliedBytes += silenceBytes
            }
            out.put(inputBuffer)
            out.flip()
            return
        }

        // Step C: Target is > 0ms (positive delay).
        val targetRingBytes = targetBytes.toInt().coerceIn(0, maxCap)
        // If currentAppliedBytes was negative (e.g. -200ms -> +200ms), first bring it to 0 with silence
        // before filling the positive delay ring.
        val preSilenceBytes = if (currentAppliedBytes < 0L) {
            val neededToZero = (-currentAppliedBytes).coerceAtMost(maxCap.toLong()).toInt()
            (neededToZero / fmt.bytesPerFrame) * fmt.bytesPerFrame
        } else {
            0
        }

        ensureRingCapacity(targetRingBytes + left + fmt.bytesPerFrame, maxCap)
        writeToRing(inputBuffer, left)
        currentAppliedBytes = (currentAppliedBytes.coerceAtMost(0L)) + ringBufferedBytes.toLong()

        if (ringBufferedBytes <= targetRingBytes) {
            val totalSilence = left + preSilenceBytes
            val out = replaceOutputBuffer(totalSilence)
            for (i in 0 until totalSilence) out.put(0.toByte())
            out.flip()
            if (preSilenceBytes > 0) {
                currentAppliedBytes = ringBufferedBytes.toLong()
            }
        } else {
            val emitCount = (ringBufferedBytes - targetRingBytes).coerceAtLeast(0)
            val alignedEmit = (emitCount / fmt.bytesPerFrame) * fmt.bytesPerFrame
            val totalOut = preSilenceBytes + alignedEmit
            if (totalOut > 0) {
                val out = replaceOutputBuffer(totalOut)
                if (preSilenceBytes > 0) {
                    for (i in 0 until preSilenceBytes) out.put(0.toByte())
                }
                if (alignedEmit > 0) {
                    drainRingTo(out, alignedEmit)
                }
                out.flip()
            }
            currentAppliedBytes = ringBufferedBytes.toLong()
        }
    }

    private fun maxRingBytesForFormat(fmt: AudioProcessor.AudioFormat): Int {
        val byFrames = (MAX_BUFFERED_FRAMES * fmt.bytesPerFrame.toLong())
            .coerceAtMost(MAX_RING_BYTES.toLong())
            .toInt()
        return (byFrames / fmt.bytesPerFrame) * fmt.bytesPerFrame
    }

    private fun computeTargetBytes(
        delayMs: Long,
        fmt: AudioProcessor.AudioFormat,
        maxRingBytes: Int
    ): Long {
        val rawFrames = (delayMs * fmt.sampleRate.toLong()) / 1000L
        return if (rawFrames >= 0L) {
            val rawBytes = rawFrames * fmt.bytesPerFrame.toLong()
            rawBytes.coerceAtMost(maxRingBytes.toLong())
        } else {
            rawFrames * fmt.bytesPerFrame.toLong()
        }
    }

    private fun ensureRingCapacity(needed: Int, maxCap: Int) {
        val cappedNeeded = needed.coerceAtMost(maxCap + 64 * 1024)
        if (ringBuffer.size >= cappedNeeded) return
        val newCap = maxOf(cappedNeeded, ringBuffer.size * 2).coerceAtMost(maxCap + 256 * 1024)
        val grown = ByteArray(newCap)
        if (ringBufferedBytes > 0 && ringBuffer.isNotEmpty()) {
            val firstChunk = minOf(ringBufferedBytes, ringBuffer.size - ringReadPos)
            System.arraycopy(ringBuffer, ringReadPos, grown, 0, firstChunk)
            val secondChunk = ringBufferedBytes - firstChunk
            if (secondChunk > 0) {
                System.arraycopy(ringBuffer, 0, grown, firstChunk, secondChunk)
            }
        }
        ringBuffer = grown
        ringReadPos = 0
        ringWritePos = ringBufferedBytes
    }

    private fun writeToRing(src: ByteBuffer, count: Int) {
        val cap = ringBuffer.size
        if (cap == 0) return
        val writable = minOf(count, cap - ringBufferedBytes)
        if (writable < count) {
            // Bounded safety: advance source if ring is at hard cap so memory never overflows.
            src.position(src.position() + (count - writable))
        }
        if (writable <= 0) return
        val first = minOf(writable, cap - ringWritePos)
        src.get(ringBuffer, ringWritePos, first)
        val second = writable - first
        if (second > 0) {
            src.get(ringBuffer, 0, second)
        }
        ringWritePos = (ringWritePos + writable) % cap
        ringBufferedBytes += writable
    }

    private fun drainRingTo(dst: ByteBuffer, count: Int) {
        val toRead = minOf(count, ringBufferedBytes)
        val cap = ringBuffer.size
        if (toRead <= 0 || cap == 0) return
        val first = minOf(toRead, cap - ringReadPos)
        dst.put(ringBuffer, ringReadPos, first)
        val second = toRead - first
        if (second > 0) {
            dst.put(ringBuffer, 0, second)
        }
        ringReadPos = (ringReadPos + toRead) % cap
        ringBufferedBytes -= toRead
    }

    companion object {
        const val MIN_DELAY_MS = -5_000L
        const val MAX_DELAY_MS = 5_000L
        const val MAX_BUFFERED_FRAMES = 48_000L * 5L
        const val MAX_RING_BYTES = 6 * 1024 * 1024 // 6 MB ceiling for multi-channel 5.1/7.1 PCM
    }
}
