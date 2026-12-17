package com.example.data.local

import android.Manifest
import android.app.RecoverableSecurityException
import android.content.ContentUris
import android.content.Context
import android.content.IntentSender
import android.content.pm.PackageManager
import android.net.Uri
import android.os.Build
import android.provider.DocumentsContract
import android.provider.MediaStore
import android.provider.OpenableColumns
import androidx.core.content.ContextCompat
import com.example.data.model.AUDIOBOOK_LONG_DURATION_MS
import com.example.data.model.DEVICE_AUDIOBOOK_FEED_KEY
import com.example.data.model.DEVICE_MUSIC_FEED_KEY
import com.example.data.model.DEVICE_PODCAST_FEED_KEY
import com.example.data.model.EpisodeItem
import com.example.data.model.SHORT_AUDIO_THRESHOLD_MS
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.File
import java.util.Locale

enum class AudioDurationCategory {
    AUDIOBOOK_LONG,
    PODCAST_LONG,
    MUSIC_SHORT,
}

data class ScannedDeviceAudioResult(
    val tracks: List<EpisodeItem>,
    val excludedWhatsAppCount: Int,
    val excludedAppDownloadsCount: Int = 0,
)

data class MovedTrackInfo(
    val episodeId: String,
    val newAudioUri: String,
    val newRelativePath: String,
    val newFolderDisplayName: String,
    val deletedSource: Boolean,
)

data class MoveFilesResult(
    val movedTracks: List<MovedTrackInfo>,
    val pendingDeleteIntentSender: IntentSender? = null,
    val pendingDeleteUris: List<Uri> = emptyList(),
    val skippedAlreadyThereCount: Int = 0,
    val skippedProtectedCount: Int = 0,
    val copiedOnlyCount: Int = 0,
    val failedCount: Int = 0,
)

class DeviceMediaOrganizer(
    private val context: Context,
) {
    private data class RawMediaStoreRow(
        val mediaId: Long,
        val displayName: String,
        val rawTitle: String,
        val rawArtist: String,
        val rawAlbum: String,
        val albumId: Long,
        val durationMs: Long,
        val dateModSec: Long,
        val rawPath: String,
        val normalizedRelPath: String,
        val folderKey: String,
    )

    suspend fun scanDeviceAudio(
        existingTracksById: Map<String, EpisodeEntity>,
        manualFeedOverrides: Map<String, String> = emptyMap(),
    ): ScannedDeviceAudioResult = withContext(Dispatchers.IO) {
        val resolver = context.contentResolver
        val rawRows = mutableListOf<RawMediaStoreRow>()
        val longTracksPerFolder = HashMap<String, Int>()
        var excludedWhatsApp = 0
        var excludedAppDownloads = 0

        val pathColumn = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            MediaStore.Audio.Media.RELATIVE_PATH
        } else {
            @Suppress("DEPRECATION")
            MediaStore.Audio.Media.DATA
        }

        val projection = arrayOf(
            MediaStore.Audio.Media._ID,
            MediaStore.Audio.Media.DISPLAY_NAME,
            MediaStore.Audio.Media.TITLE,
            MediaStore.Audio.Media.ARTIST,
            MediaStore.Audio.Media.ALBUM,
            MediaStore.Audio.Media.ALBUM_ID,
            MediaStore.Audio.Media.DURATION,
            MediaStore.Audio.Media.MIME_TYPE,
            MediaStore.Audio.Media.DATE_MODIFIED,
            pathColumn,
        )

        val sortOrder = "${MediaStore.Audio.Media.DATE_MODIFIED} DESC"
        resolver.query(
            MediaStore.Audio.Media.EXTERNAL_CONTENT_URI,
            projection,
            null,
            null,
            sortOrder,
        )?.use { cursor ->
            val idIdx = cursor.getColumnIndex(MediaStore.Audio.Media._ID)
            val nameIdx = cursor.getColumnIndex(MediaStore.Audio.Media.DISPLAY_NAME)
            val titleIdx = cursor.getColumnIndex(MediaStore.Audio.Media.TITLE)
            val artistIdx = cursor.getColumnIndex(MediaStore.Audio.Media.ARTIST)
            val albumIdx = cursor.getColumnIndex(MediaStore.Audio.Media.ALBUM)
            val albumIdIdx = cursor.getColumnIndex(MediaStore.Audio.Media.ALBUM_ID)
            val durIdx = cursor.getColumnIndex(MediaStore.Audio.Media.DURATION)
            val modIdx = cursor.getColumnIndex(MediaStore.Audio.Media.DATE_MODIFIED)
            val pathIdx = cursor.getColumnIndex(pathColumn)

            while (cursor.moveToNext() && rawRows.size < 2000) {
                val mediaId = if (idIdx >= 0) cursor.getLong(idIdx) else continue
                val displayName = if (nameIdx >= 0 && !cursor.isNull(nameIdx)) cursor.getString(nameIdx).orEmpty() else ""
                val rawTitle = if (titleIdx >= 0 && !cursor.isNull(titleIdx)) cursor.getString(titleIdx).orEmpty() else ""
                val rawArtist = if (artistIdx >= 0 && !cursor.isNull(artistIdx)) cursor.getString(artistIdx).orEmpty() else ""
                val rawAlbum = if (albumIdx >= 0 && !cursor.isNull(albumIdx)) cursor.getString(albumIdx).orEmpty() else ""
                val albumId = if (albumIdIdx >= 0 && !cursor.isNull(albumIdIdx)) cursor.getLong(albumIdIdx) else 0L
                val durationMs = if (durIdx >= 0 && !cursor.isNull(durIdx)) cursor.getLong(durIdx) else 0L
                val dateModSec = if (modIdx >= 0 && !cursor.isNull(modIdx)) cursor.getLong(modIdx) else 0L
                val rawPath = if (pathIdx >= 0 && !cursor.isNull(pathIdx)) cursor.getString(pathIdx).orEmpty() else ""

                if (durationMs <= 0L) continue

                val normalizedRelPath = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
                    val folderPart = rawPath.trim().trimEnd('/')
                    if (folderPart.isNotBlank() && displayName.isNotBlank()) "$folderPart/$displayName"
                    else displayName.ifBlank { folderPart }
                } else {
                    rawPath.trim()
                }

                if (LocalAudiobookScanner.isWhatsAppAudio(displayName, normalizedRelPath) ||
                    LocalAudiobookScanner.isWhatsAppAudio(rawTitle, normalizedRelPath)
                ) {
                    excludedWhatsApp++
                    continue
                }

                if (isProtectedAppDownload(displayName, normalizedRelPath) ||
                    isProtectedAppDownload(rawTitle, normalizedRelPath)
                ) {
                    excludedAppDownloads++
                    continue
                }

                val folderKey = extractFolderKey(rawPath)
                if (durationMs >= SHORT_AUDIO_THRESHOLD_MS && folderKey.isNotBlank()) {
                    longTracksPerFolder[folderKey] = (longTracksPerFolder[folderKey] ?: 0) + 1
                }

                rawRows.add(
                    RawMediaStoreRow(
                        mediaId = mediaId,
                        displayName = displayName,
                        rawTitle = rawTitle,
                        rawArtist = rawArtist,
                        rawAlbum = rawAlbum,
                        albumId = albumId,
                        durationMs = durationMs,
                        dateModSec = dateModSec,
                        rawPath = rawPath,
                        normalizedRelPath = normalizedRelPath,
                        folderKey = folderKey,
                    )
                )
            }
        }

        val tracks = ArrayList<EpisodeItem>(rawRows.size)
        for ((index, row) in rawRows.withIndex()) {
            val trackId = "ms_${row.mediaId}"
            val existing = existingTracksById[trackId]
            val contentUri = ContentUris.withAppendedId(
                MediaStore.Audio.Media.EXTERNAL_CONTENT_URI,
                row.mediaId,
            ).toString()

            val folderLongCount = longTracksPerFolder[row.folderKey] ?: 1
            val detectedCategory = classifyDeviceTrack(
                durationMs = row.durationMs,
                displayName = row.displayName,
                relativePath = row.normalizedRelPath,
                title = row.rawTitle,
                album = row.rawAlbum,
                folderLongCount = folderLongCount,
            )
            val isShort = detectedCategory == AudioDurationCategory.MUSIC_SHORT
            val manualOverride = manualFeedOverrides[trackId]
            val resolvedFeedKey = when {
                isShort -> DEVICE_MUSIC_FEED_KEY
                manualOverride == DEVICE_AUDIOBOOK_FEED_KEY || manualOverride == DEVICE_PODCAST_FEED_KEY -> manualOverride
                existing?.feedUrl == DEVICE_AUDIOBOOK_FEED_KEY &&
                    existing.audioUrl.startsWith("content://com.android.externalstorage") -> DEVICE_AUDIOBOOK_FEED_KEY
                existing?.feedUrl == DEVICE_PODCAST_FEED_KEY &&
                    existing.audioUrl.startsWith("content://com.android.externalstorage") -> DEVICE_PODCAST_FEED_KEY
                detectedCategory == AudioDurationCategory.AUDIOBOOK_LONG -> DEVICE_AUDIOBOOK_FEED_KEY
                else -> DEVICE_PODCAST_FEED_KEY
            }

            val folderName = extractFolderLabel(row.rawPath, resolvedFeedKey)
            val cleanTitle = row.rawTitle.trim().ifBlank {
                row.displayName.substringBeforeLast('.').ifBlank { "Áudio ${row.mediaId}" }
            }
            val cleanArtist = row.rawArtist.trim().takeUnless {
                it.equals("<unknown>", ignoreCase = true) || it.equals("unknown", ignoreCase = true)
            }.orEmpty()
            val cleanAlbum = row.rawAlbum.trim().takeUnless {
                it.equals("<unknown>", ignoreCase = true) || it.equals("unknown", ignoreCase = true)
            }.orEmpty()

            val albumArtUri = if (row.albumId > 0L) {
                val candidateUri = ContentUris.withAppendedId(
                    Uri.parse("content://media/external/audio/albumart"),
                    row.albumId,
                )
                if (hasReadableMediaArtwork(resolver, candidateUri)) candidateUri.toString() else ""
            } else {
                ""
            }

            val description = buildString {
                if (cleanArtist.isNotBlank() && cleanAlbum.isNotBlank()) {
                    append("$cleanArtist • $cleanAlbum")
                } else if (cleanArtist.isNotBlank()) {
                    append(cleanArtist)
                } else if (cleanAlbum.isNotBlank()) {
                    append(cleanAlbum)
                } else {
                    append(
                        when (resolvedFeedKey) {
                            DEVICE_MUSIC_FEED_KEY -> "Música do aparelho"
                            DEVICE_AUDIOBOOK_FEED_KEY -> "Audiolivro do aparelho"
                            else -> "Podcast / áudio longo"
                        }
                    )
                }
            }

            val existingArt = existing?.artworkUrl.orEmpty()
            val validExistingArt = if (existingArt.startsWith("content://media/external/audio/albumart")) {
                if (hasReadableMediaArtwork(resolver, Uri.parse(existingArt))) existingArt else ""
            } else {
                existingArt
            }
            val resolvedArtwork = validExistingArt.ifBlank { albumArtUri }

            tracks.add(
                EpisodeItem(
                    id = trackId,
                    feedUrl = resolvedFeedKey,
                    podcastTitle = folderName,
                    podcastArtworkUrl = resolvedArtwork,
                    title = cleanTitle,
                    description = description,
                    audioUrl = contentUri,
                    artworkUrl = resolvedArtwork,
                    pubDate = folderName,
                    publishedEpochMs = row.dateModSec * 1000L,
                    durationMs = row.durationMs,
                    positionMs = existing?.positionMs ?: 0L,
                    isCompleted = existing?.isCompleted ?: false,
                    queuedOrder = existing?.queuedOrder,
                    lastPlayedAt = existing?.lastPlayedAt ?: 0L,
                    isLocal = true,
                    trackNumber = index + 1,
                    isShortAudio = isShort,
                    isFavorite = existing?.isFavorite ?: false,
                    relativePath = row.normalizedRelPath.ifBlank { row.displayName },
                )
            )
        }

        ScannedDeviceAudioResult(
            tracks = tracks,
            excludedWhatsAppCount = excludedWhatsApp,
            excludedAppDownloadsCount = excludedAppDownloads,
        )
    }

    fun resolveTreeDisplayName(treeUri: Uri): String {
        val docId = DocumentsContract.getTreeDocumentId(treeUri)
        val docUri = DocumentsContract.buildDocumentUriUsingTree(treeUri, docId)
        val queried = try {
            context.contentResolver.query(
                docUri,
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
        if (!queried.isNullOrBlank()) return queried
        return docId.substringAfter(':', docId).substringAfterLast('/').ifBlank { "Pasta do sistema" }
    }

    suspend fun moveAudioFilesToSystemFolder(
        tracks: List<EpisodeItem>,
        targetTreeUri: Uri,
        targetDisplayName: String,
        buildDeleteIntentSender: Boolean = true,
    ): MoveFilesResult = withContext(Dispatchers.IO) {
        val resolver = context.contentResolver
        val targetRootId = DocumentsContract.getTreeDocumentId(targetTreeUri)
        val targetDirDocUri = DocumentsContract.buildDocumentUriUsingTree(targetTreeUri, targetRootId)
        val targetRelDir = extractTreeRelativeDir(targetRootId)
        val existingChildSizes = queryChildDisplaySizes(targetTreeUri, targetRootId)

        val moved = mutableListOf<MovedTrackInfo>()
        val pendingDeleteUris = mutableListOf<Uri>()
        var skippedAlreadyThere = 0
        var skippedProtected = 0
        var copiedOnlyCount = 0
        var failedCount = 0

        for (track in tracks) {
            try {
                if (isProtectedAppDownload(track.title, track.relativePath) ||
                    isProtectedAppDownload(track.audioUrl, track.podcastTitle)
                ) {
                    skippedProtected++
                    continue
                }
                if (isAlreadyInTargetDirectory(track.relativePath, targetRelDir)) {
                    skippedAlreadyThere++
                    continue
                }

                val sourceUri = Uri.parse(track.audioUrl)
                val sourceFileName = resolveSourceFileName(sourceUri, track)
                val mimeType = resolver.getType(sourceUri) ?: guessAudioMimeType(sourceFileName)

                // Attempt native SAF move when source is a document URI on the same provider
                if (DocumentsContract.isDocumentUri(context, sourceUri) &&
                    sourceUri.authority == targetTreeUri.authority
                ) {
                    val sourceDocId = DocumentsContract.getDocumentId(sourceUri)
                    val sourceParentId = sourceDocId.substringBeforeLast('/', "")
                    if (sourceParentId == targetRootId) {
                        skippedAlreadyThere++
                        continue
                    }

                    val sourceParentDocUri = if (sourceParentId.isNotBlank()) {
                        DocumentsContract.buildDocumentUriUsingTree(targetTreeUri, sourceParentId)
                    } else {
                        null
                    }
                    if (sourceParentDocUri != null) {
                        val movedUri = try {
                            DocumentsContract.moveDocument(
                                resolver,
                                sourceUri,
                                sourceParentDocUri,
                                targetDirDocUri,
                            )
                        } catch (_: Exception) {
                            null
                        }
                        if (movedUri != null) {
                            val rel = "$targetDisplayName/$sourceFileName"
                            moved.add(
                                MovedTrackInfo(
                                    episodeId = track.id,
                                    newAudioUri = movedUri.toString(),
                                    newRelativePath = rel,
                                    newFolderDisplayName = targetDisplayName,
                                    deletedSource = true,
                                )
                            )
                            existingChildSizes[sourceFileName.lowercase(Locale.US)] = queryUriByteSize(movedUri)
                            continue
                        }
                    }
                }

                // Skip copying if destination already contains the exact same filename and byte size
                val lowerSourceName = sourceFileName.lowercase(Locale.US)
                val existingDestSize = existingChildSizes[lowerSourceName]
                val sourceByteSize = queryUriByteSize(sourceUri)
                if (existingDestSize != null && sourceByteSize > 0L && existingDestSize == sourceByteSize) {
                    skippedAlreadyThere++
                    continue
                }

                // Fallback: copy stream into destination SAF document + delete source
                val uniqueName = makeUniqueFileName(sourceFileName, existingChildSizes.keys)
                val createdDocUri = DocumentsContract.createDocument(
                    resolver,
                    targetDirDocUri,
                    mimeType,
                    uniqueName,
                )
                if (createdDocUri == null) {
                    failedCount++
                    continue
                }

                var bytesCopied = 0L
                resolver.openInputStream(sourceUri)?.use { input ->
                    resolver.openOutputStream(createdDocUri)?.use { output ->
                        bytesCopied = input.copyTo(output, bufferSize = 32 * 1024)
                    }
                }

                if (bytesCopied <= 0L) {
                    try {
                        DocumentsContract.deleteDocument(resolver, createdDocUri)
                    } catch (_: Exception) {
                    }
                    failedCount++
                    continue
                }

                existingChildSizes[uniqueName.lowercase(Locale.US)] = bytesCopied
                var deletedSource = false
                if (DocumentsContract.isDocumentUri(context, sourceUri)) {
                    deletedSource = try {
                        DocumentsContract.deleteDocument(resolver, sourceUri)
                    } catch (_: Exception) {
                        false
                    }
                } else if (sourceUri.authority == MediaStore.AUTHORITY) {
                    if (Build.VERSION.SDK_INT < Build.VERSION_CODES.Q) {
                        deletedSource = try {
                            resolver.delete(sourceUri, null, null) > 0
                        } catch (_: Exception) {
                            false
                        }
                    } else {
                        pendingDeleteUris.add(sourceUri)
                    }
                }

                if (!deletedSource && sourceUri.authority != MediaStore.AUTHORITY) {
                    copiedOnlyCount++
                }

                moved.add(
                    MovedTrackInfo(
                        episodeId = track.id,
                        newAudioUri = createdDocUri.toString(),
                        newRelativePath = "$targetDisplayName/$uniqueName",
                        newFolderDisplayName = targetDisplayName,
                        deletedSource = deletedSource,
                    )
                )
            } catch (_: Exception) {
                failedCount++
            }
        }

        val deleteIntentSender: IntentSender? = if (buildDeleteIntentSender && pendingDeleteUris.isNotEmpty()) {
            createMediaStoreDeleteIntentSender(pendingDeleteUris)
        } else {
            null
        }

        MoveFilesResult(
            movedTracks = moved,
            pendingDeleteIntentSender = deleteIntentSender,
            pendingDeleteUris = pendingDeleteUris,
            skippedAlreadyThereCount = skippedAlreadyThere,
            skippedProtectedCount = skippedProtected,
            copiedOnlyCount = copiedOnlyCount,
            failedCount = failedCount,
        )
    }

    fun createMediaStoreDeleteIntentSender(uris: List<Uri>): IntentSender? {
        if (uris.isEmpty()) return null
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
            return try {
                MediaStore.createDeleteRequest(context.contentResolver, uris.distinct()).intentSender
            } catch (_: Exception) {
                null
            }
        }
        if (Build.VERSION.SDK_INT == Build.VERSION_CODES.Q) {
            for (uri in uris.distinct()) {
                try {
                    context.contentResolver.delete(uri, null, null)
                } catch (sec: RecoverableSecurityException) {
                    return sec.userAction.actionIntent.intentSender
                } catch (_: Exception) {
                }
            }
        }
        return null
    }

    private fun queryChildDisplaySizes(treeUri: Uri, rootDocId: String): MutableMap<String, Long> {
        val entries = mutableMapOf<String, Long>()
        val childrenUri = DocumentsContract.buildChildDocumentsUriUsingTree(treeUri, rootDocId)
        try {
            context.contentResolver.query(
                childrenUri,
                arrayOf(
                    DocumentsContract.Document.COLUMN_DISPLAY_NAME,
                    DocumentsContract.Document.COLUMN_SIZE,
                ),
                null,
                null,
                null,
            )?.use { cursor ->
                val nameIdx = cursor.getColumnIndex(DocumentsContract.Document.COLUMN_DISPLAY_NAME)
                val sizeIdx = cursor.getColumnIndex(DocumentsContract.Document.COLUMN_SIZE)
                while (cursor.moveToNext()) {
                    val name = if (nameIdx >= 0 && !cursor.isNull(nameIdx)) cursor.getString(nameIdx) else null
                    if (!name.isNullOrBlank()) {
                        val size = if (sizeIdx >= 0 && !cursor.isNull(sizeIdx)) cursor.getLong(sizeIdx) else -1L
                        entries[name.lowercase(Locale.US)] = size
                    }
                }
            }
        } catch (_: Exception) {
        }
        return entries
    }

    private fun queryUriByteSize(uri: Uri): Long {
        try {
            context.contentResolver.query(
                uri,
                arrayOf(OpenableColumns.SIZE),
                null,
                null,
                null,
            )?.use { cursor ->
                val idx = cursor.getColumnIndex(OpenableColumns.SIZE)
                if (cursor.moveToFirst() && idx >= 0 && !cursor.isNull(idx)) {
                    val size = cursor.getLong(idx)
                    if (size > 0L) return size
                }
            }
        } catch (_: Exception) {
        }
        return try {
            context.contentResolver.openAssetFileDescriptor(uri, "r")?.use { afd ->
                afd.length
            } ?: -1L
        } catch (_: Exception) {
            -1L
        }
    }

    private fun resolveSourceFileName(sourceUri: Uri, track: EpisodeItem): String {
        val fromRel = track.relativePath.substringAfterLast('/').trim()
        if (fromRel.isNotBlank() && fromRel.contains('.')) return fromRel
        val queried = try {
            context.contentResolver.query(
                sourceUri,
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
        if (!queried.isNullOrBlank()) return queried
        val safeTitle = track.title.replace(Regex("[^\\w\\s.-]"), "").trim().ifBlank { "audio_${track.id}" }
        return "$safeTitle.mp3"
    }

    private fun makeUniqueFileName(desiredName: String, existingLowerNames: Set<String>): String {
        if (desiredName.lowercase(Locale.US) !in existingLowerNames) return desiredName
        val base = desiredName.substringBeforeLast('.', desiredName)
        val ext = desiredName.substringAfterLast('.', "")
        for (i in 1..99) {
            val candidate = if (ext.isNotBlank()) "${base}_$i.$ext" else "${base}_$i"
            if (candidate.lowercase(Locale.US) !in existingLowerNames) return candidate
        }
        return "${System.currentTimeMillis()}_$desiredName"
    }

    private fun guessAudioMimeType(fileName: String): String {
        return when (fileName.substringAfterLast('.', "").lowercase(Locale.US)) {
            "mp3" -> "audio/mpeg"
            "m4a", "m4b", "aac" -> "audio/mp4"
            "ogg" -> "audio/ogg"
            "opus" -> "audio/opus"
            "flac" -> "audio/flac"
            "wav" -> "audio/wav"
            "webm" -> "audio/webm"
            else -> "audio/*"
        }
    }

    private fun extractFolderKey(rawPath: String): String {
        val trimmed = rawPath.trim().trimEnd('/')
        if (trimmed.isBlank()) return ""
        return if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            trimmed.lowercase(Locale.US)
        } else {
            File(trimmed).parent?.lowercase(Locale.US).orEmpty()
        }
    }

    private fun extractFolderLabel(rawPath: String, feedKey: String): String {
        val trimmed = rawPath.trim().trimEnd('/')
        val segment = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            trimmed.substringAfterLast('/').ifBlank { trimmed }
        } else {
            File(trimmed).parentFile?.name.orEmpty()
        }
        return segment.ifBlank {
            when (feedKey) {
                DEVICE_MUSIC_FEED_KEY -> "Músicas do Aparelho"
                DEVICE_AUDIOBOOK_FEED_KEY -> "Audiolivros do Aparelho"
                else -> "Podcasts (10+ min)"
            }
        }
    }

    private fun hasReadableMediaArtwork(
        resolver: android.content.ContentResolver,
        uri: Uri,
    ): Boolean {
        return try {
            resolver.openInputStream(uri)?.use { stream ->
                val buf = ByteArray(16)
                stream.read(buf) > 0
            } ?: false
        } catch (_: Exception) {
            false
        }
    }

    companion object {
        private val AUDIOBOOK_EXT_SET = setOf("m4b", "aa", "aax")
        private val AUDIOBOOK_KEYWORDS = listOf(
            "audiobook", "audio book", "audiolivro", "audio livro",
            "livro", "livros", "books", "book", "audible",
            "storytel", "ubook", "tocalivros", "capitulo", "capítulo", "chapter",
        )
        private val PODCAST_KEYWORDS = listOf(
            "podcast", "podcasts", "podpah", "nerdcast", "episodio", "episódio",
            "entrevista", "radio", "rádio",
        )
        private val GENERIC_FOLDER_NAMES = setOf(
            "download", "downloads", "music", "música", "musicas", "músicas", "audio", "audios", "áudios",
        )
        private val MANAGED_SYSTEM_MEDIA_DIRS = setOf(
            "podcasts", "podcast", "audiobooks", "audiolivros", "music", "música", "musicas", "músicas",
        )
        private val PROTECTED_APP_DIR_SEGMENTS = setOf(
            "antennapod",
            "podcastaddict",
            "podcast addict",
            "pocketcasts",
            "pocket casts",
            "castbox",
            "podbean",
            "playerfm",
            "player fm",
            "podcastrepublic",
            "podcast republic",
            "googlepodcasts",
            "google podcasts",
            "podurama",
            "podcastgo",
            "podcast go",
            "podkicker",
            "doggcatcher",
            "beyondpod",
            "overcast",
            "ivoox",
            "snipd",
            "fountain",
            "stitcher",
            "audiobookshelf",
            "spotify",
            "deezer",
            "audible",
            "storytel",
            "ubook",
            "tocalivros",
            "youtube music",
            "ytmusic",
            "ondacast",
        )
        private val PROTECTED_APP_PACKAGE_MARKERS = listOf(
            "de.danoeh.antennapod",
            "com.bambuna.podcastaddict",
            "au.com.shiftyjelly.pocketcasts",
            "fm.castbox",
            "com.podbean",
            "fm.player",
            "com.itunestoppodcastplayer",
            "com.spotify",
            "com.google.android.apps.podcasts",
            "com.audible",
            "com.storytel",
            "com.ubook",
            "com.tocalivros",
        )

        fun isProtectedAppDownload(nameOrPath: String, relativePath: String = ""): Boolean {
            val combined = "$relativePath\n$nameOrPath"
                .replace('\\', '/')
                .lowercase(Locale.US)
            if (combined.isBlank()) return false

            if (combined.contains("android/data/") ||
                combined.contains("android/data\n") ||
                combined.endsWith("android/data") ||
                combined.contains("android/media/") ||
                combined.contains("android/media\n") ||
                combined.endsWith("android/media") ||
                combined.contains("android/obb/") ||
                combined.contains("android/obb\n") ||
                combined.endsWith("android/obb")
            ) {
                return true
            }

            if (PROTECTED_APP_PACKAGE_MARKERS.any { combined.contains(it) }) {
                return true
            }

            val segments = combined.split('/', '\n')
                .map { it.trim() }
                .filter { it.isNotEmpty() }

            for (segment in segments) {
                if (segment.startsWith(".") && segment.length > 1) {
                    return true
                }
                if (segment in PROTECTED_APP_DIR_SEGMENTS) {
                    return true
                }
            }
            return false
        }

        fun isInsideManagedMediaFolder(relativePath: String): Boolean {
            val normalized = relativePath.replace('\\', '/').trim().trimEnd('/')
            if (!normalized.contains('/')) return false
            val parentSegments = normalized.substringBeforeLast('/')
                .split('/')
                .map { it.trim().lowercase(Locale.US) }
                .filter { it.isNotEmpty() }
            return parentSegments.any { it in MANAGED_SYSTEM_MEDIA_DIRS }
        }

        fun isProtectedFromAutoOrganize(track: EpisodeItem): Boolean {
            if (isProtectedAppDownload(track.title, track.relativePath) ||
                isProtectedAppDownload(track.audioUrl, track.podcastTitle)
            ) {
                return true
            }
            if (!track.feedUrl.startsWith("device://")) {
                return true
            }
            if (!track.isShortAudio && track.feedUrl == DEVICE_PODCAST_FEED_KEY) {
                return true
            }
            return isInsideManagedMediaFolder(track.relativePath)
        }

        fun extractTreeRelativeDir(treeRootId: String): String {
            return treeRootId
                .substringAfter(':', treeRootId)
                .replace('\\', '/')
                .trim()
                .trim('/')
                .lowercase(Locale.US)
        }

        fun isAlreadyInTargetDirectory(trackRelativePath: String, targetRelDir: String): Boolean {
            if (targetRelDir.isBlank()) return false
            val normalized = trackRelativePath.replace('\\', '/').trim().trim('/')
            if (!normalized.contains('/')) return false
            val parentDir = normalized.substringBeforeLast('/').lowercase(Locale.US)
            return parentDir == targetRelDir || parentDir.endsWith("/$targetRelDir")
        }

        fun classifyDuration(durationMs: Long): AudioDurationCategory {
            return if (durationMs >= SHORT_AUDIO_THRESHOLD_MS) {
                AudioDurationCategory.PODCAST_LONG
            } else {
                AudioDurationCategory.MUSIC_SHORT
            }
        }

        fun classifyDeviceTrack(
            durationMs: Long,
            displayName: String,
            relativePath: String,
            title: String,
            album: String,
            folderLongCount: Int = 1,
        ): AudioDurationCategory {
            if (durationMs < SHORT_AUDIO_THRESHOLD_MS) {
                return AudioDurationCategory.MUSIC_SHORT
            }

            val ext = displayName.substringAfterLast('.', "").lowercase(Locale.US)
            if (ext in AUDIOBOOK_EXT_SET) {
                return AudioDurationCategory.AUDIOBOOK_LONG
            }

            val combined = "$relativePath $displayName $title $album".lowercase(Locale.US)
            val hasPodcastHint = PODCAST_KEYWORDS.any { combined.contains(it) }
            if (hasPodcastHint) {
                return AudioDurationCategory.PODCAST_LONG
            }

            val hasAudiobookHint = AUDIOBOOK_KEYWORDS.any { combined.contains(it) }
            if (hasAudiobookHint) {
                return AudioDurationCategory.AUDIOBOOK_LONG
            }

            val parentFolder = relativePath.substringBeforeLast('/', "").substringAfterLast('/').lowercase(Locale.US)
            if (folderLongCount >= 2 && parentFolder.isNotBlank() && parentFolder !in GENERIC_FOLDER_NAMES) {
                return AudioDurationCategory.AUDIOBOOK_LONG
            }

            if (durationMs >= AUDIOBOOK_LONG_DURATION_MS) {
                return AudioDurationCategory.AUDIOBOOK_LONG
            }

            return AudioDurationCategory.PODCAST_LONG
        }

        fun hasAudioScanPermission(context: Context): Boolean {
            val perm = requiredAudioScanPermission()
            return ContextCompat.checkSelfPermission(context, perm) == PackageManager.PERMISSION_GRANTED
        }

        fun requiredAudioScanPermission(): String {
            return if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                Manifest.permission.READ_MEDIA_AUDIO
            } else {
                Manifest.permission.READ_EXTERNAL_STORAGE
            }
        }
    }
}
