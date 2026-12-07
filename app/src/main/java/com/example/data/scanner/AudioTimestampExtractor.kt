package com.example.data.scanner

import android.content.ContentResolver
import android.content.Context
import android.net.Uri
import android.os.Build
import android.os.ParcelFileDescriptor
import android.provider.DocumentsContract
import android.provider.MediaStore
import android.system.Os
import java.io.FileInputStream
import java.nio.ByteBuffer
import java.nio.ByteOrder
import java.nio.channels.FileChannel
import java.nio.charset.Charset
import java.text.SimpleDateFormat
import java.util.Locale
import java.util.TimeZone
import kotlin.math.max

/**
 * Resolves the authentic file download / creation / modification timestamp from
 * SAF document metadata, POSIX inode stat, MediaStore (if accessible), and
 * embedded container/tagging headers (ID3v2 TDTG/TDEN, MP4 mvhd, Vorbis comments).
 *
 * Never falls back to app scan time so that "Recenti" matches Google Files ordering.
 */
object AudioTimestampExtractor {

    private const val YEAR_2000_MS = 946_684_800_000L
    private const val FUTURE_TOLERANCE_MS = 86_400_000L
    private const val SECONDS_THRESHOLD = 10_000_000_000L
    private const val MP4_EPOCH_OFFSET_SECONDS = 2_082_844_800L
    private const val MAX_ID3_SCAN_BYTES = 524_288
    private const val MAX_TEXT_TAG_BYTES = 128

    fun extractDownloadTimestamp(
        context: Context,
        resolver: ContentResolver,
        documentUri: Uri,
        cursorLastModified: Long,
        fileName: String,
    ): Long {
        val now = System.currentTimeMillis()
        var fsModifiedMs = normalizeTimestamp(cursorLastModified, now)

        if (fsModifiedMs <= 0L) {
            fsModifiedMs = queryDocumentLastModified(resolver, documentUri, now)
        }

        var fstatMtimeMs = 0L
        var fstatCtimeMs = 0L
        var embeddedTaggingMs = 0L

        runCatching {
            resolver.openFileDescriptor(documentUri, "r")?.use { pfd ->
                val statTimes = readPosixStatTimes(pfd, now)
                fstatMtimeMs = statTimes.first
                fstatCtimeMs = statTimes.second

                embeddedTaggingMs = readEmbeddedContainerTimestamp(pfd, fileName, now)
            }
        }

        val resolvedFsModified = max(fsModifiedMs, fstatMtimeMs)
        val primaryDownloadMs = max(resolvedFsModified, embeddedTaggingMs)
        if (primaryDownloadMs > 0L) {
            return primaryDownloadMs
        }

        val mediaStoreTimes = queryMediaStoreTimestampsIfAllowed(context, resolver, documentUri, now)
        val mediaStoreBest = max(mediaStoreTimes.first, mediaStoreTimes.second)
        if (mediaStoreBest > 0L) {
            return mediaStoreBest
        }

        return fstatCtimeMs
    }

    private fun queryDocumentLastModified(
        resolver: ContentResolver,
        documentUri: Uri,
        now: Long,
    ): Long {
        return runCatching {
            resolver.query(
                documentUri,
                arrayOf(DocumentsContract.Document.COLUMN_LAST_MODIFIED),
                null,
                null,
                null,
            )?.use { cursor ->
                if (cursor.moveToFirst() && !cursor.isNull(0)) {
                    normalizeTimestamp(cursor.getLong(0), now)
                } else {
                    0L
                }
            } ?: 0L
        }.getOrDefault(0L)
    }

    private fun readPosixStatTimes(
        pfd: ParcelFileDescriptor,
        now: Long,
    ): Pair<Long, Long> {
        return runCatching {
            val stat = Os.fstat(pfd.fileDescriptor)
            val mtimeRaw = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O_MR1) {
                stat.st_mtim.tv_sec * 1000L + stat.st_mtim.tv_nsec / 1_000_000L
            } else {
                stat.st_mtime * 1000L
            }
            val ctimeRaw = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O_MR1) {
                stat.st_ctim.tv_sec * 1000L + stat.st_ctim.tv_nsec / 1_000_000L
            } else {
                stat.st_ctime * 1000L
            }
            normalizeTimestamp(mtimeRaw, now) to normalizeTimestamp(ctimeRaw, now)
        }.getOrDefault(0L to 0L)
    }

    private fun queryMediaStoreTimestampsIfAllowed(
        context: Context,
        resolver: ContentResolver,
        documentUri: Uri,
        now: Long,
    ): Pair<Long, Long> {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.Q) return 0L to 0L
        return runCatching {
            val mediaUri = MediaStore.getMediaUri(context, documentUri) ?: return@runCatching 0L to 0L
            resolver.query(
                mediaUri,
                arrayOf(
                    MediaStore.MediaColumns.DATE_MODIFIED,
                    MediaStore.MediaColumns.DATE_ADDED,
                ),
                null,
                null,
                null,
            )?.use { cursor ->
                if (!cursor.moveToFirst()) return@use 0L to 0L
                val modRaw = if (!cursor.isNull(0)) cursor.getLong(0) else 0L
                val addRaw = if (!cursor.isNull(1)) cursor.getLong(1) else 0L
                normalizeTimestamp(modRaw, now) to normalizeTimestamp(addRaw, now)
            } ?: (0L to 0L)
        }.getOrDefault(0L to 0L)
    }

    private fun readEmbeddedContainerTimestamp(
        pfd: ParcelFileDescriptor,
        fileName: String,
        now: Long,
    ): Long {
        return runCatching {
            FileInputStream(pfd.fileDescriptor).use { fis ->
                val channel = fis.channel
                channel.position(0L)
                val header = ByteArray(12)
                if (readFully(channel, header, 12) < 8) return@use 0L

                val ext = fileName.substringAfterLast('.', "").lowercase(Locale.US)
                when {
                    header[0] == 'I'.code.toByte() &&
                        header[1] == 'D'.code.toByte() &&
                        header[2] == '3'.code.toByte() -> {
                        parseId3v2Timestamp(channel, header, now)
                    }
                    header[4] == 'f'.code.toByte() &&
                        header[5] == 't'.code.toByte() &&
                        header[6] == 'y'.code.toByte() &&
                        header[7] == 'p'.code.toByte() -> {
                        parseMp4MvhdTimestamp(channel, now)
                    }
                    (header[0] == 'O'.code.toByte() &&
                        header[1] == 'g'.code.toByte() &&
                        header[2] == 'g'.code.toByte() &&
                        header[3] == 'S'.code.toByte()) ||
                        (header[0] == 'f'.code.toByte() &&
                            header[1] == 'L'.code.toByte() &&
                            header[2] == 'a'.code.toByte() &&
                            header[3] == 'C'.code.toByte()) ||
                        ext in setOf("ogg", "opus", "flac") -> {
                        parseVorbisOrFlacTaggingTime(channel, now)
                    }
                    else -> 0L
                }
            }
        }.getOrDefault(0L)
    }

    private fun parseId3v2Timestamp(
        channel: FileChannel,
        header: ByteArray,
        now: Long,
    ): Long {
        val majorVersion = header[3].toInt() and 0xFF
        if (majorVersion !in 3..4) return 0L
        val flags = header[5].toInt() and 0xFF
        val tagSize = ((header[6].toInt() and 0x7F) shl 21) or
            ((header[7].toInt() and 0x7F) shl 14) or
            ((header[8].toInt() and 0x7F) shl 7) or
            (header[9].toInt() and 0x7F)
        if (tagSize <= 10) return 0L

        var pos = 10L
        // Skip ID3v2 extended header if present (bit 6)
        if ((flags and 0x40) != 0) {
            channel.position(pos)
            val extBuf = ByteArray(4)
            if (readFully(channel, extBuf, 4) == 4) {
                val extSize = if (majorVersion == 4) {
                    readSyncSafeInt(extBuf, 0)
                } else {
                    ByteBuffer.wrap(extBuf).order(ByteOrder.BIG_ENDIAN).int
                }
                if (extSize in 4..65_536) {
                    pos += if (majorVersion == 4) extSize.toLong() else (extSize + 4).toLong()
                }
            }
        }

        val tagEnd = minOf(10L + tagSize.toLong(), 10L + MAX_ID3_SCAN_BYTES.toLong())
        val frameHeader = ByteArray(10)
        var bestTimestamp = 0L
        var framesRead = 0

        while (pos + 10L <= tagEnd && framesRead < 128) {
            framesRead++
            channel.position(pos)
            if (readFully(channel, frameHeader, 10) < 10) break
            if (frameHeader[0] == 0.toByte()) break

            val frameId = String(frameHeader, 0, 4, Charsets.US_ASCII)
            val frameSize = if (majorVersion == 4) {
                readSyncSafeInt(frameHeader, 4)
            } else {
                ByteBuffer.wrap(frameHeader, 4, 4).order(ByteOrder.BIG_ENDIAN).int
            }
            if (frameSize <= 0 || pos + 10L + frameSize > 10L + tagSize.toLong()) break

            if (frameId == "TDTG" || frameId == "TDEN") {
                val readLen = minOf(frameSize, MAX_TEXT_TAG_BYTES)
                val payload = ByteArray(readLen)
                if (readFully(channel, payload, readLen) == readLen) {
                    val decoded = decodeId3Text(payload)
                    val parsed = parseIsoTimestampMs(decoded, now)
                    if (parsed > bestTimestamp) {
                        bestTimestamp = parsed
                    }
                }
            }
            pos += 10L + frameSize.toLong()
        }
        return bestTimestamp
    }

    private fun parseMp4MvhdTimestamp(
        channel: FileChannel,
        now: Long,
    ): Long {
        val fileSize = runCatching { channel.size() }.getOrDefault(0L)
        if (fileSize <= 16L) return 0L

        var pos = 0L
        var boxCount = 0
        while (pos + 8L <= fileSize && boxCount < 128) {
            boxCount++
            val box = readMp4BoxHeader(channel, pos, fileSize) ?: break
            if (box.type == "moov") {
                return findMvhdInMoov(channel, box.payloadOffset, box.endOffset, now)
            }
            pos = box.endOffset
        }
        return 0L
    }

    private fun findMvhdInMoov(
        channel: FileChannel,
        moovStart: Long,
        moovEnd: Long,
        now: Long,
    ): Long {
        var pos = moovStart
        var boxCount = 0
        while (pos + 8L <= moovEnd && boxCount < 128) {
            boxCount++
            val box = readMp4BoxHeader(channel, pos, moovEnd) ?: break
            if (box.type == "mvhd") {
                val payloadLen = (box.endOffset - box.payloadOffset).toInt().coerceAtMost(32)
                if (payloadLen >= 16) {
                    channel.position(box.payloadOffset)
                    val buf = ByteArray(payloadLen)
                    if (readFully(channel, buf, payloadLen) == payloadLen) {
                        val bb = ByteBuffer.wrap(buf).order(ByteOrder.BIG_ENDIAN)
                        val version = bb.get().toInt() and 0xFF
                        bb.position(4)
                        val creationSec: Long
                        val modSec: Long
                        if (version == 0 && payloadLen >= 12) {
                            creationSec = bb.int.toLong() and 0xFFFFFFFFL
                            modSec = bb.int.toLong() and 0xFFFFFFFFL
                        } else if (version == 1 && payloadLen >= 20) {
                            creationSec = bb.long
                            modSec = bb.long
                        } else {
                            return 0L
                        }
                        val creationMs = if (creationSec > MP4_EPOCH_OFFSET_SECONDS) {
                            normalizeTimestamp((creationSec - MP4_EPOCH_OFFSET_SECONDS) * 1000L, now)
                        } else {
                            0L
                        }
                        val modMs = if (modSec > MP4_EPOCH_OFFSET_SECONDS) {
                            normalizeTimestamp((modSec - MP4_EPOCH_OFFSET_SECONDS) * 1000L, now)
                        } else {
                            0L
                        }
                        return max(creationMs, modMs)
                    }
                }
                return 0L
            }
            pos = box.endOffset
        }
        return 0L
    }

    private data class Mp4Box(
        val type: String,
        val payloadOffset: Long,
        val endOffset: Long,
    )

    private fun readMp4BoxHeader(
        channel: FileChannel,
        offset: Long,
        limit: Long,
    ): Mp4Box? {
        channel.position(offset)
        val header = ByteArray(8)
        if (readFully(channel, header, 8) < 8) return null
        val bb = ByteBuffer.wrap(header).order(ByteOrder.BIG_ENDIAN)
        val size32 = bb.int.toLong() and 0xFFFFFFFFL
        val type = String(header, 4, 4, Charsets.US_ASCII)

        return when (size32) {
            0L -> Mp4Box(type, offset + 8L, limit)
            1L -> {
                if (offset + 16L > limit) return null
                val ext = ByteArray(8)
                if (readFully(channel, ext, 8) < 8) return null
                val size64 = ByteBuffer.wrap(ext).order(ByteOrder.BIG_ENDIAN).long
                if (size64 < 16L) return null
                Mp4Box(type, offset + 16L, minOf(offset + size64, limit))
            }
            else -> {
                if (size32 < 8L) return null
                Mp4Box(type, offset + 8L, minOf(offset + size32, limit))
            }
        }
    }

    private fun parseVorbisOrFlacTaggingTime(
        channel: FileChannel,
        now: Long,
    ): Long {
        channel.position(0L)
        val buffer = ByteArray(32_768)
        val bytesRead = readFully(channel, buffer, buffer.size)
        if (bytesRead <= 16) return 0L
        val ascii = String(buffer, 0, bytesRead, Charsets.ISO_8859_1)
        val regex = Regex(
            pattern = """(?:TAGGING_TIME|ENCODING_TIME|TDTG|TDEN)=([0-9]{4}-[0-9]{2}-[0-9]{2}(?:[T ][0-9]{2}:[0-9]{2}:[0-9]{2}(?:\.[0-9]+)?(?:Z|[+-][0-9]{2}:?[0-9]{2})?)?)""",
            options = setOf(RegexOption.IGNORE_CASE),
        )
        var best = 0L
        regex.findAll(ascii).forEach { match ->
            val ts = parseIsoTimestampMs(match.groupValues[1], now)
            if (ts > best) best = ts
        }
        return best
    }

    private fun readFully(channel: FileChannel, dst: ByteArray, targetLen: Int): Int {
        val bb = ByteBuffer.wrap(dst, 0, targetLen)
        while (bb.hasRemaining()) {
            val n = channel.read(bb)
            if (n <= 0) break
        }
        return bb.position()
    }

    private fun readSyncSafeInt(bytes: ByteArray, offset: Int): Int {
        return ((bytes[offset].toInt() and 0x7F) shl 21) or
            ((bytes[offset + 1].toInt() and 0x7F) shl 14) or
            ((bytes[offset + 2].toInt() and 0x7F) shl 7) or
            (bytes[offset + 3].toInt() and 0x7F)
    }

    private fun decodeId3Text(payload: ByteArray): String {
        if (payload.size <= 1) return ""
        val encoding = payload[0].toInt() and 0xFF
        val charset: Charset = when (encoding) {
            0 -> Charsets.ISO_8859_1
            1 -> Charsets.UTF_16
            2 -> Charsets.UTF_16BE
            3 -> Charsets.UTF_8
            else -> Charsets.UTF_8
        }
        return runCatching {
            String(payload, 1, payload.size - 1, charset)
                .trim('\u0000', ' ', '\r', '\n', '\t')
        }.getOrDefault("")
    }

    private fun parseIsoTimestampMs(raw: String, now: Long): Long {
        val clean = raw.trim()
        if (clean.length < 10) return 0L
        val normalized = clean
            .replace(' ', 'T')
            .let { str ->
                // Trim fractional seconds like .123 before timezone
                str.replace(Regex("""\.[0-9]+"""), "")
            }

        val patterns = listOf(
            "yyyy-MM-dd'T'HH:mm:ssXXX" to false,
            "yyyy-MM-dd'T'HH:mm:ss'Z'" to true,
            "yyyy-MM-dd'T'HH:mm:ss" to true,
            "yyyy-MM-dd'T'HH:mm" to true,
            "yyyy-MM-dd" to true,
        )
        for ((pattern, forceUtc) in patterns) {
            val parsed = runCatching {
                val sdf = SimpleDateFormat(pattern, Locale.US)
                if (forceUtc) {
                    sdf.timeZone = TimeZone.getTimeZone("UTC")
                }
                sdf.isLenient = false
                sdf.parse(normalized)?.time ?: 0L
            }.getOrDefault(0L)
            val valid = normalizeTimestamp(parsed, now)
            if (valid > 0L) return valid
        }
        return 0L
    }

    fun normalizeTimestamp(raw: Long, now: Long = System.currentTimeMillis()): Long {
        if (raw <= 0L) return 0L
        val ms = if (raw < SECONDS_THRESHOLD) raw * 1000L else raw
        if (ms < YEAR_2000_MS) return 0L
        if (ms > now + FUTURE_TOLERANCE_MS) return 0L
        return ms
    }
}
