package com.example.data.local

import android.content.Context
import androidx.room.Dao
import androidx.room.Database
import androidx.room.Entity
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.PrimaryKey
import androidx.room.Query
import androidx.room.Room
import androidx.room.RoomDatabase
import androidx.room.Transaction
import androidx.room.migration.Migration
import androidx.sqlite.db.SupportSQLiteDatabase
import com.example.data.model.EpisodeItem
import com.example.data.model.LocalFolderBook
import com.example.data.model.PlaylistItem
import com.example.data.model.PodcastShow
import kotlinx.coroutines.flow.Flow

@Entity(tableName = "podcasts")
data class PodcastEntity(
    @PrimaryKey val feedUrl: String,
    val title: String,
    val author: String,
    val description: String,
    val artworkUrl: String,
    val genre: String,
    val isSubscribed: Boolean,
    val updatedAt: Long = System.currentTimeMillis(),
    val isFavorite: Boolean = false,
)

@Entity(tableName = "episodes")
data class EpisodeEntity(
    @PrimaryKey val id: String,
    val feedUrl: String,
    val podcastTitle: String,
    val podcastArtworkUrl: String,
    val title: String,
    val description: String,
    val audioUrl: String,
    val artworkUrl: String,
    val pubDate: String,
    val publishedEpochMs: Long,
    val durationMs: Long,
    val positionMs: Long = 0L,
    val isCompleted: Boolean = false,
    val queuedOrder: Int? = null,
    val lastPlayedAt: Long = 0L,
    val isLocal: Boolean = false,
    val trackNumber: Int = 0,
    val isShortAudio: Boolean = false,
    val isFavorite: Boolean = false,
    val relativePath: String = "",
)

@Entity(tableName = "local_folders")
data class LocalFolderEntity(
    @PrimaryKey val treeUri: String,
    val title: String,
    val author: String,
    val coverUri: String,
    val trackCount: Int,
    val audiobookTrackCount: Int = trackCount,
    val shortTrackCount: Int = 0,
    val totalDurationMs: Long,
    val lastTrackId: String? = null,
    val lastTrackTitle: String? = null,
    val lastPlayedAt: Long = 0L,
    val addedAt: Long = System.currentTimeMillis(),
    val isFavorite: Boolean = false,
)

@Entity(tableName = "playlists")
data class PlaylistEntity(
    @PrimaryKey val id: String,
    val name: String,
    val description: String = "",
    val coverUri: String = "",
    val createdAt: Long = System.currentTimeMillis(),
    val updatedAt: Long = System.currentTimeMillis(),
)

@Entity(
    tableName = "playlist_tracks",
    primaryKeys = ["playlistId", "episodeId"],
)
data class PlaylistTrackEntity(
    val playlistId: String,
    val episodeId: String,
    val sortOrder: Int = 0,
    val addedAt: Long = System.currentTimeMillis(),
)

data class PlaylistSummaryRow(
    val id: String,
    val name: String,
    val description: String,
    val coverUri: String,
    val createdAt: Long,
    val updatedAt: Long,
    val trackCount: Int,
    val totalDurationMs: Long,
)

fun PodcastEntity.toDomain(): PodcastShow = PodcastShow(
    feedUrl = feedUrl,
    title = title,
    author = author,
    description = description,
    artworkUrl = artworkUrl,
    genre = genre,
    isSubscribed = isSubscribed,
    isFavorite = isFavorite,
)

fun PodcastShow.toEntity(subscribed: Boolean = isSubscribed): PodcastEntity = PodcastEntity(
    feedUrl = feedUrl,
    title = title,
    author = author,
    description = description,
    artworkUrl = artworkUrl,
    genre = genre,
    isSubscribed = subscribed,
    isFavorite = isFavorite,
)

fun EpisodeEntity.toDomain(): EpisodeItem = EpisodeItem(
    id = id,
    feedUrl = feedUrl,
    podcastTitle = podcastTitle,
    podcastArtworkUrl = podcastArtworkUrl,
    title = title,
    description = description,
    audioUrl = audioUrl,
    artworkUrl = artworkUrl,
    pubDate = pubDate,
    publishedEpochMs = publishedEpochMs,
    durationMs = durationMs,
    // Audio < 10 min: posicao salva antiga e ignorada (sempre comeca do inicio).
    positionMs = if (durationMs in 1L until 600_000L) 0L else positionMs,
    isCompleted = isCompleted,
    queuedOrder = queuedOrder,
    lastPlayedAt = lastPlayedAt,
    isLocal = isLocal,
    trackNumber = trackNumber,
    isShortAudio = isShortAudio,
    isFavorite = isFavorite,
    relativePath = relativePath,
)

fun EpisodeItem.toEntity(): EpisodeEntity = EpisodeEntity(
    id = id,
    feedUrl = feedUrl,
    podcastTitle = podcastTitle,
    podcastArtworkUrl = podcastArtworkUrl,
    title = title,
    description = description,
    audioUrl = audioUrl,
    artworkUrl = artworkUrl,
    pubDate = pubDate,
    publishedEpochMs = publishedEpochMs,
    durationMs = durationMs,
    positionMs = if (savesPlaybackPosition) positionMs else 0L,
    isCompleted = isCompleted,
    queuedOrder = queuedOrder,
    lastPlayedAt = lastPlayedAt,
    isLocal = isLocal,
    trackNumber = trackNumber,
    isShortAudio = isShortAudio,
    isFavorite = isFavorite,
    relativePath = relativePath,
)

fun LocalFolderEntity.toDomain(): LocalFolderBook = LocalFolderBook(
    treeUri = treeUri,
    title = title,
    author = author,
    coverUri = coverUri,
    trackCount = trackCount,
    audiobookTrackCount = audiobookTrackCount,
    shortTrackCount = shortTrackCount,
    totalDurationMs = totalDurationMs,
    lastTrackId = lastTrackId,
    lastTrackTitle = lastTrackTitle,
    lastPlayedAt = lastPlayedAt,
    addedAt = addedAt,
    isFavorite = isFavorite,
)

fun LocalFolderBook.toEntity(): LocalFolderEntity = LocalFolderEntity(
    treeUri = treeUri,
    title = title,
    author = author,
    coverUri = coverUri,
    trackCount = trackCount,
    audiobookTrackCount = audiobookTrackCount,
    shortTrackCount = shortTrackCount,
    totalDurationMs = totalDurationMs,
    lastTrackId = lastTrackId,
    lastTrackTitle = lastTrackTitle,
    lastPlayedAt = lastPlayedAt,
    addedAt = addedAt,
    isFavorite = isFavorite,
)

fun PlaylistSummaryRow.toDomain(): PlaylistItem = PlaylistItem(
    id = id,
    name = name,
    description = description,
    coverUri = coverUri,
    trackCount = trackCount,
    totalDurationMs = totalDurationMs,
    createdAt = createdAt,
    updatedAt = updatedAt,
)

@Dao
interface PodcastDao {
    @Query("SELECT * FROM podcasts WHERE isSubscribed = 1 ORDER BY updatedAt DESC")
    fun observeSubscribedPodcasts(): Flow<List<PodcastEntity>>

    @Query("SELECT * FROM podcasts")
    fun observeAllPodcasts(): Flow<List<PodcastEntity>>

    @Query("SELECT * FROM podcasts WHERE feedUrl = :feedUrl LIMIT 1")
    suspend fun getPodcastByFeed(feedUrl: String): PodcastEntity?

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsertPodcast(podcast: PodcastEntity)

    @Query("UPDATE podcasts SET isSubscribed = :subscribed, updatedAt = :updatedAt WHERE feedUrl = :feedUrl")
    suspend fun updateSubscription(feedUrl: String, subscribed: Boolean, updatedAt: Long = System.currentTimeMillis())

    @Query(
        "SELECT * FROM episodes WHERE feedUrl = :feedUrl " +
            "ORDER BY CASE WHEN isLocal = 1 THEN trackNumber ELSE 0 END ASC, publishedEpochMs DESC"
    )
    fun observeEpisodesForFeed(feedUrl: String): Flow<List<EpisodeEntity>>

    @Query("SELECT * FROM episodes WHERE feedUrl = :feedUrl")
    suspend fun getEpisodesForFeed(feedUrl: String): List<EpisodeEntity>

    @Query("SELECT * FROM episodes WHERE id = :episodeId LIMIT 1")
    suspend fun getEpisodeById(episodeId: String): EpisodeEntity?

    @Query("SELECT * FROM episodes WHERE positionMs > 3000 AND isCompleted = 0 AND durationMs >= 600000 ORDER BY lastPlayedAt DESC LIMIT 15")
    fun observeInProgressEpisodes(): Flow<List<EpisodeEntity>>

    @Query("SELECT * FROM episodes WHERE queuedOrder IS NOT NULL ORDER BY queuedOrder ASC")
    fun observeQueuedEpisodes(): Flow<List<EpisodeEntity>>

    @Query("SELECT COALESCE(MAX(queuedOrder), 0) FROM episodes")
    suspend fun getMaxQueueOrder(): Int

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsertEpisodes(episodes: List<EpisodeEntity>)

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsertEpisode(episode: EpisodeEntity)

    @Query("DELETE FROM episodes WHERE feedUrl = :feedUrl")
    suspend fun deleteEpisodesForFeed(feedUrl: String)

    @Query("DELETE FROM episodes WHERE id = :episodeId")
    suspend fun deleteEpisodeById(episodeId: String)

    @Query(
        "UPDATE episodes SET positionMs = :positionMs, durationMs = CASE WHEN :durationMs > 0 THEN :durationMs ELSE durationMs END, " +
            "isCompleted = :completed, lastPlayedAt = :lastPlayedAt WHERE id = :episodeId"
    )
    suspend fun updatePlaybackProgress(
        episodeId: String,
        positionMs: Long,
        durationMs: Long,
        completed: Boolean,
        lastPlayedAt: Long,
    )

    @Query("UPDATE episodes SET queuedOrder = :order WHERE id = :episodeId")
    suspend fun updateQueueOrder(episodeId: String, order: Int?)

    @Query("SELECT * FROM local_folders ORDER BY CASE WHEN lastPlayedAt > 0 THEN lastPlayedAt ELSE addedAt END DESC")
    fun observeLocalFolders(): Flow<List<LocalFolderEntity>>

    @Query("SELECT * FROM local_folders")
    suspend fun getAllLocalFolders(): List<LocalFolderEntity>

    @Query("SELECT * FROM local_folders WHERE treeUri = :treeUri LIMIT 1")
    suspend fun getLocalFolder(treeUri: String): LocalFolderEntity?

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsertLocalFolder(folder: LocalFolderEntity)

    @Transaction
    suspend fun replaceLocalFolderAndTracks(folder: LocalFolderEntity, tracks: List<EpisodeEntity>) {
        upsertLocalFolder(folder)
        deleteEpisodesForFeed(folder.treeUri)
        upsertEpisodes(tracks)
    }

    @Query("DELETE FROM local_folders WHERE treeUri = :treeUri")
    suspend fun deleteLocalFolder(treeUri: String)

    @Query("UPDATE local_folders SET lastTrackId = :lastTrackId, lastTrackTitle = :lastTrackTitle, lastPlayedAt = :lastPlayedAt WHERE treeUri = :treeUri")
    suspend fun updateFolderResumeState(
        treeUri: String,
        lastTrackId: String,
        lastTrackTitle: String,
        lastPlayedAt: Long,
    )

    @Query("SELECT * FROM episodes WHERE lastPlayedAt > 0 ORDER BY lastPlayedAt DESC LIMIT 1")
    suspend fun getMostRecentPlayedEpisode(): EpisodeEntity?

    @Query("SELECT * FROM episodes WHERE isLocal = 1 AND isShortAudio = 0 AND lastPlayedAt > 0 ORDER BY lastPlayedAt DESC LIMIT 1")
    fun observeMostRecentLocalAudiobookTrack(): Flow<EpisodeEntity?>

    @Query("SELECT * FROM episodes WHERE isLocal = 1 AND isShortAudio = 1 AND feedUrl = 'device://scanned_music' ORDER BY trackNumber ASC, title ASC")
    fun observeAllLocalShortTracks(): Flow<List<EpisodeEntity>>

    @Query("SELECT * FROM episodes WHERE isLocal = 1 AND isShortAudio = 0 AND feedUrl = 'device://scanned_audiobooks' ORDER BY publishedEpochMs DESC, trackNumber ASC, title ASC")
    fun observeAllLocalAudiobookTracks(): Flow<List<EpisodeEntity>>

    @Query("SELECT * FROM episodes WHERE isLocal = 1 AND isShortAudio = 0 AND feedUrl = 'device://scanned_podcasts' ORDER BY publishedEpochMs DESC, trackNumber ASC, title ASC")
    fun observeAllLocalPodcastTracks(): Flow<List<EpisodeEntity>>

    @Query("SELECT * FROM episodes WHERE isLocal = 1 AND isShortAudio = 0 AND feedUrl IN ('device://scanned_podcasts', 'device://scanned_audiobooks') ORDER BY publishedEpochMs DESC, trackNumber ASC, title ASC")
    fun observeAllLocalLongTracks(): Flow<List<EpisodeEntity>>

    @Query("SELECT * FROM episodes WHERE isLocal = 1 ORDER BY isShortAudio ASC, trackNumber ASC, title ASC")
    fun observeAllLocalTracks(): Flow<List<EpisodeEntity>>

    @Query("SELECT * FROM episodes WHERE isLocal = 1")
    suspend fun getAllLocalTracksList(): List<EpisodeEntity>

    @Query(
        "SELECT * FROM episodes WHERE feedUrl = :feedUrl AND isLocal = 1 AND isShortAudio = :isShortAudio AND trackNumber > :currentTrackNumber " +
            "ORDER BY trackNumber ASC LIMIT 1"
    )
    suspend fun getNextLocalTrack(feedUrl: String, isShortAudio: Boolean, currentTrackNumber: Int): EpisodeEntity?

    @Query("SELECT * FROM podcasts WHERE isSubscribed = 1")
    suspend fun getSubscribedPodcastsList(): List<PodcastEntity>

    @Query("SELECT * FROM episodes WHERE isLocal = 1 AND isShortAudio = 1")
    suspend fun getAllLocalShortTracksList(): List<EpisodeEntity>

    @Query("UPDATE local_folders SET coverUri = :coverUri WHERE treeUri = :treeUri")
    suspend fun updateLocalFolderCover(treeUri: String, coverUri: String)

    @Query("UPDATE episodes SET podcastArtworkUrl = :artworkUrl, artworkUrl = CASE WHEN artworkUrl = '' THEN :artworkUrl ELSE artworkUrl END WHERE feedUrl = :feedUrl")
    suspend fun updateEpisodesArtworkForFeed(feedUrl: String, artworkUrl: String)

    @Query("UPDATE episodes SET podcastArtworkUrl = :artworkUrl, artworkUrl = :artworkUrl WHERE feedUrl = :feedUrl")
    suspend fun overrideEpisodesArtworkForFeed(feedUrl: String, artworkUrl: String)

    @Query("UPDATE episodes SET artworkUrl = :artworkUrl WHERE id = :episodeId")
    suspend fun updateEpisodeArtwork(episodeId: String, artworkUrl: String)

    @Query("UPDATE podcasts SET artworkUrl = :artworkUrl WHERE feedUrl = :feedUrl")
    suspend fun updatePodcastArtwork(feedUrl: String, artworkUrl: String)

    // Favorites
    @Query("SELECT * FROM episodes WHERE isFavorite = 1 ORDER BY lastPlayedAt DESC, title ASC")
    fun observeFavoriteEpisodes(): Flow<List<EpisodeEntity>>

    @Query("SELECT * FROM podcasts WHERE isFavorite = 1 ORDER BY title ASC")
    fun observeFavoritePodcasts(): Flow<List<PodcastEntity>>

    @Query("SELECT * FROM local_folders WHERE isFavorite = 1 ORDER BY title ASC")
    fun observeFavoriteFolders(): Flow<List<LocalFolderEntity>>

    @Query("UPDATE episodes SET isFavorite = :favorite WHERE id = :episodeId")
    suspend fun updateEpisodeFavorite(episodeId: String, favorite: Boolean)

    @Query("UPDATE podcasts SET isFavorite = :favorite WHERE feedUrl = :feedUrl")
    suspend fun updatePodcastFavorite(feedUrl: String, favorite: Boolean)

    @Query("UPDATE local_folders SET isFavorite = :favorite WHERE treeUri = :treeUri")
    suspend fun updateLocalFolderFavorite(treeUri: String, favorite: Boolean)

    // Playlists
    @Query(
        "SELECT p.id, p.name, p.description, p.coverUri, p.createdAt, p.updatedAt, " +
            "COUNT(e.id) AS trackCount, COALESCE(SUM(e.durationMs), 0) AS totalDurationMs " +
            "FROM playlists p " +
            "LEFT JOIN playlist_tracks pt ON p.id = pt.playlistId " +
            "LEFT JOIN episodes e ON pt.episodeId = e.id " +
            "GROUP BY p.id " +
            "ORDER BY p.updatedAt DESC"
    )
    fun observePlaylists(): Flow<List<PlaylistSummaryRow>>

    @Query(
        "SELECT e.* FROM episodes e " +
            "INNER JOIN playlist_tracks pt ON e.id = pt.episodeId " +
            "WHERE pt.playlistId = :playlistId " +
            "ORDER BY pt.sortOrder ASC, pt.addedAt ASC"
    )
    fun observeTracksForPlaylist(playlistId: String): Flow<List<EpisodeEntity>>

    @Query(
        "SELECT e.* FROM episodes e " +
            "INNER JOIN playlist_tracks pt ON e.id = pt.episodeId " +
            "WHERE pt.playlistId = :playlistId " +
            "ORDER BY pt.sortOrder ASC, pt.addedAt ASC"
    )
    suspend fun getTracksForPlaylist(playlistId: String): List<EpisodeEntity>

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsertPlaylist(playlist: PlaylistEntity)

    @Query("UPDATE playlists SET name = :name, description = :description, updatedAt = :updatedAt WHERE id = :playlistId")
    suspend fun renamePlaylist(playlistId: String, name: String, description: String, updatedAt: Long = System.currentTimeMillis())

    @Query("UPDATE playlists SET coverUri = :coverUri, updatedAt = :updatedAt WHERE id = :playlistId AND coverUri = ''")
    suspend fun setPlaylistCoverIfBlank(playlistId: String, coverUri: String, updatedAt: Long = System.currentTimeMillis())

    @Query("DELETE FROM playlists WHERE id = :playlistId")
    suspend fun deletePlaylist(playlistId: String)

    @Query("DELETE FROM playlist_tracks WHERE playlistId = :playlistId")
    suspend fun deleteTracksForPlaylist(playlistId: String)

    @Query("SELECT COALESCE(MAX(sortOrder), 0) FROM playlist_tracks WHERE playlistId = :playlistId")
    suspend fun getMaxPlaylistSortOrder(playlistId: String): Int

    @Insert(onConflict = OnConflictStrategy.IGNORE)
    suspend fun insertPlaylistTrack(entry: PlaylistTrackEntity)

    @Query("DELETE FROM playlist_tracks WHERE playlistId = :playlistId AND episodeId = :episodeId")
    suspend fun removeTrackFromPlaylist(playlistId: String, episodeId: String)

    @Query("UPDATE playlist_tracks SET episodeId = :newEpisodeId WHERE episodeId = :oldEpisodeId")
    suspend fun rebindPlaylistEpisodeId(oldEpisodeId: String, newEpisodeId: String)

    @Query("UPDATE episodes SET audioUrl = :newAudioUrl, feedUrl = :newFeedUrl, relativePath = :newRelativePath, podcastTitle = :newPodcastTitle WHERE id = :episodeId")
    suspend fun updateMovedEpisodeLocation(
        episodeId: String,
        newAudioUrl: String,
        newFeedUrl: String,
        newRelativePath: String,
        newPodcastTitle: String,
    )

    @Query("UPDATE episodes SET feedUrl = :feedUrl WHERE id = :episodeId")
    suspend fun updateEpisodeFeedUrl(episodeId: String, feedUrl: String)
}

@Database(
    entities = [
        PodcastEntity::class,
        EpisodeEntity::class,
        LocalFolderEntity::class,
        PlaylistEntity::class,
        PlaylistTrackEntity::class,
    ],
    version = 4,
    exportSchema = false,
)
abstract class PodcastDatabase : RoomDatabase() {
    abstract fun podcastDao(): PodcastDao

    companion object {
        @Volatile
        private var instance: PodcastDatabase? = null

        private val MIGRATION_3_4 = object : Migration(3, 4) {
            override fun migrate(db: SupportSQLiteDatabase) {
                db.execSQL("ALTER TABLE podcasts ADD COLUMN isFavorite INTEGER NOT NULL DEFAULT 0")
                db.execSQL("ALTER TABLE episodes ADD COLUMN isFavorite INTEGER NOT NULL DEFAULT 0")
                db.execSQL("ALTER TABLE episodes ADD COLUMN relativePath TEXT NOT NULL DEFAULT ''")
                db.execSQL("ALTER TABLE local_folders ADD COLUMN isFavorite INTEGER NOT NULL DEFAULT 0")
                db.execSQL(
                    """
                    CREATE TABLE IF NOT EXISTS `playlists` (
                        `id` TEXT NOT NULL,
                        `name` TEXT NOT NULL,
                        `description` TEXT NOT NULL,
                        `coverUri` TEXT NOT NULL,
                        `createdAt` INTEGER NOT NULL,
                        `updatedAt` INTEGER NOT NULL,
                        PRIMARY KEY(`id`)
                    )
                    """.trimIndent()
                )
                db.execSQL(
                    """
                    CREATE TABLE IF NOT EXISTS `playlist_tracks` (
                        `playlistId` TEXT NOT NULL,
                        `episodeId` TEXT NOT NULL,
                        `sortOrder` INTEGER NOT NULL,
                        `addedAt` INTEGER NOT NULL,
                        PRIMARY KEY(`playlistId`, `episodeId`)
                    )
                    """.trimIndent()
                )
            }
        }

        fun getInstance(context: Context): PodcastDatabase {
            return instance ?: synchronized(this) {
                instance ?: Room.databaseBuilder(
                    context.applicationContext,
                    PodcastDatabase::class.java,
                    "ondacast_db",
                )
                    .addMigrations(MIGRATION_3_4)
                    .fallbackToDestructiveMigration(dropAllTables = true)
                    .build()
                    .also { instance = it }
            }
        }
    }
}
