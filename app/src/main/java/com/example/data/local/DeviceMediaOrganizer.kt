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
import androidx.core.content.ContextCompat
import com.example.data.model.DEVICE_MUSIC_FEED_KEY
import com.example.data.model.DEVICE_PODCAST_FEED_KEY
import com.example.data.model.EpisodeItem
import com.example.data.model.SHORT_AUDIO_THRESHOLD_MS
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.File
import java.util.Locale

enum class AudioDurationCategory {
    PODCAST_LONG,
    MUSIC_SHORT,
}

data class ScannedDeviceAudioResult(
    val tracks: List<EpisodeItem>,
    val excludedWhatsAppCount: Int,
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
    val skippedAlreadyThereCount: Int = 0,
    val copiedOnlyCount: Int = 0,
    val failedCount: Int = 0,
)

class DeviceMediaOrganizer(
    private val context: Context,
) {
    suspend fun scanDeviceAudio(
        existingTracksById: Map<String, EpisodeEntity>,
    ): ScannedDeviceAudioResult = withContext(Dispatchers.IO) {
        val resolver = context.contentResolver
        val tracks = mutableListOf<EpisodeItem>()
        var excludedWhatsApp = 0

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

            while (cursor.moveToNext() && tracks.size < 2000) {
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

                val trackId = "ms_$mediaId"
                val existing = existingTracksById[trackId]
                val contentUri = ContentUris.withAppendedId(
                    MediaStore.Audio.Media.EXTERNAL_CONTENT_URI,
                    mediaId,
                ).toString()

                val category = classifyDuration(durationMs)
                val isShort = category == AudioDurationCategory.MUSIC_SHORT
                val folderName = extractFolderLabel(rawPath, isShort)
                val cleanTitle = rawTitle.trim().ifBlank {
                    displayName.substringBeforeLast('.').ifBlank { "Áudio $mediaId" }
                }
                val cleanArtist = rawArtist.trim().takeUnless {
                    it.equals("<unknown>", ignoreCase = true) || it.equals("unknown", ignoreCase = true)
                }.orEmpty()
                val cleanAlbum = rawAlbum.trim().takeUnless {
                    it.equals("<unknown>", ignoreCase = true) || it.equals("unknown", ignoreCase = true)
                }.orEmpty()

                val albumArtUri = if (albumId > 0L) {
                    val candidateUri = ContentUris.withAppendedId(
                        Uri.parse("content://media/external/audio/albumart"),
                        albumId,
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
                    } else if (normalizedRelPath.isNotBlank()) {
                        append(normalizedRelPath)
                    } else {
                        append(if (isShort) "Música do aparelho" else "Áudio longo do aparelho")
                    }
                }

                val existingArt = existing?.artworkUrl.orEmpty()
                val validExistingArt = if (existingArt.startsWith("content://media/external/audio/albumart")) {
                    if (hasReadableMediaArtwork(resolver, Uri.parse(existingArt))) existingArt else ""
                } else {
                    existingArt
                }
                val resolvedArtwork = validExistingArt.ifBlank { albumArtUri }
                val resolvedFeedKey = if (isShort) DEVICE_MUSIC_FEED_KEY else DEVICE_PODCAST_FEED_KEY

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
                        publishedEpochMs = dateModSec * 1000L,
                        durationMs = durationMs,
                        positionMs = existing?.positionMs ?: 0L,
                        isCompleted = existing?.isCompleted ?: false,
                        queuedOrder = existing?.queuedOrder,
                        lastPlayedAt = existing?.lastPlayedAt ?: 0L,
                        isLocal = true,
                        trackNumber = tracks.size + 1,
                        isShortAudio = isShort,
                        isFavorite = existing?.isFavorite ?: false,
                        relativePath = normalizedRelPath.ifBlank { displayName },
                    )
                )
            }
        }

        ScannedDeviceAudioResult(
            tracks = tracks,
            excludedWhatsAppCount = excludedWhatsApp,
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
    ): MoveFilesResult = withContext(Dispatchers.IO) {
        val resolver = context.contentResolver
        val targetRootId = DocumentsContract.getTreeDocumentId(targetTreeUri)
        val targetDirDocUri = DocumentsContract.buildDocumentUriUsingTree(targetTreeUri, targetRootId)
        val existingDestNames = queryChildDisplayNames(targetTreeUri, targetRootId).toMutableSet()

        val moved = mutableListOf<MovedTrackInfo>()
        val pendingDeleteUris = mutableListOf<Uri>()
        var skippedAlreadyThere = 0
        var copiedOnlyCount = 0
        var failedCount = 0

        for (track in tracks) {
            try {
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
                            existingDestNames.add(sourceFileName.lowercase(Locale.US))
                            continue
                        }
                    }
                }

                // Fallback: copy stream into destination SAF document + delete source
                val uniqueName = makeUniqueFileName(sourceFileName, existingDestNames)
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

                existingDestNames.add(uniqueName.lowercase(Locale.US))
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

        val deleteIntentSender: IntentSender? = if (pendingDeleteUris.isNotEmpty()) {
            createMediaStoreDeleteIntentSender(pendingDeleteUris)
        } else {
            null
        }

        MoveFilesResult(
            movedTracks = moved,
            pendingDeleteIntentSender = deleteIntentSender,
            skippedAlreadyThereCount = skippedAlreadyThere,
            copiedOnlyCount = copiedOnlyCount,
            failedCount = failedCount,
        )
    }

    private fun createMediaStoreDeleteIntentSender(uris: List<Uri>): IntentSender? {
        if (uris.isEmpty()) return null
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
            return try {
                MediaStore.createDeleteRequest(context.contentResolver, uris).intentSender
            } catch (_: Exception) {
                null
            }
        }
        if (Build.VERSION.SDK_INT == Build.VERSION_CODES.Q) {
            for (uri in uris) {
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

    private fun queryChildDisplayNames(treeUri: Uri, rootDocId: String): Set<String> {
        val names = mutableSetOf<String>()
        val childrenUri = DocumentsContract.buildChildDocumentsUriUsingTree(treeUri, rootDocId)
        try {
            context.contentResolver.query(
                childrenUri,
                arrayOf(DocumentsContract.Document.COLUMN_DISPLAY_NAME),
                null,
                null,
                null,
            )?.use { cursor ->
                val idx = cursor.getColumnIndex(DocumentsContract.Document.COLUMN_DISPLAY_NAME)
                while (cursor.moveToNext()) {
                    if (idx >= 0 && !cursor.isNull(idx)) {
                        names.add(cursor.getString(idx).lowercase(Locale.US))
                    }
                }
            }
        } catch (_: Exception) {
        }
        return names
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

    private fun extractFolderLabel(rawPath: String, isShort: Boolean): String {
        val trimmed = rawPath.trim().trimEnd('/')
        val segment = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            trimmed.substringAfterLast('/').ifBlank { trimmed }
        } else {
            File(trimmed).parentFile?.name.orEmpty()
        }
        return segment.ifBlank {
            if (isShort) "Músicas do Aparelho" else "Podcasts (10+ min)"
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
        fun classifyDuration(durationMs: Long): AudioDurationCategory {
            return if (durationMs >= SHORT_AUDIO_THRESHOLD_MS) {
                AudioDurationCategory.PODCAST_LONG
            } else {
                AudioDurationCategory.MUSIC_SHORT
            }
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
