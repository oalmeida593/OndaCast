package com.example.data.local

import android.content.Context
import android.media.MediaMetadataRetriever
import android.net.Uri
import android.provider.DocumentsContract
import com.example.data.CoverImageOptimizer
import com.example.data.model.EpisodeItem
import com.example.data.model.LocalFolderBook
import com.example.data.model.SHORT_AUDIO_THRESHOLD_MS
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.File
import java.security.MessageDigest
import java.util.Locale

data class ScannedLocalBook(
    val folder: LocalFolderBook,
    val tracks: List<EpisodeItem>,
)

data class DiscoveredLocalFolder(
    val folderUri: Uri,
    val displayName: String,
    val estimatedAudioCount: Int,
    val isSubfolder: Boolean,
)

data class FolderInspectionResult(
    val rootUri: Uri,
    val rootName: String,
    val rootTotalAudioCount: Int,
    val subfolders: List<DiscoveredLocalFolder>,
)

class LocalAudiobookScanner(
    private val context: Context,
) {
    private val audioExtensions = setOf(
        "mp3", "m4b", "m4a", "aac", "ogg", "opus", "wav", "flac", "webm", "3gp",
    )

    suspend fun inspectTreeUri(treeUri: Uri): FolderInspectionResult = withContext(Dispatchers.IO) {
        val resolver = context.contentResolver
        val rootDocId = DocumentsContract.getTreeDocumentId(treeUri)
        val rootUri = DocumentsContract.buildDocumentUriUsingTree(treeUri, rootDocId)
        val rootName = queryDocumentName(rootUri) ?: "Pasta Local"

        var directAudioCount = 0
        val childDirs = mutableListOf<Pair<String, String>>()

        val childrenUri = DocumentsContract.buildChildDocumentsUriUsingTree(treeUri, rootDocId)
        val projection = arrayOf(
            DocumentsContract.Document.COLUMN_DOCUMENT_ID,
            DocumentsContract.Document.COLUMN_DISPLAY_NAME,
            DocumentsContract.Document.COLUMN_MIME_TYPE,
        )
        resolver.query(childrenUri, projection, null, null, null)?.use { cursor ->
            val idIdx = cursor.getColumnIndex(DocumentsContract.Document.COLUMN_DOCUMENT_ID)
            val nameIdx = cursor.getColumnIndex(DocumentsContract.Document.COLUMN_DISPLAY_NAME)
            val mimeIdx = cursor.getColumnIndex(DocumentsContract.Document.COLUMN_MIME_TYPE)

            while (cursor.moveToNext()) {
                val childId = if (idIdx >= 0) cursor.getString(idIdx) else continue
                val displayName = if (nameIdx >= 0) cursor.getString(nameIdx).orEmpty() else ""
                val mimeType = if (mimeIdx >= 0) cursor.getString(mimeIdx).orEmpty() else ""

                if (mimeType == DocumentsContract.Document.MIME_TYPE_DIR) {
                    childDirs.add(childId to displayName.ifBlank { "Subpasta" })
                } else if (isAudioFile(displayName, mimeType)) {
                    directAudioCount++
                }
            }
        }

        val subfolders = childDirs.mapNotNull { (dirId, dirName) ->
            val count = countAudioFilesRecursive(treeUri, dirId, depth = 0)
            if (count > 0) {
                DiscoveredLocalFolder(
                    folderUri = DocumentsContract.buildDocumentUriUsingTree(treeUri, dirId),
                    displayName = dirName,
                    estimatedAudioCount = count,
                    isSubfolder = true,
                )
            } else {
                null
            }
        }.sortedWith { a, b -> naturalCompare(a.displayName, b.displayName) }

        val totalCount = directAudioCount + subfolders.sumOf { it.estimatedAudioCount }
        FolderInspectionResult(
            rootUri = treeUri,
            rootName = rootName,
            rootTotalAudioCount = totalCount,
            subfolders = subfolders,
        )
    }

    private fun countAudioFilesRecursive(treeUri: Uri, docId: String, depth: Int): Int {
        if (depth > 3) return 0
        var count = 0
        val childrenUri = DocumentsContract.buildChildDocumentsUriUsingTree(treeUri, docId)
        val projection = arrayOf(
            DocumentsContract.Document.COLUMN_DOCUMENT_ID,
            DocumentsContract.Document.COLUMN_DISPLAY_NAME,
            DocumentsContract.Document.COLUMN_MIME_TYPE,
        )
        context.contentResolver.query(childrenUri, projection, null, null, null)?.use { cursor ->
            val idIdx = cursor.getColumnIndex(DocumentsContract.Document.COLUMN_DOCUMENT_ID)
            val nameIdx = cursor.getColumnIndex(DocumentsContract.Document.COLUMN_DISPLAY_NAME)
            val mimeIdx = cursor.getColumnIndex(DocumentsContract.Document.COLUMN_MIME_TYPE)

            while (cursor.moveToNext()) {
                if (count >= 500) break
                val childId = if (idIdx >= 0) cursor.getString(idIdx) else continue
                val displayName = if (nameIdx >= 0) cursor.getString(nameIdx).orEmpty() else ""
                val mimeType = if (mimeIdx >= 0) cursor.getString(mimeIdx).orEmpty() else ""

                if (mimeType == DocumentsContract.Document.MIME_TYPE_DIR) {
                    if (!isWhatsAppAudio(displayName, displayName) &&
                        !isHiddenOrAppStorageDir(displayName, displayName)
                    ) {
                        count += countAudioFilesRecursive(treeUri, childId, depth + 1)
                    }
                } else if (isAudioFile(displayName, mimeType) && !isWhatsAppAudio(displayName, displayName)) {
                    count++
                }
            }
        }
        return count.coerceAtMost(500)
    }

    suspend fun scanTreeUri(
        folderUri: Uri,
        existingTracksById: Map<String, EpisodeEntity> = emptyMap(),
        existingFolderCoverUri: String = "",
        existingFolderAuthor: String = "",
    ): ScannedLocalBook = withContext(Dispatchers.IO) {
        val resolver = context.contentResolver
        val treeRootId = DocumentsContract.getTreeDocumentId(folderUri)
        val targetDocId = if (DocumentsContract.isDocumentUri(context, folderUri)) {
            DocumentsContract.getDocumentId(folderUri)
        } else {
            treeRootId
        }
        val rootUri = DocumentsContract.buildDocumentUriUsingTree(folderUri, targetDocId)
        val folderDisplayName = queryDocumentName(rootUri) ?: "Audiolivro Local"

        val audioEntries = mutableListOf<ScannedAudioFile>()
        var folderImageUri = ""

        fun walkDirectory(docId: String, relativePrefix: String, depth: Int) {
            if (depth > 3 || audioEntries.size >= 500) return
            val childrenUri = DocumentsContract.buildChildDocumentsUriUsingTree(folderUri, docId)
            val projection = arrayOf(
                DocumentsContract.Document.COLUMN_DOCUMENT_ID,
                DocumentsContract.Document.COLUMN_DISPLAY_NAME,
                DocumentsContract.Document.COLUMN_MIME_TYPE,
                DocumentsContract.Document.COLUMN_LAST_MODIFIED,
            )
            resolver.query(childrenUri, projection, null, null, null)?.use { cursor ->
                val idIdx = cursor.getColumnIndex(DocumentsContract.Document.COLUMN_DOCUMENT_ID)
                val nameIdx = cursor.getColumnIndex(DocumentsContract.Document.COLUMN_DISPLAY_NAME)
                val mimeIdx = cursor.getColumnIndex(DocumentsContract.Document.COLUMN_MIME_TYPE)
                val modIdx = cursor.getColumnIndex(DocumentsContract.Document.COLUMN_LAST_MODIFIED)

                while (cursor.moveToNext()) {
                    if (audioEntries.size >= 500) break
                    val childId = if (idIdx >= 0) cursor.getString(idIdx) else continue
                    val displayName = if (nameIdx >= 0) cursor.getString(nameIdx).orEmpty() else ""
                    val mimeType = if (mimeIdx >= 0) cursor.getString(mimeIdx).orEmpty() else ""
                    val lastModified = if (modIdx >= 0 && !cursor.isNull(modIdx)) cursor.getLong(modIdx) else 0L

                    if (mimeType == DocumentsContract.Document.MIME_TYPE_DIR) {
                        val nextPrefix = if (relativePrefix.isBlank()) displayName else "$relativePrefix/$displayName"
                        if (!isWhatsAppAudio(displayName, nextPrefix) &&
                            !isHiddenOrAppStorageDir(displayName, nextPrefix)
                        ) {
                            walkDirectory(childId, nextPrefix, depth + 1)
                        }
                    } else if (isAudioFile(displayName, mimeType)) {
                        val sortKey = if (relativePrefix.isBlank()) displayName else "$relativePrefix/$displayName"
                        if (!isWhatsAppAudio(displayName, sortKey)) {
                            val fileUri = DocumentsContract.buildDocumentUriUsingTree(folderUri, childId)
                            audioEntries.add(
                                ScannedAudioFile(
                                    docId = childId,
                                    uri = fileUri,
                                    displayName = displayName,
                                    relativePath = sortKey,
                                    lastModified = lastModified,
                                )
                            )
                        }
                    } else if (folderImageUri.isBlank() && isCoverImage(displayName, mimeType)) {
                        folderImageUri = DocumentsContract.buildDocumentUriUsingTree(folderUri, childId).toString()
                    }
                }
            }
        }

        walkDirectory(targetDocId, "", 0)

        if (audioEntries.isEmpty()) {
            throw IllegalStateException("Nenhum arquivo de áudio encontrado em \"$folderDisplayName\".")
        }

        val sortedFiles = audioEntries.sortedWith { a, b ->
            naturalCompare(a.relativePath, b.relativePath)
        }

        val treeKey = folderUri.toString()
        var detectedAuthor = existingFolderAuthor
        var extractedCoverUri = folderImageUri.ifBlank { existingFolderCoverUri }
        var totalDuration = 0L

        val tracks = sortedFiles.mapIndexed { index, file ->
            val trackId = sha256Short("local|$treeKey|${file.docId}")
            val cached = existingTracksById[trackId]
            val canReuseCached = cached != null &&
                cached.durationMs > 0L &&
                (file.lastModified == 0L || cached.publishedEpochMs == file.lastModified)

            val resolvedTitle: String
            val durationMs: Long
            var trackCoverUri = ""
            var trackArtist = ""
            var trackAlbum = ""
            if (canReuseCached) {
                resolvedTitle = cached.title
                durationMs = cached.durationMs
                trackCoverUri = cached.artworkUrl
            } else {
                val metadata = extractMetadata(
                    uri = file.uri,
                    extractCover = extractedCoverUri.isBlank() || index < 20,
                    treeKey = treeKey,
                    trackId = trackId,
                )
                trackArtist = metadata.author
                trackAlbum = metadata.album
                if (detectedAuthor.isBlank() && metadata.author.isNotBlank()) {
                    detectedAuthor = metadata.author
                }
                if (extractedCoverUri.isBlank() && metadata.coverFileUri.isNotBlank()) {
                    extractedCoverUri = metadata.coverFileUri
                }
                trackCoverUri = metadata.coverFileUri
                val fallbackTitle = file.displayName.substringBeforeLast('.').ifBlank { "Faixa ${index + 1}" }
                resolvedTitle = metadata.title.ifBlank { fallbackTitle }
                durationMs = metadata.durationMs
            }

            totalDuration += durationMs
            val isShort = durationMs in 1L until SHORT_AUDIO_THRESHOLD_MS
            val metaDescription = buildString {
                if (trackArtist.isNotBlank() && trackAlbum.isNotBlank()) {
                    append("$trackArtist • $trackAlbum")
                } else if (trackArtist.isNotBlank()) {
                    append(trackArtist)
                } else {
                    append("Arquivo local • Faixa ${index + 1}")
                }
            }

            EpisodeItem(
                id = trackId,
                feedUrl = treeKey,
                podcastTitle = folderDisplayName,
                podcastArtworkUrl = extractedCoverUri,
                title = resolvedTitle,
                description = metaDescription,
                audioUrl = file.uri.toString(),
                artworkUrl = trackCoverUri.ifBlank { extractedCoverUri },
                pubDate = "Faixa ${index + 1} de ${sortedFiles.size}",
                publishedEpochMs = file.lastModified,
                durationMs = durationMs,
                isLocal = true,
                trackNumber = index + 1,
                isShortAudio = isShort,
                relativePath = file.relativePath,
            )
        }

        val normalizedTracks = tracks.map { track ->
            track.copy(
                podcastArtworkUrl = extractedCoverUri.ifBlank { track.podcastArtworkUrl },
                artworkUrl = track.artworkUrl.ifBlank { extractedCoverUri },
            )
        }

        val audiobookTracks = normalizedTracks.filter { !it.isShortAudio }
        val shortTracks = normalizedTracks.filter { it.isShortAudio }
        val defaultResumeTrack = audiobookTracks.firstOrNull() ?: normalizedTracks.firstOrNull()

        val folder = LocalFolderBook(
            treeUri = treeKey,
            title = folderDisplayName,
            author = detectedAuthor.ifBlank { "Pasta local (${sortedFiles.size} faixas)" },
            coverUri = extractedCoverUri,
            trackCount = normalizedTracks.size,
            audiobookTrackCount = audiobookTracks.size,
            shortTrackCount = shortTracks.size,
            totalDurationMs = totalDuration,
            lastTrackId = defaultResumeTrack?.id,
            lastTrackTitle = defaultResumeTrack?.title,
            lastPlayedAt = 0L,
            addedAt = System.currentTimeMillis(),
        )

        ScannedLocalBook(folder = folder, tracks = normalizedTracks)
    }

    private fun queryDocumentName(uri: Uri): String? {
        return try {
            context.contentResolver.query(
                uri,
                arrayOf(DocumentsContract.Document.COLUMN_DISPLAY_NAME),
                null,
                null,
                null,
            )?.use { cursor ->
                if (cursor.moveToFirst() && !cursor.isNull(0)) cursor.getString(0) else null
            }
        } catch (_: Exception) {
            null
        }
    }

    private fun isAudioFile(name: String, mimeType: String): Boolean {
        if (mimeType.startsWith("audio/", ignoreCase = true)) return true
        val ext = name.substringAfterLast('.', "").lowercase(Locale.US)
        return ext in audioExtensions
    }

    private fun isCoverImage(name: String, mimeType: String): Boolean {
        if (!mimeType.startsWith("image/", ignoreCase = true)) return false
        val lower = name.lowercase(Locale.US)
        return lower.contains("cover") ||
            lower.contains("folder") ||
            lower.contains("capa") ||
            lower.contains("front") ||
            lower.contains("album")
    }

    private fun extractMetadata(
        uri: Uri,
        extractCover: Boolean,
        treeKey: String,
        trackId: String,
    ): ExtractedAudioMeta {
        val retriever = MediaMetadataRetriever()
        return try {
            retriever.setDataSource(context, uri)
            val title = retriever.extractMetadata(MediaMetadataRetriever.METADATA_KEY_TITLE).orEmpty().trim()
            val artist = retriever.extractMetadata(MediaMetadataRetriever.METADATA_KEY_ALBUMARTIST)
                ?: retriever.extractMetadata(MediaMetadataRetriever.METADATA_KEY_ARTIST)
                ?: ""
            val album = retriever.extractMetadata(MediaMetadataRetriever.METADATA_KEY_ALBUM).orEmpty().trim()
            val durationMs = retriever.extractMetadata(MediaMetadataRetriever.METADATA_KEY_DURATION)
                ?.toLongOrNull() ?: 0L

            var coverFileUri = ""
            if (extractCover) {
                val artBytes = retriever.embeddedPicture
                if (artBytes != null && artBytes.isNotEmpty()) {
                    val coverDir = File(context.filesDir, "book_covers").apply { mkdirs() }
                    val fileKey = if (durationMs in 1L until SHORT_AUDIO_THRESHOLD_MS) {
                        "track_$trackId"
                    } else {
                        sha256Short(treeKey)
                    }
                    // Capa embutida guardada leve e menor (max 512px, WebP q80).
                    val optimized = CoverImageOptimizer.optimize(artBytes)
                    val coverFile = File(coverDir, "$fileKey.${optimized?.extension ?: "jpg"}")
                    coverFile.writeBytes(optimized?.bytes ?: artBytes)
                    coverFileUri = Uri.fromFile(coverFile).toString()
                }
            }

            ExtractedAudioMeta(
                title = title,
                author = artist.trim(),
                album = album,
                durationMs = durationMs.coerceAtLeast(0L),
                coverFileUri = coverFileUri,
            )
        } catch (_: Exception) {
            ExtractedAudioMeta()
        } finally {
            try {
                retriever.release()
            } catch (_: Exception) {
            }
        }
    }

    private fun sha256Short(input: String): String {
        val bytes = MessageDigest.getInstance("SHA-256").digest(input.toByteArray())
        return bytes.take(12).joinToString("") { "%02x".format(it) }
    }

    private data class ScannedAudioFile(
        val docId: String,
        val uri: Uri,
        val displayName: String,
        val relativePath: String,
        val lastModified: Long,
    )

    private data class ExtractedAudioMeta(
        val title: String = "",
        val author: String = "",
        val album: String = "",
        val durationMs: Long = 0L,
        val coverFileUri: String = "",
    )

        companion object {
        private val whatsappRegex = Regex("(?i).*\\b(ptt|aud|vid)-\\d{8}-wa\\d+.*")

        fun isWhatsAppAudio(nameOrPath: String, relativePath: String = ""): Boolean {
            val combined = "$nameOrPath\n$relativePath".lowercase(Locale.US)
            if (combined.contains("whatsapp") || combined.contains("com.whatsapp")) {
                return true
            }
            return whatsappRegex.matches(nameOrPath.trim()) ||
                whatsappRegex.matches(relativePath.trim())
        }

        fun isHiddenOrAppStorageDir(dirName: String, relativePath: String = ""): Boolean {
            val name = dirName.trim()
            if (name.startsWith(".") && name.length > 1) return true
            val normalized = relativePath.replace('\\', '/').lowercase(Locale.US)
            return normalized == "android/data" ||
                normalized.startsWith("android/data/") ||
                normalized == "android/media" ||
                normalized.startsWith("android/media/") ||
                normalized == "android/obb" ||
                normalized.startsWith("android/obb/")
        }

        internal fun naturalCompare(a: String, b: String): Int {
            var i = 0
            var j = 0
            val la = a.lowercase(Locale.US)
            val lb = b.lowercase(Locale.US)

            while (i < la.length && j < lb.length) {
                val ca = la[i]
                val cb = lb[j]
                if (ca.isDigit() && cb.isDigit()) {
                    val numAStart = i
                    while (i < la.length && la[i].isDigit()) i++
                    val numBStart = j
                    while (j < lb.length && lb[j].isDigit()) j++

                    val strA = la.substring(numAStart, i).trimStart('0').ifEmpty { "0" }
                    val strB = lb.substring(numBStart, j).trimStart('0').ifEmpty { "0" }
                    if (strA.length != strB.length) {
                        return strA.length.compareTo(strB.length)
                    }
                    val cmp = strA.compareTo(strB)
                    if (cmp != 0) return cmp
                } else {
                    if (ca != cb) return ca.compareTo(cb)
                    i++
                    j++
                }
            }
            return la.length.compareTo(lb.length)
        }
    }
}
