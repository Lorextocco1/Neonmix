package com.example.data.local

import android.content.ContentValues
import android.content.Context
import android.net.Uri
import android.os.Build
import android.os.Environment
import android.provider.MediaStore
import android.provider.OpenableColumns
import com.example.logging.NeonWeatherLog
import java.io.File
import java.text.Normalizer

data class SavedUriIcon(
    val file: File,
    val baseName: String,
)

class LocalChannelIconStore(context: Context) {

    private val appContext = context.applicationContext

    private val iconsDir = File(appContext.filesDir, ICONS_DIR_NAME).apply {
        if (!exists()) mkdirs()
    }

    private val legacyIconsDir = File(appContext.filesDir, LEGACY_ICONS_DIR_NAME)

    fun saveChannelIcon(
        channelName: String,
        artistDisplayName: String,
        bytes: ByteArray,
        mimeType: String?,
        exportToPublicFolder: Boolean = true,
    ): File {
        if (!iconsDir.exists()) iconsDir.mkdirs()

        // Prefer exact artist/YouTuber name when available so filenames match playlists 1-to-1
        val preferredBaseName = sanitizeFileName(
            artistDisplayName.ifBlank { channelName }.ifBlank { "channel" },
        )
        val ext = when {
            mimeType?.contains("png", ignoreCase = true) == true || isPng(bytes) -> "png"
            mimeType?.contains("webp", ignoreCase = true) == true || isWebp(bytes) -> "webp"
            else -> "jpg"
        }
        val resolvedMime = when (ext) {
            "png" -> "image/png"
            "webp" -> "image/webp"
            else -> "image/jpeg"
        }

        // Remove any previous icon matching this channel or artist key across both dirs
        val channelKey = normalizeMatchKey(preferredBaseName)
        val artistKey = normalizeMatchKey(stripArtistNoise(artistDisplayName))
        listOf(iconsDir, legacyIconsDir).forEach { dir ->
            if (dir.exists()) {
                dir.listFiles()?.forEach { existing ->
                    val existingKey = normalizeMatchKey(stripArtistNoise(existing.nameWithoutExtension))
                    if (existing.isFile && (existingKey == channelKey || existingKey == artistKey)) {
                        existing.delete()
                    }
                }
            }
        }

        val fileName = "$preferredBaseName.$ext"
        val targetFile = File(iconsDir, fileName)
        targetFile.writeBytes(bytes)

        if (exportToPublicFolder) {
            mirrorToDedicatedDownloadsFolder(
                fileName = fileName,
                mimeType = resolvedMime,
                bytes = bytes,
            )
        }

        return targetFile
    }

    private fun mirrorToDedicatedDownloadsFolder(
        fileName: String,
        mimeType: String,
        bytes: ByteArray,
    ) {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.Q) return
        runCatching {
            val resolver = appContext.contentResolver
            val relativePath = PUBLIC_DOWNLOADS_SUBDIR
            runCatching {
                resolver.delete(
                    MediaStore.Downloads.EXTERNAL_CONTENT_URI,
                    "${MediaStore.MediaColumns.RELATIVE_PATH}=? AND ${MediaStore.MediaColumns.DISPLAY_NAME}=?",
                    arrayOf(relativePath, fileName),
                )
            }
            val values = ContentValues().apply {
                put(MediaStore.MediaColumns.DISPLAY_NAME, fileName)
                put(MediaStore.MediaColumns.MIME_TYPE, mimeType)
                put(MediaStore.MediaColumns.RELATIVE_PATH, relativePath)
                put(MediaStore.MediaColumns.IS_PENDING, 1)
            }
            val uri = resolver.insert(MediaStore.Downloads.EXTERNAL_CONTENT_URI, values) ?: return
            resolver.openOutputStream(uri)?.use { out ->
                out.write(bytes)
            }
            values.clear()
            values.put(MediaStore.MediaColumns.IS_PENDING, 0)
            resolver.update(uri, values, null, null)
        }.onFailure { error ->
            NeonWeatherLog.log("BROWSER", "PUBLIC_EXPORT_SKIP", "file=$fileName", error = error)
        }
    }

    fun readDisplayName(context: Context, uri: Uri): String? {
        return runCatching {
            context.contentResolver.query(
                uri,
                arrayOf(OpenableColumns.DISPLAY_NAME),
                null,
                null,
                null,
            )?.use { cursor ->
                if (cursor.moveToFirst()) {
                    val idx = cursor.getColumnIndex(OpenableColumns.DISPLAY_NAME)
                    if (idx >= 0) cursor.getString(idx) else null
                } else {
                    null
                }
            }
        }.getOrNull() ?: uri.lastPathSegment
    }

    fun readImageBytes(context: Context, uri: Uri, maxBytes: Int = 8 * 1024 * 1024): Pair<ByteArray, String?>? {
        return runCatching {
            val mime = context.contentResolver.getType(uri)
            val bytes = context.contentResolver.openInputStream(uri)?.use { input ->
                val raw = input.readBytes()
                if (raw.isEmpty() || raw.size > maxBytes) null else raw
            } ?: return null
            bytes to mime
        }.getOrNull()
    }

    fun saveIconFromUri(
        context: Context,
        uri: Uri,
        overrideChannelOrArtistName: String? = null,
    ): SavedUriIcon? {
        val (bytes, mime) = readImageBytes(context, uri) ?: return null
        val displayName = readDisplayName(context, uri)
            ?.substringBeforeLast('.')
            ?.trim()
            .orEmpty()
        val finalName = overrideChannelOrArtistName?.trim()?.takeIf { it.isNotBlank() }
            ?: displayName.ifBlank { "channel_${System.currentTimeMillis()}" }
        val file = saveChannelIcon(
            channelName = finalName,
            artistDisplayName = finalName,
            bytes = bytes,
            mimeType = mime,
            exportToPublicFolder = true,
        )
        return SavedUriIcon(file = file, baseName = finalName)
    }

    fun buildIconIndex(): Map<String, String> {
        val allFiles = buildList {
            if (iconsDir.exists()) {
                addAll(iconsDir.listFiles()?.filter { it.isFile && it.length() > 0L }.orEmpty())
            }
            if (legacyIconsDir.exists()) {
                addAll(legacyIconsDir.listFiles()?.filter { it.isFile && it.length() > 0L }.orEmpty())
            }
        }
        if (allFiles.isEmpty()) return emptyMap()

        val index = LinkedHashMap<String, String>()
        for (file in allFiles) {
            val baseName = file.nameWithoutExtension
            val rawKey = normalizeMatchKey(baseName)
            val cleanKey = normalizeMatchKey(stripArtistNoise(baseName))
            if (rawKey.isNotEmpty() && !index.containsKey(rawKey)) {
                index[rawKey] = file.absolutePath
            }
            if (cleanKey.isNotEmpty() && !index.containsKey(cleanKey)) {
                index[cleanKey] = file.absolutePath
            }
        }
        return index
    }

    fun findMatchingIconPath(
        artistName: String,
        artistKey: String,
        index: Map<String, String> = buildIconIndex(),
    ): String? {
        if (index.isEmpty()) return null
        val directKey = normalizeMatchKey(artistName)
        val strippedKey = normalizeMatchKey(stripArtistNoise(artistName))
        val fallbackKey = normalizeMatchKey(artistKey)

        return index[directKey]
            ?: index[strippedKey]
            ?: index[fallbackKey]
            ?: index.entries.firstOrNull { (iconKey, _) ->
                (strippedKey.length >= 3 && (iconKey == strippedKey || iconKey.contains(strippedKey) || strippedKey.contains(iconKey)))
            }?.value
    }

    fun clearAll() {
        listOf(iconsDir, legacyIconsDir).forEach { dir ->
            if (dir.exists()) {
                dir.listFiles()?.forEach { it.delete() }
            }
        }
    }

    private fun isPng(bytes: ByteArray): Boolean {
        return bytes.size >= 4 &&
            bytes[0] == 0x89.toByte() &&
            bytes[1] == 0x50.toByte() &&
            bytes[2] == 0x4E.toByte() &&
            bytes[3] == 0x47.toByte()
    }

    private fun isWebp(bytes: ByteArray): Boolean {
        return bytes.size >= 12 &&
            bytes[0] == 0x52.toByte() &&
            bytes[1] == 0x49.toByte() &&
            bytes[2] == 0x46.toByte() &&
            bytes[3] == 0x46.toByte() &&
            bytes[8] == 0x57.toByte() &&
            bytes[9] == 0x45.toByte() &&
            bytes[10] == 0x42.toByte() &&
            bytes[11] == 0x50.toByte()
    }

    companion object {
        private const val ICONS_DIR_NAME = "NeonMix_Icons"
        private const val LEGACY_ICONS_DIR_NAME = "newpipe_icons"
        val PUBLIC_DOWNLOADS_SUBDIR = "${Environment.DIRECTORY_DOWNLOADS}/NeonMix/Canali/"
        const val DEDICATED_FOLDER_DISPLAY = "Download/NeonMix/Canali"

        fun sanitizeFileName(raw: String): String {
            val cleaned = raw
                .replace(Regex("[\\\\/:*?\"<>|\\p{Cntrl}]"), "_")
                .replace(Regex("\\s+"), " ")
                .trim()
            return cleaned.take(80).ifBlank { "channel" }
        }

        fun stripArtistNoise(input: String): String {
            return input
                .replace(Regex("\\s*-\\s*Topic$", RegexOption.IGNORE_CASE), "")
                .replace(Regex("VEVO$", RegexOption.IGNORE_CASE), "")
                .replace(Regex("\\((official|music|channel)[^)]*\\)", RegexOption.IGNORE_CASE), "")
                .replace(Regex("\\[(official|music|channel)[^]]*]", RegexOption.IGNORE_CASE), "")
                .trim()
        }

        fun normalizeMatchKey(input: String): String {
            val noAccents = Normalizer.normalize(input, Normalizer.Form.NFD)
                .replace(Regex("\\p{InCombiningDiacriticalMarks}+"), "")
            return noAccents.lowercase().replace(Regex("[^a-z0-9]"), "")
        }
    }
}
