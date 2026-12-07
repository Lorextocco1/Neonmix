package com.example.data.scanner

import android.content.ContentResolver
import android.content.Context
import android.content.Intent
import android.media.MediaMetadataRetriever
import android.net.Uri
import android.provider.DocumentsContract
import com.example.R
import com.example.data.local.FolderEntity
import com.example.data.local.SongEntity
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.withContext
import java.io.File
import java.security.MessageDigest

data class ScanProgress(
    val scannedFolders: Int = 0,
    val foundTracks: Int = 0,
    val currentFolderName: String = "",
)

data class ScanResult(
    val folder: FolderEntity,
    val songs: List<SongEntity>,
)

class FolderScanner(private val context: Context) {

    private data class FolderNode(
        val documentId: String,
        val folderName: String,
        val relativePath: String,
        val depth: Int,
    )

    suspend fun scanFolderRecursively(
        treeUri: Uri,
        onProgress: (ScanProgress) -> Unit,
    ): ScanResult = withContext(Dispatchers.IO) {
        val resolver = context.contentResolver
        runCatching {
            resolver.takePersistableUriPermission(
                treeUri,
                Intent.FLAG_GRANT_READ_URI_PERMISSION,
            )
        }

        val rootDocId = DocumentsContract.getTreeDocumentId(treeUri)
        val rootDisplayName = resolveDocumentDisplayName(resolver, treeUri, rootDocId)
            ?: treeUri.lastPathSegment?.substringAfterLast(':')?.substringAfterLast('/')
            ?: "Musica"

        val unknownArtist = context.getString(R.string.unknown_artist)
        val artworkDir = File(context.cacheDir, "artwork").apply { mkdirs() }

        val queue = ArrayDeque<FolderNode>()
        queue.add(
            FolderNode(
                documentId = rootDocId,
                folderName = rootDisplayName,
                relativePath = "",
                depth = 0,
            ),
        )

        val visitedDocIds = HashSet<String>()
        val discoveredSongs = mutableListOf<SongEntity>()
        var scannedFolders = 0
        var subfolderCount = 0

        val projection = arrayOf(
            DocumentsContract.Document.COLUMN_DOCUMENT_ID,
            DocumentsContract.Document.COLUMN_DISPLAY_NAME,
            DocumentsContract.Document.COLUMN_MIME_TYPE,
            DocumentsContract.Document.COLUMN_SIZE,
            DocumentsContract.Document.COLUMN_LAST_MODIFIED,
        )

        while (queue.isNotEmpty()) {
            coroutineContext.ensureActive()
            val node = queue.removeFirst()
            if (!visitedDocIds.add(node.documentId)) continue

            scannedFolders++
            onProgress(
                ScanProgress(
                    scannedFolders = scannedFolders,
                    foundTracks = discoveredSongs.size,
                    currentFolderName = node.folderName,
                ),
            )

            val childrenUri = DocumentsContract.buildChildDocumentsUriUsingTree(
                treeUri,
                node.documentId,
            )

            runCatching {
                resolver.query(childrenUri, projection, null, null, null)?.use { cursor ->
                    val idIdx = cursor.getColumnIndex(DocumentsContract.Document.COLUMN_DOCUMENT_ID)
                    val nameIdx = cursor.getColumnIndex(DocumentsContract.Document.COLUMN_DISPLAY_NAME)
                    val mimeIdx = cursor.getColumnIndex(DocumentsContract.Document.COLUMN_MIME_TYPE)
                    val sizeIdx = cursor.getColumnIndex(DocumentsContract.Document.COLUMN_SIZE)
                    val modifiedIdx = cursor.getColumnIndex(DocumentsContract.Document.COLUMN_LAST_MODIFIED)

                    while (cursor.moveToNext()) {
                        coroutineContext.ensureActive()
                        val docId = if (idIdx >= 0) cursor.getString(idIdx) else continue
                        val displayName = (if (nameIdx >= 0) cursor.getString(nameIdx) else null)
                            ?.takeIf { it.isNotBlank() } ?: continue
                        val mimeType = (if (mimeIdx >= 0) cursor.getString(mimeIdx) else null).orEmpty()
                        val sizeBytes = if (sizeIdx >= 0 && !cursor.isNull(sizeIdx)) {
                            cursor.getLong(sizeIdx)
                        } else {
                            0L
                        }
                        val lastModified = if (modifiedIdx >= 0 && !cursor.isNull(modifiedIdx)) {
                            cursor.getLong(modifiedIdx)
                        } else {
                            0L
                        }

                        if (displayName.startsWith(".")) continue

                        if (mimeType == DocumentsContract.Document.MIME_TYPE_DIR) {
                            if (node.depth < MAX_SCAN_DEPTH && !visitedDocIds.contains(docId)) {
                                subfolderCount++
                                val childRelPath = if (node.relativePath.isEmpty()) {
                                    displayName
                                } else {
                                    "${node.relativePath}/$displayName"
                                }
                                queue.add(
                                    FolderNode(
                                        documentId = docId,
                                        folderName = displayName,
                                        relativePath = childRelPath,
                                        depth = node.depth + 1,
                                    ),
                                )
                            }
                        } else if (isAudioFile(displayName, mimeType)) {
                            val docUri = DocumentsContract.buildDocumentUriUsingTree(treeUri, docId)
                            val detectedDownloadMs = AudioTimestampExtractor.extractDownloadTimestamp(
                                context = context,
                                resolver = resolver,
                                documentUri = docUri,
                                cursorLastModified = lastModified,
                                fileName = displayName,
                            )
                            val song = extractSongMetadata(
                                resolver = resolver,
                                treeUri = treeUri,
                                documentUri = docUri,
                                fileName = displayName,
                                mimeType = mimeType,
                                sizeBytes = sizeBytes,
                                fileModifiedAt = detectedDownloadMs,
                                relativePath = node.relativePath,
                                parentFolderName = node.folderName,
                                unknownArtist = unknownArtist,
                                artworkDir = artworkDir,
                            )
                            discoveredSongs.add(song)
                            if (discoveredSongs.size % 5 == 0) {
                                onProgress(
                                    ScanProgress(
                                        scannedFolders = scannedFolders,
                                        foundTracks = discoveredSongs.size,
                                        currentFolderName = node.folderName,
                                    ),
                                )
                            }
                        }
                    }
                }
            }
        }

        val now = System.currentTimeMillis()
        val folderEntity = FolderEntity(
            treeUri = treeUri.toString(),
            displayName = rootDisplayName,
            trackCount = discoveredSongs.size,
            subfolderCount = subfolderCount,
            lastScannedAt = now,
        )

        ScanResult(
            folder = folderEntity,
            songs = discoveredSongs.sortedWith(
                compareBy<SongEntity>(
                    { it.relativePath.lowercase() },
                    { it.title.lowercase() },
                ),
            ),
        )
    }

    suspend fun syncFolderIncrementally(
        treeUri: Uri,
        existingSongsByUri: Map<String, SongEntity>,
    ): ScanResult? = withContext(Dispatchers.IO) {
        val resolver = context.contentResolver
        val rootDocId = runCatching { DocumentsContract.getTreeDocumentId(treeUri) }.getOrNull()
            ?: return@withContext null
        val rootDisplayName = resolveDocumentDisplayName(resolver, treeUri, rootDocId)
            ?: return@withContext null

        val unknownArtist = context.getString(R.string.unknown_artist)
        val artworkDir = File(context.cacheDir, "artwork").apply { mkdirs() }

        val queue = ArrayDeque<FolderNode>()
        queue.add(
            FolderNode(
                documentId = rootDocId,
                folderName = rootDisplayName,
                relativePath = "",
                depth = 0,
            ),
        )

        val visitedDocIds = HashSet<String>()
        val syncedSongs = mutableListOf<SongEntity>()
        var subfolderCount = 0

        val projection = arrayOf(
            DocumentsContract.Document.COLUMN_DOCUMENT_ID,
            DocumentsContract.Document.COLUMN_DISPLAY_NAME,
            DocumentsContract.Document.COLUMN_MIME_TYPE,
            DocumentsContract.Document.COLUMN_SIZE,
            DocumentsContract.Document.COLUMN_LAST_MODIFIED,
        )

        while (queue.isNotEmpty()) {
            coroutineContext.ensureActive()
            val node = queue.removeFirst()
            if (!visitedDocIds.add(node.documentId)) continue

            val childrenUri = DocumentsContract.buildChildDocumentsUriUsingTree(
                treeUri,
                node.documentId,
            )

            runCatching {
                resolver.query(childrenUri, projection, null, null, null)?.use { cursor ->
                    val idIdx = cursor.getColumnIndex(DocumentsContract.Document.COLUMN_DOCUMENT_ID)
                    val nameIdx = cursor.getColumnIndex(DocumentsContract.Document.COLUMN_DISPLAY_NAME)
                    val mimeIdx = cursor.getColumnIndex(DocumentsContract.Document.COLUMN_MIME_TYPE)
                    val sizeIdx = cursor.getColumnIndex(DocumentsContract.Document.COLUMN_SIZE)
                    val modifiedIdx = cursor.getColumnIndex(DocumentsContract.Document.COLUMN_LAST_MODIFIED)

                    while (cursor.moveToNext()) {
                        coroutineContext.ensureActive()
                        val docId = if (idIdx >= 0) cursor.getString(idIdx) else continue
                        val displayName = (if (nameIdx >= 0) cursor.getString(nameIdx) else null)
                            ?.takeIf { it.isNotBlank() } ?: continue
                        val mimeType = (if (mimeIdx >= 0) cursor.getString(mimeIdx) else null).orEmpty()
                        val sizeBytes = if (sizeIdx >= 0 && !cursor.isNull(sizeIdx)) {
                            cursor.getLong(sizeIdx)
                        } else {
                            0L
                        }
                        val lastModified = if (modifiedIdx >= 0 && !cursor.isNull(modifiedIdx)) {
                            cursor.getLong(modifiedIdx)
                        } else {
                            0L
                        }

                        if (displayName.startsWith(".")) continue

                        if (mimeType == DocumentsContract.Document.MIME_TYPE_DIR) {
                            if (node.depth < MAX_SCAN_DEPTH && !visitedDocIds.contains(docId)) {
                                subfolderCount++
                                val childRelPath = if (node.relativePath.isEmpty()) {
                                    displayName
                                } else {
                                    "${node.relativePath}/$displayName"
                                }
                                queue.add(
                                    FolderNode(
                                        documentId = docId,
                                        folderName = displayName,
                                        relativePath = childRelPath,
                                        depth = node.depth + 1,
                                    ),
                                )
                            }
                        } else if (isAudioFile(displayName, mimeType)) {
                            val docUri = DocumentsContract.buildDocumentUriUsingTree(treeUri, docId)
                            val detectedDownloadMs = AudioTimestampExtractor.extractDownloadTimestamp(
                                context = context,
                                resolver = resolver,
                                documentUri = docUri,
                                cursorLastModified = lastModified,
                                fileName = displayName,
                            )
                            val existing = existingSongsByUri[docUri.toString()]
                            val song = if (existing != null && existing.sizeBytes == sizeBytes) {
                                val resolvedModifiedAt = when {
                                    detectedDownloadMs > 0L -> detectedDownloadMs
                                    existing.fileModifiedAt != existing.addedAt -> existing.fileModifiedAt
                                    else -> 0L
                                }
                                existing.copy(
                                    fileModifiedAt = resolvedModifiedAt,
                                    relativePath = node.relativePath,
                                    parentFolderName = node.folderName,
                                )
                            } else {
                                extractSongMetadata(
                                    resolver = resolver,
                                    treeUri = treeUri,
                                    documentUri = docUri,
                                    fileName = displayName,
                                    mimeType = mimeType,
                                    sizeBytes = sizeBytes,
                                    fileModifiedAt = detectedDownloadMs,
                                    relativePath = node.relativePath,
                                    parentFolderName = node.folderName,
                                    unknownArtist = unknownArtist,
                                    artworkDir = artworkDir,
                                )
                            }
                            syncedSongs.add(song)
                        }
                    }
                }
            }
        }

        val now = System.currentTimeMillis()
        ScanResult(
            folder = FolderEntity(
                treeUri = treeUri.toString(),
                displayName = rootDisplayName,
                trackCount = syncedSongs.size,
                subfolderCount = subfolderCount,
                lastScannedAt = now,
            ),
            songs = syncedSongs.sortedWith(
                compareBy<SongEntity>(
                    { it.relativePath.lowercase() },
                    { it.title.lowercase() },
                ),
            ),
        )
    }

    private fun resolveDocumentDisplayName(
        resolver: ContentResolver,
        treeUri: Uri,
        documentId: String,
    ): String? {
        val docUri = DocumentsContract.buildDocumentUriUsingTree(treeUri, documentId)
        return runCatching {
            resolver.query(
                docUri,
                arrayOf(DocumentsContract.Document.COLUMN_DISPLAY_NAME),
                null,
                null,
                null,
            )?.use { cursor ->
                if (cursor.moveToFirst()) cursor.getString(0) else null
            }
        }.getOrNull()
    }

    private fun isAudioFile(fileName: String, mimeType: String): Boolean {
        if (mimeType.startsWith("audio/", ignoreCase = true)) return true
        if (mimeType.equals("application/ogg", ignoreCase = true)) return true
        val ext = fileName.substringAfterLast('.', "").lowercase()
        return ext in AUDIO_EXTENSIONS
    }

    private fun extractSongMetadata(
        resolver: ContentResolver,
        treeUri: Uri,
        documentUri: Uri,
        fileName: String,
        mimeType: String,
        sizeBytes: Long,
        fileModifiedAt: Long,
        relativePath: String,
        parentFolderName: String,
        unknownArtist: String,
        artworkDir: File,
    ): SongEntity {
        val fallbackTitle = fileName.substringBeforeLast('.').ifBlank { fileName }
        var title = fallbackTitle
        var artist = unknownArtist
        var album = parentFolderName
        var durationMs = 0L
        var artworkPath: String? = null

        val retriever = MediaMetadataRetriever()
        try {
            retriever.setDataSource(context, documentUri)
            val metaTitle = retriever.extractMetadata(MediaMetadataRetriever.METADATA_KEY_TITLE)
                ?.trim()
                ?.takeIf { it.isNotEmpty() }
            val metaArtist = (
                retriever.extractMetadata(MediaMetadataRetriever.METADATA_KEY_ARTIST)
                    ?: retriever.extractMetadata(MediaMetadataRetriever.METADATA_KEY_ALBUMARTIST)
                    ?: retriever.extractMetadata(MediaMetadataRetriever.METADATA_KEY_AUTHOR)
                )
                ?.trim()
                ?.takeIf { it.isNotEmpty() }
            val metaAlbum = retriever.extractMetadata(MediaMetadataRetriever.METADATA_KEY_ALBUM)
                ?.trim()
                ?.takeIf { it.isNotEmpty() }
            val metaDuration = retriever.extractMetadata(MediaMetadataRetriever.METADATA_KEY_DURATION)
                ?.toLongOrNull()

            if (metaTitle != null) title = metaTitle
            if (metaArtist != null) artist = metaArtist
            if (metaAlbum != null) album = metaAlbum
            if (metaDuration != null && metaDuration > 0L) durationMs = metaDuration

            val artBytes = retriever.embeddedPicture
            if (artBytes != null && artBytes.isNotEmpty()) {
                val artKey = sha256Short("${album}_${artist}_${artBytes.size}")
                val artFile = File(artworkDir, "$artKey.jpg")
                if (!artFile.exists()) {
                    runCatching { artFile.writeBytes(artBytes) }
                }
                if (artFile.exists()) {
                    artworkPath = artFile.absolutePath
                }
            }
        } catch (_: Exception) {
            // Keep clean filename/folder fallbacks if metadata extraction fails
        } finally {
            runCatching { retriever.release() }
        }

        val resolvedMime = mimeType.ifBlank {
            resolver.getType(documentUri) ?: "audio/*"
        }
        val now = System.currentTimeMillis()

        return SongEntity(
            documentUri = documentUri.toString(),
            folderTreeUri = treeUri.toString(),
            title = title,
            artist = artist,
            album = album,
            durationMs = durationMs,
            relativePath = relativePath,
            parentFolderName = parentFolderName,
            mimeType = resolvedMime,
            sizeBytes = sizeBytes,
            artworkPath = artworkPath,
            addedAt = now,
            fileModifiedAt = fileModifiedAt.coerceAtLeast(0L),
        )
    }

    private fun sha256Short(input: String): String {
        val bytes = MessageDigest.getInstance("SHA-256").digest(input.toByteArray())
        return bytes.take(12).joinToString("") { "%02x".format(it) }
    }

    companion object {
        private const val MAX_SCAN_DEPTH = 32
        private val AUDIO_EXTENSIONS = setOf(
            "mp3", "flac", "m4a", "aac", "ogg", "opus",
            "wav", "wma", "alac", "aiff", "aif", "amr", "mid", "midi",
        )
    }
}
