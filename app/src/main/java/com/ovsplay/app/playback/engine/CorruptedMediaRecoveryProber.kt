package com.ovsplay.app.playback.engine

import android.media.MediaCodec
import android.media.MediaFormat
import android.net.Uri
import android.os.SystemClock
import androidx.media3.common.C
import androidx.media3.common.Format
import androidx.media3.common.MimeTypes
import androidx.media3.common.ParserException
import androidx.media3.common.util.ParsableByteArray
import androidx.media3.common.util.UnstableApi
import androidx.media3.datasource.DataSource
import androidx.media3.datasource.DataSpec
import androidx.media3.extractor.DefaultExtractorInput
import androidx.media3.extractor.DefaultExtractorsFactory
import androidx.media3.extractor.Extractor
import androidx.media3.extractor.ExtractorInput
import androidx.media3.extractor.ExtractorOutput
import androidx.media3.extractor.PositionHolder
import androidx.media3.extractor.SeekMap
import androidx.media3.extractor.TrackOutput
import androidx.media3.extractor.mkv.MatroskaExtractor
import androidx.media3.extractor.mp4.FragmentedMp4Extractor
import androidx.media3.extractor.mp4.Mp4Extractor
import com.ovsplay.app.playback.debug.PlaybackDiagnosticLog
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.withContext
import java.io.ByteArrayOutputStream
import java.nio.ByteBuffer
import kotlin.coroutines.coroutineContext

/**
 * Shared global recovery budget enforced across all hops of a corruption recovery session.
 * Hard limits: 6000ms total time, 128 MB total bytes scanned, 3 hops maximum.
 */
class RecoveryBudget(
    val maxTimeMs: Long = DEFAULT_MAX_TIME_MS,
    val maxBytes: Long = DEFAULT_MAX_BYTES,
    val maxHops: Int = DEFAULT_MAX_HOPS,
    private val clockMs: () -> Long = { System.nanoTime() / 1_000_000L }
) {
    private val startTimeMs: Long = clockMs()
    private var bytesScanned: Long = 0L
    private var hopsUsed: Int = 0

    @Synchronized
    fun elapsedMs(): Long = (clockMs() - startTimeMs).coerceAtLeast(0L)

    @Synchronized
    fun remainingTimeMs(): Long = (maxTimeMs - elapsedMs()).coerceAtLeast(0L)

    @Synchronized
    fun remainingBytes(): Long = (maxBytes - bytesScanned).coerceAtLeast(0L)

    @Synchronized
    fun totalBytesScanned(): Long = bytesScanned

    @Synchronized
    fun totalHopsUsed(): Int = hopsUsed

    @Synchronized
    fun canContinue(): Boolean {
        return remainingTimeMs() > 0L && remainingBytes() > 0L && hopsUsed <= maxHops
    }

    @Synchronized
    fun consumeHop(): Boolean {
        if (remainingTimeMs() <= 0L || remainingBytes() <= 0L || hopsUsed >= maxHops) {
            return false
        }
        hopsUsed++
        return true
    }

    @Synchronized
    fun consumeBytes(bytes: Long): Boolean {
        if (bytes > 0L) {
            bytesScanned += bytes
        }
        return remainingTimeMs() > 0L && bytesScanned <= maxBytes
    }

    companion object {
        const val DEFAULT_MAX_TIME_MS = 6_000L
        const val DEFAULT_MAX_BYTES = 128L * 1024L * 1024L
        const val DEFAULT_MAX_HOPS = 3
    }
}

data class RecoveryCandidate(
    val positionMs: Long,
    val byteOffset: Long
)

fun interface ByteRangeReader {
    fun readAt(offset: Long, length: Int): ByteArray?
}

fun interface DecodedOutputValidator {
    fun validate(format: Format, samples: List<ByteArray>, isVideo: Boolean): Boolean
}

/**
 * Stage 1 MKV Cluster scanner using exponential forward scan steps (256KB -> 1MB -> 4MB -> 16MB -> 64MB)
 * within the shared [RecoveryBudget]. Validates EBML VINT mask (`firstByte != 0x00`), Timecode (`0xE7`),
 * and at least one block child (`0xA3` SimpleBlock or `0xA0` BlockGroup).
 */
object MkvClusterScanner {

    private val EXPONENTIAL_STEP_BYTES = longArrayOf(
        256L * 1024L,
        1024L * 1024L,
        4L * 1024L * 1024L,
        16L * 1024L * 1024L,
        64L * 1024L * 1024L
    )

    private const val SCAN_CHUNK_BYTES = 256 * 1024
    private const val CLUSTER_PROBE_BYTES = 512
    private const val DEFAULT_TIMECODE_SCALE_NS = 1_000_000L
    private const val UNKNOWN_VINT_SIZE = -1L

    private const val ID_SEGMENT = 0x18538067L
    private const val ID_INFO = 0x1549A966L
    private const val ID_TIMECODE_SCALE = 0x2AD7B1L
    private const val ID_CLUSTER = 0x1F43B675L
    private const val ID_CLUSTER_TIMECODE = 0xE7L
    private const val ID_SIMPLE_BLOCK = 0xA3L
    private const val ID_BLOCK_GROUP = 0xA0L
    private const val ID_CLUSTER_POSITION = 0xA7L
    private const val ID_CLUSTER_PREV_SIZE = 0xABL
    private const val ID_SILENT_TRACKS = 0x5854L
    private const val ID_VOID = 0xECL

    private const val CLUSTER_B0: Byte = 0x1F
    private const val CLUSTER_B1: Byte = 0x43
    private const val CLUSTER_B2: Byte = 0xB6.toByte()
    private const val CLUSTER_B3: Byte = 0x75

    fun parseTimecodeScaleNs(reader: ByteRangeReader): Long {
        val headerBuf = reader.readAt(0L, 512 * 1024) ?: return DEFAULT_TIMECODE_SCALE_NS
        if (headerBuf.size < 12) return DEFAULT_TIMECODE_SCALE_NS
        var pos = 0
        var segmentStart = 0L
        while (pos < headerBuf.size) {
            val idLen = vintLength(headerBuf[pos])
            if (idLen !in 1..4 || pos + idLen > headerBuf.size) break
            val id = readRawBytesAsLong(headerBuf, pos, idLen)
            pos += idLen
            if (pos >= headerBuf.size) break
            val sizeLen = vintLength(headerBuf[pos])
            if (sizeLen !in 1..8 || pos + sizeLen > headerBuf.size) break
            val size = readVintSize(headerBuf, pos, sizeLen)
            pos += sizeLen
            if (id == ID_SEGMENT) {
                segmentStart = pos.toLong()
                break
            } else if (size >= 0L) {
                val next = pos.toLong() + size
                if (next >= headerBuf.size) break
                pos = next.toInt()
            } else {
                break
            }
        }
        if (segmentStart <= 0L || segmentStart >= headerBuf.size) return DEFAULT_TIMECODE_SCALE_NS
        var localPos = segmentStart.toInt()
        while (localPos < headerBuf.size - 2) {
            val idLen = vintLength(headerBuf[localPos])
            if (idLen !in 1..4 || localPos + idLen >= headerBuf.size) break
            val elemId = readRawBytesAsLong(headerBuf, localPos, idLen)
            val sizePos = localPos + idLen
            val sizeLen = vintLength(headerBuf[sizePos])
            if (sizeLen !in 1..8 || sizePos + sizeLen > headerBuf.size) break
            val elemSize = readVintSize(headerBuf, sizePos, sizeLen)
            val contentPos = sizePos + sizeLen
            if (elemId == ID_INFO && elemSize in 1L..65536L && contentPos + elemSize <= headerBuf.size) {
                return parseTimecodeScaleFromInfo(headerBuf, contentPos, contentPos + elemSize.toInt())
                    ?: DEFAULT_TIMECODE_SCALE_NS
            }
            if (elemId == ID_CLUSTER || elemSize < 0L) break
            val nextPos = contentPos.toLong() + elemSize
            if (nextPos >= headerBuf.size) break
            localPos = nextPos.toInt()
        }
        return DEFAULT_TIMECODE_SCALE_NS
    }

    fun scanForwardCandidates(
        reader: ByteRangeReader,
        startOffset: Long,
        fileLength: Long,
        brokenPosMs: Long,
        durationMs: Long,
        timecodeScaleNs: Long,
        budget: RecoveryBudget,
        onCheckCancel: () -> Unit = {}
    ): Sequence<RecoveryCandidate> = sequence {
        var cursor = startOffset.coerceAtLeast(0L)
        if (fileLength > 0L && cursor >= fileLength) return@sequence

        var stepIdx = 0
        while (budget.canContinue()) {
            onCheckCancel()
            if (fileLength > 0L && cursor + 8L > fileLength) break
            val stepLimit = EXPONENTIAL_STEP_BYTES[minOf(stepIdx, EXPONENTIAL_STEP_BYTES.lastIndex)]
            val stepBytes = minOf(stepLimit, budget.remainingBytes())
            if (stepBytes < 8L) break
            val stepEnd = if (fileLength > 0L) {
                minOf(fileLength, safeAdd(cursor, stepBytes))
            } else {
                safeAdd(cursor, stepBytes)
            }
            if (cursor + 8L > stepEnd) break

            var reachedEof = false
            while (cursor < stepEnd && budget.canContinue()) {
                onCheckCancel()
                val toRead = minOf(SCAN_CHUNK_BYTES.toLong(), stepEnd - cursor, budget.remainingBytes()).toInt()
                if (toRead < 8) {
                    if ((fileLength > 0L && fileLength - cursor < 8L) || budget.remainingBytes() < 8L) {
                        reachedEof = true
                    } else {
                        cursor = stepEnd
                    }
                    break
                }
                val buf = reader.readAt(cursor, toRead)
                if (buf == null || buf.isEmpty()) {
                    reachedEof = true
                    break
                }
                budget.consumeBytes(buf.size.toLong())
                if (buf.size < 8) {
                    reachedEof = true
                    break
                }

                val limit = buf.size - 4
                var i = 0
                while (i <= limit) {
                    if (buf[i] == CLUSTER_B0 &&
                        buf[i + 1] == CLUSTER_B1 &&
                        buf[i + 2] == CLUSTER_B2 &&
                        buf[i + 3] == CLUSTER_B3
                    ) {
                        val candidateOffset = cursor + i
                        val candidate = if (i + CLUSTER_PROBE_BYTES <= buf.size) {
                            validateClusterCandidate(
                                buf = buf,
                                offset = i,
                                fileOffset = candidateOffset,
                                fileLength = fileLength,
                                brokenPosMs = brokenPosMs,
                                durationMs = durationMs,
                                timecodeScaleNs = timecodeScaleNs
                            )
                        } else {
                            val probeBuf = reader.readAt(candidateOffset, CLUSTER_PROBE_BYTES)
                            if (probeBuf != null) {
                                budget.consumeBytes(probeBuf.size.toLong())
                                validateClusterCandidate(
                                    buf = probeBuf,
                                    offset = 0,
                                    fileOffset = candidateOffset,
                                    fileLength = fileLength,
                                    brokenPosMs = brokenPosMs,
                                    durationMs = durationMs,
                                    timecodeScaleNs = timecodeScaleNs
                                )
                            } else {
                                null
                            }
                        }
                        if (candidate != null) {
                            yield(candidate)
                        }
                    }
                    i++
                }

                if (buf.size < toRead) {
                    reachedEof = true
                    break
                }
                cursor += (buf.size - 3).coerceAtLeast(1)
            }

            if (reachedEof || (fileLength > 0L && cursor >= fileLength)) break
            stepIdx = minOf(stepIdx + 1, EXPONENTIAL_STEP_BYTES.lastIndex)
        }
    }

    internal fun validateClusterCandidate(
        buf: ByteArray,
        offset: Int,
        fileOffset: Long,
        fileLength: Long,
        brokenPosMs: Long,
        durationMs: Long,
        timecodeScaleNs: Long
    ): RecoveryCandidate? {
        if (offset + 12 > buf.size) return null
        if (buf[offset] != CLUSTER_B0 ||
            buf[offset + 1] != CLUSTER_B1 ||
            buf[offset + 2] != CLUSTER_B2 ||
            buf[offset + 3] != CLUSTER_B3
        ) {
            return null
        }

        val sizePos = offset + 4
        if (buf[sizePos].toInt() == 0) return null
        val sizeLen = vintLength(buf[sizePos])
        if (sizeLen !in 1..8 || sizePos + sizeLen >= buf.size) return null
        val clusterSize = readVintSize(buf, sizePos, sizeLen)
        if (clusterSize != UNKNOWN_VINT_SIZE) {
            if (clusterSize < 16L) return null
            if (fileLength > 0L && fileOffset + 4L + sizeLen + clusterSize > fileLength + 4096L) {
                return null
            }
        }

        var childPos = sizePos + sizeLen
        var foundTimecodeMs: Long? = null
        var foundBlockElement = false

        for (childIdx in 0 until 8) {
            if (childPos >= buf.size - 1) break
            if (buf[childPos].toInt() == 0) return null
            val childIdLen = vintLength(buf[childPos])
            if (childIdLen !in 1..4 || childPos + childIdLen >= buf.size) break
            val childId = readRawBytesAsLong(buf, childPos, childIdLen)
            childPos += childIdLen

            if (buf[childPos].toInt() == 0) return null
            val childSizeLen = vintLength(buf[childPos])
            if (childSizeLen !in 1..8 || childPos + childSizeLen > buf.size) break
            val childSize = readVintSize(buf, childPos, childSizeLen)
            if (childSize < 0L) break
            childPos += childSizeLen

            when (childId) {
                ID_CLUSTER_TIMECODE -> {
                    if (childSize !in 1L..8L || childPos + childSize.toInt() > buf.size) return null
                    val rawTimecode = readUnsignedInt(buf, childPos, childSize.toInt())
                    val timeUs = rawTimecodeToUs(rawTimecode, timecodeScaleNs)
                    if (timeUs < 0L) return null
                    foundTimecodeMs = timeUs / 1000L
                    childPos += childSize.toInt()
                }
                ID_SIMPLE_BLOCK, ID_BLOCK_GROUP -> {
                    if (childSize <= 0L) return null
                    foundBlockElement = true
                    break
                }
                ID_CLUSTER_POSITION, ID_CLUSTER_PREV_SIZE, ID_VOID, ID_SILENT_TRACKS -> {
                    if (childSize > 1024L || childPos + childSize > buf.size) break
                    childPos += childSize.toInt()
                }
                else -> return null
            }
        }

        val candidatePosMs = foundTimecodeMs ?: return null
        if (!foundBlockElement) return null
        if (candidatePosMs <= brokenPosMs) return null
        if (durationMs > 0L && candidatePosMs > durationMs) return null
        return RecoveryCandidate(positionMs = candidatePosMs, byteOffset = fileOffset)
    }

    private fun parseTimecodeScaleFromInfo(buf: ByteArray, start: Int, end: Int): Long? {
        var pos = start
        while (pos < end - 1) {
            val idLen = vintLength(buf[pos])
            if (idLen !in 1..4 || pos + idLen >= end) break
            val id = readRawBytesAsLong(buf, pos, idLen)
            pos += idLen
            val sizeLen = vintLength(buf[pos])
            if (sizeLen !in 1..8 || pos + sizeLen > end) break
            val size = readVintSize(buf, pos, sizeLen)
            pos += sizeLen
            if (size < 0L || pos + size > end) break
            if (id == ID_TIMECODE_SCALE && size in 1L..8L) {
                return readUnsignedInt(buf, pos, size.toInt())
            }
            pos += size.toInt()
        }
        return null
    }

    private fun rawTimecodeToUs(rawTimecode: Long, scaleNs: Long): Long {
        if (rawTimecode < 0L) return -1L
        val scale = if (scaleNs > 0L) scaleNs else DEFAULT_TIMECODE_SCALE_NS
        val wholeMsFactor = scale / 1000L
        val remNs = scale % 1000L
        if (rawTimecode > Long.MAX_VALUE / maxOf(wholeMsFactor, 1L)) return -1L
        return rawTimecode * wholeMsFactor + (rawTimecode * remNs) / 1000L
    }

    private fun vintLength(firstByte: Byte): Int {
        val b = firstByte.toInt() and 0xFF
        if (b == 0) return -1
        return Integer.numberOfLeadingZeros(b) - 24 + 1
    }

    private fun readRawBytesAsLong(buf: ByteArray, offset: Int, len: Int): Long {
        var value = 0L
        for (i in 0 until len) {
            value = (value shl 8) or (buf[offset + i].toLong() and 0xFFL)
        }
        return value
    }

    private fun readVintSize(buf: ByteArray, offset: Int, len: Int): Long {
        val firstMask = (1 shl (8 - len)) - 1
        var value = (buf[offset].toInt() and firstMask).toLong()
        for (i in 1 until len) {
            value = (value shl 8) or (buf[offset + i].toLong() and 0xFFL)
        }
        val allOnes = (1L shl (7 * len)) - 1L
        return if (value == allOnes) UNKNOWN_VINT_SIZE else value
    }

    private fun readUnsignedInt(buf: ByteArray, offset: Int, len: Int): Long {
        var value = 0L
        for (i in 0 until len) {
            value = (value shl 8) or (buf[offset + i].toLong() and 0xFFL)
        }
        return value
    }

    private fun safeAdd(a: Long, b: Long): Long {
        return if (a > Long.MAX_VALUE - b) Long.MAX_VALUE else a + b
    }
}

/**
 * Stage 1 SeekMap-based candidate discovery for MP4 and other indexed containers.
 * Steps forward (+5s, +15s, +30s, +60s, +120s, ...) using SeekMap sync-sample boundaries.
 */
@androidx.annotation.OptIn(UnstableApi::class)
object SeekMapCandidateDiscoverer {
    private val STEP_OFFSETS_MS = longArrayOf(5_000L, 15_000L, 30_000L, 60_000L, 120_000L)

    fun discoverCandidates(
        seekMap: SeekMap,
        brokenPosMs: Long,
        durationMs: Long
    ): List<RecoveryCandidate> {
        if (!seekMap.isSeekable) return emptyList()
        val effectiveDurMs = when {
            durationMs > 0L -> durationMs
            seekMap.durationUs != C.TIME_UNSET && seekMap.durationUs > 0L -> seekMap.durationUs / 1000L
            else -> Long.MAX_VALUE
        }

        val candidates = ArrayList<RecoveryCandidate>()
        val seenTimes = HashSet<Long>()
        var lastSteppedMs = brokenPosMs

        for (stepMs in STEP_OFFSETS_MS) {
            val probeMs = brokenPosMs + stepMs
            if (effectiveDurMs != Long.MAX_VALUE && probeMs > effectiveDurMs) break
            lastSteppedMs = probeMs
            addSyncPoints(seekMap, probeMs, brokenPosMs, effectiveDurMs, seenTimes, candidates)
        }

        // Continue stepping +120s if duration allows
        while (effectiveDurMs != Long.MAX_VALUE && lastSteppedMs + 120_000L <= effectiveDurMs && candidates.size < 24) {
            lastSteppedMs += 120_000L
            addSyncPoints(seekMap, lastSteppedMs, brokenPosMs, effectiveDurMs, seenTimes, candidates)
        }

        return candidates.sortedBy { it.positionMs }
    }

    private fun addSyncPoints(
        seekMap: SeekMap,
        probeMs: Long,
        brokenPosMs: Long,
        effectiveDurMs: Long,
        seenTimes: MutableSet<Long>,
        out: MutableList<RecoveryCandidate>
    ) {
        val points = seekMap.getSeekPoints(probeMs * 1000L)
        listOf(points.first, points.second).forEach { pt ->
            val ptMs = pt.timeUs / 1000L
            if (ptMs > brokenPosMs &&
                (effectiveDurMs == Long.MAX_VALUE || ptMs <= effectiveDurMs) &&
                seenTimes.add(ptMs)
            ) {
                out += RecoveryCandidate(positionMs = ptMs, byteOffset = pt.position)
            }
        }
    }
}

/**
 * Stage 2 MediaCodec-backed decoder output validator.
 * Feeds demuxed access units into a temporary MediaCodec decoder and requires at least one
 * successfully decoded output video frame or PCM audio buffer without throwing.
 */
@androidx.annotation.OptIn(UnstableApi::class)
object MediaCodecDecodedOutputValidator : DecodedOutputValidator {

    override fun validate(format: Format, samples: List<ByteArray>, isVideo: Boolean): Boolean {
        val mime = format.sampleMimeType ?: return false
        if (samples.isEmpty()) return false

        var codec: MediaCodec? = null
        return try {
            val mediaFormat = buildMediaFormat(format, mime, isVideo) ?: return false
            codec = MediaCodec.createDecoderByType(mime)
            codec.configure(mediaFormat, null, null, 0)
            codec.start()

            var sampleIndex = 0
            var eosSent = false
            var decodedOutputCount = 0
            val bufferInfo = MediaCodec.BufferInfo()
            var iterations = 0

            while (iterations < 120 && decodedOutputCount == 0) {
                iterations++
                if (!eosSent) {
                    val inIdx = codec.dequeueInputBuffer(5_000L)
                    if (inIdx >= 0) {
                        val inBuf: ByteBuffer? = codec.getInputBuffer(inIdx)
                        if (sampleIndex < samples.size && inBuf != null) {
                            val data = samples[sampleIndex]
                            inBuf.clear()
                            val copyLen = minOf(data.size, inBuf.remaining())
                            inBuf.put(data, 0, copyLen)
                            val ptsUs = sampleIndex * 33_333L
                            codec.queueInputBuffer(inIdx, 0, copyLen, ptsUs, 0)
                            sampleIndex++
                        } else {
                            codec.queueInputBuffer(
                                inIdx,
                                0,
                                0,
                                sampleIndex * 33_333L,
                                MediaCodec.BUFFER_FLAG_END_OF_STREAM
                            )
                            eosSent = true
                        }
                    }
                }

                val outIdx = codec.dequeueOutputBuffer(bufferInfo, 10_000L)
                if (outIdx >= 0) {
                    val hasDecodedData = bufferInfo.size > 0 ||
                        (bufferInfo.flags and MediaCodec.BUFFER_FLAG_END_OF_STREAM) == 0
                    codec.releaseOutputBuffer(outIdx, false)
                    if (hasDecodedData && bufferInfo.size > 0) {
                        decodedOutputCount++
                        break
                    }
                    if ((bufferInfo.flags and MediaCodec.BUFFER_FLAG_END_OF_STREAM) != 0) {
                        break
                    }
                }
            }
            decodedOutputCount > 0
        } catch (_: Throwable) {
            false
        } finally {
            if (codec != null) {
                runCatching { codec.stop() }
                runCatching { codec.release() }
            }
        }
    }

    private fun buildMediaFormat(format: Format, mime: String, isVideo: Boolean): MediaFormat? {
        val mf = if (isVideo) {
            val w = format.width.takeIf { it > 0 } ?: return null
            val h = format.height.takeIf { it > 0 } ?: return null
            MediaFormat.createVideoFormat(mime, w, h)
        } else {
            val sr = format.sampleRate.takeIf { it > 0 } ?: 48_000
            val ch = format.channelCount.takeIf { it > 0 } ?: 2
            MediaFormat.createAudioFormat(mime, sr, ch)
        }
        format.initializationData.forEachIndexed { idx, csd ->
            mf.setByteBuffer("csd-$idx", ByteBuffer.wrap(csd))
        }
        return mf
    }
}

/**
 * Isolated two-stage corruption recovery prober.
 * Runs on [Dispatchers.IO] with its own DataSource, stateful Extractor, PositionHolder, and
 * temporary decoder, with zero interference with the active ExoPlayer instance.
 */
@androidx.annotation.OptIn(UnstableApi::class)
class CorruptedMediaRecoveryProber(
    private val dataSourceFactory: DataSource.Factory,
    private val outputValidator: DecodedOutputValidator = MediaCodecDecodedOutputValidator
) {

    suspend fun probeNextValidPosition(
        uri: Uri,
        mimeType: String?,
        brokenPosMs: Long,
        durationMs: Long,
        budget: RecoveryBudget
    ): Long? = withContext(Dispatchers.IO) {
        if (uri == Uri.EMPTY || !budget.canContinue()) return@withContext null

        val isMkv = isMkvMedia(uri, mimeType)
        var dataSource: DataSource? = null
        var extractor: Extractor? = null

        try {
            dataSource = dataSourceFactory.createDataSource()
            val openedLength = dataSource.open(DataSpec(uri))
            extractor = createIsolatedExtractor(uri, mimeType)

            var discoveredSeekMap: SeekMap? = null
            var tracksEnded = false
            val videoTracks = ArrayList<Pair<Int, Format>>()
            val audioTracks = ArrayList<Pair<Int, Format>>()

            val collectedSamples = HashMap<Int, MutableList<ByteArray>>()
            val currentSampleBuffers = HashMap<Int, ByteArrayOutputStream>()

            val probeOutput = object : ExtractorOutput {
                override fun track(id: Int, type: Int): TrackOutput {
                    return object : TrackOutput {
                        private var trackFormat: Format? = null
                        override fun format(format: Format) {
                            trackFormat = format
                            if (type == C.TRACK_TYPE_VIDEO || MimeTypes.isVideo(format.sampleMimeType)) {
                                videoTracks.removeAll { it.first == id }
                                videoTracks.add(id to format)
                            } else if (type == C.TRACK_TYPE_AUDIO || MimeTypes.isAudio(format.sampleMimeType)) {
                                audioTracks.removeAll { it.first == id }
                                audioTracks.add(id to format)
                            }
                        }

                        override fun sampleData(
                            input: androidx.media3.common.DataReader,
                            length: Int,
                            allowEndOfInput: Boolean,
                            sampleDataPart: Int
                        ): Int {
                            val buf = ByteArray(length)
                            var readTotal = 0
                            while (readTotal < length) {
                                val r = input.read(buf, readTotal, length - readTotal)
                                if (r == C.RESULT_END_OF_INPUT) {
                                    return if (allowEndOfInput) C.RESULT_END_OF_INPUT else throw java.io.EOFException()
                                }
                                if (r <= 0) break
                                readTotal += r
                            }
                            if (readTotal > 0) {
                                val out = currentSampleBuffers.getOrPut(id) { ByteArrayOutputStream() }
                                if (out.size() < 512 * 1024) {
                                    out.write(buf, 0, readTotal)
                                }
                            }
                            return readTotal
                        }

                        override fun sampleData(
                            data: ParsableByteArray,
                            length: Int,
                            sampleDataPart: Int
                        ) {
                            val out = currentSampleBuffers.getOrPut(id) { ByteArrayOutputStream() }
                            val slice = ByteArray(length)
                            data.readBytes(slice, 0, length)
                            if (out.size() < 512 * 1024) {
                                out.write(slice)
                            }
                        }

                        override fun sampleMetadata(
                            timeUs: Long,
                            flags: Int,
                            size: Int,
                            offset: Int,
                            cryptoData: TrackOutput.CryptoData?
                        ) {
                            val out = currentSampleBuffers.remove(id)
                            if (out != null && out.size() > 0) {
                                val list = collectedSamples.getOrPut(id) { ArrayList() }
                                if (list.size < 12) {
                                    list.add(out.toByteArray())
                                }
                            }
                        }
                    }
                }

                override fun endTracks() {
                    tracksEnded = true
                }

                override fun seekMap(seekMap: SeekMap) {
                    discoveredSeekMap = seekMap
                }
            }

            extractor.init(probeOutput)
            val positionHolder = PositionHolder()
            var input: ExtractorInput = DefaultExtractorInput(dataSource, 0L, openedLength)
            var headerSteps = 0
            while ((!tracksEnded || discoveredSeekMap == null) && headerSteps < 200 && budget.canContinue()) {
                coroutineContext.ensureActive()
                headerSteps++
                val res = extractor.read(input, positionHolder)
                budget.consumeBytes(4096L)
                if (res == Extractor.RESULT_SEEK) {
                    val seekPos = positionHolder.position
                    dataSource.close()
                    val len = dataSource.open(DataSpec.Builder().setUri(uri).setPosition(seekPos).build())
                    input = DefaultExtractorInput(dataSource, seekPos, if (len > 0L) seekPos + len else C.LENGTH_UNSET.toLong())
                } else if (res == Extractor.RESULT_END_OF_INPUT) {
                    break
                }
            }

            if (!tracksEnded || (videoTracks.isEmpty() && audioTracks.isEmpty())) {
                return@withContext null
            }

            val rangeReader = ByteRangeReader { offset, length ->
                readRangeIsolated(uri, offset, length)
            }

            // Stage 1: Container-Aware Candidate Discovery
            val candidates: Sequence<RecoveryCandidate> = if (isMkv) {
                val seekMap = discoveredSeekMap
                val startByte = if (seekMap != null && seekMap.isSeekable) {
                    seekMap.getSeekPoints(brokenPosMs * 1000L).first.position + 1L
                } else {
                    0L
                }
                val scaleNs = MkvClusterScanner.parseTimecodeScaleNs(rangeReader)
                MkvClusterScanner.scanForwardCandidates(
                    reader = rangeReader,
                    startOffset = startByte,
                    fileLength = openedLength,
                    brokenPosMs = brokenPosMs,
                    durationMs = durationMs,
                    timecodeScaleNs = scaleNs,
                    budget = budget,
                    onCheckCancel = { }
                )
            } else {
                val seekMap = discoveredSeekMap
                if (seekMap != null && seekMap.isSeekable) {
                    SeekMapCandidateDiscoverer.discoverCandidates(
                        seekMap = seekMap,
                        brokenPosMs = brokenPosMs,
                        durationMs = durationMs
                    ).asSequence()
                } else {
                    emptySequence()
                }
            }

            // Stage 2: Mandatory Decoded Output Validation
            val primaryVideo = videoTracks.firstOrNull()
            val primaryAudio = audioTracks.firstOrNull()
            val targetTrack = primaryVideo ?: primaryAudio ?: return@withContext null
            val isVideoTrack = primaryVideo != null

            for (candidate in candidates) {
                coroutineContext.ensureActive()
                if (!budget.canContinue()) break

                collectedSamples.clear()
                currentSampleBuffers.clear()

                val validated = try {
                    dataSource.close()
                    val seekOffset = candidate.byteOffset.coerceAtLeast(0L)
                    val len = dataSource.open(
                        DataSpec.Builder().setUri(uri).setPosition(seekOffset).build()
                    )
                    val totalLen = if (openedLength > 0L) openedLength else if (len > 0L) seekOffset + len else C.LENGTH_UNSET.toLong()
                    extractor.seek(seekOffset, candidate.positionMs * 1000L)
                    var probeInput: ExtractorInput = DefaultExtractorInput(dataSource, seekOffset, totalLen)
                    val posHolder = PositionHolder()
                    var reads = 0
                    while (reads < 96 && budget.canContinue()) {
                        coroutineContext.ensureActive()
                        reads++
                        val res = extractor.read(probeInput, posHolder)
                        budget.consumeBytes(8192L)
                        if (res == Extractor.RESULT_SEEK) {
                            val nextPos = posHolder.position
                            dataSource.close()
                            val nextLen = dataSource.open(DataSpec.Builder().setUri(uri).setPosition(nextPos).build())
                            val nextTotal = if (openedLength > 0L) openedLength else if (nextLen > 0L) nextPos + nextLen else C.LENGTH_UNSET.toLong()
                            probeInput = DefaultExtractorInput(dataSource, nextPos, nextTotal)
                        } else if (res == Extractor.RESULT_END_OF_INPUT) {
                            break
                        }
                        if ((collectedSamples[targetTrack.first]?.size ?: 0) >= 4) {
                            break
                        }
                    }

                    val samples = collectedSamples[targetTrack.first].orEmpty()
                    if (samples.isEmpty()) {
                        false
                    } else {
                        outputValidator.validate(targetTrack.second, samples, isVideoTrack)
                    }
                } catch (ce: CancellationException) {
                    throw ce
                } catch (_: ParserException) {
                    false
                } catch (_: IllegalStateException) {
                    false
                } catch (_: Throwable) {
                    false
                }

                if (validated) {
                    PlaybackDiagnosticLog.record(
                        "RECOVERY",
                        "Validated candidate pos=${candidate.positionMs}ms offset=${candidate.byteOffset} " +
                            "(elapsed=${budget.elapsedMs()}ms, scanned=${budget.totalBytesScanned() / 1024L}KB)"
                    )
                    return@withContext candidate.positionMs
                }
            }

            null
        } catch (ce: CancellationException) {
            throw ce
        } catch (t: Throwable) {
            PlaybackDiagnosticLog.record("RECOVERY", "Probe failed: ${t::class.java.simpleName}: ${t.message}")
            null
        } finally {
            withContext(NonCancellable) {
                runCatching { extractor?.release() }
                runCatching { dataSource?.close() }
            }
        }
    }

    private fun readRangeIsolated(uri: Uri, offset: Long, length: Int): ByteArray? {
        if (uri == Uri.EMPTY || offset < 0L || length <= 0) return null
        val ds = dataSourceFactory.createDataSource()
        return try {
            val spec = DataSpec.Builder()
                .setUri(uri)
                .setPosition(offset)
                .setLength(length.toLong())
                .build()
            val available = ds.open(spec)
            if (available == 0L) return ByteArray(0)
            val targetLen = if (available > 0L) minOf(length.toLong(), available).toInt() else length
            val buf = ByteArray(targetLen)
            var totalRead = 0
            while (totalRead < targetLen) {
                val read = ds.read(buf, totalRead, targetLen - totalRead)
                if (read == C.RESULT_END_OF_INPUT || read <= 0) break
                totalRead += read
            }
            if (totalRead == buf.size) buf else buf.copyOf(totalRead)
        } catch (_: Throwable) {
            null
        } finally {
            runCatching { ds.close() }
        }
    }

    private fun isMkvMedia(uri: Uri, mimeType: String?): Boolean {
        val m = mimeType?.lowercase().orEmpty()
        if (m.contains("matroska") || m.contains("webm")) return true
        val path = uri.toString().lowercase()
        return path.endsWith(".mkv") || path.endsWith(".webm")
    }

    private fun createIsolatedExtractor(uri: Uri, mimeType: String?): Extractor {
        val m = mimeType?.lowercase().orEmpty()
        val path = uri.toString().lowercase()
        return when {
            m.contains("matroska") || m.contains("webm") || path.endsWith(".mkv") || path.endsWith(".webm") ->
                MatroskaExtractor()
            m.contains("mp4") || path.endsWith(".mp4") || path.endsWith(".m4v") || path.endsWith(".mov") ->
                Mp4Extractor()
            else -> {
                val factory = DefaultExtractorsFactory()
                factory.createExtractors(uri, emptyMap()).firstOrNull() ?: FragmentedMp4Extractor()
            }
        }
    }
}
