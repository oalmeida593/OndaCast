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
import com.example.data.model.EpisodeItem
import com.example.data.model.LocalFolderBook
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
)

fun PodcastEntity.toDomain(): PodcastShow = PodcastShow(
    feedUrl = feedUrl,
    title = title,
    author = author,
    description = description,
    artworkUrl = artworkUrl,
    genre = genre,
    isSubscribed = isSubscribed,
)

fun PodcastShow.toEntity(subscribed: Boolean = isSubscribed): PodcastEntity = PodcastEntity(
    feedUrl = feedUrl,
    title = title,
    author = author,
    description = description,
    artworkUrl = artworkUrl,
    genre = genre,
    isSubscribed = subscribed,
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
    positionMs = positionMs,
    isCompleted = isCompleted,
    queuedOrder = queuedOrder,
    lastPlayedAt = lastPlayedAt,
    isLocal = isLocal,
    trackNumber = trackNumber,
    isShortAudio = isShortAudio,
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
    positionMs = positionMs,
    isCompleted = isCompleted,
    queuedOrder = queuedOrder,
    lastPlayedAt = lastPlayedAt,
    isLocal = isLocal,
    trackNumber = trackNumber,
    isShortAudio = isShortAudio,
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

    @Query("SELECT * FROM episodes WHERE positionMs > 3000 AND isCompleted = 0 ORDER BY lastPlayedAt DESC LIMIT 15")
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

    @Query("SELECT * FROM episodes WHERE isLocal = 1 AND isShortAudio = 1 ORDER BY trackNumber ASC, title ASC")
    fun observeAllLocalShortTracks(): Flow<List<EpisodeEntity>>

    @Query(
        "SELECT * FROM episodes WHERE feedUrl = :feedUrl AND isLocal = 1 AND isShortAudio = :isShortAudio AND trackNumber > :currentTrackNumber " +
            "ORDER BY trackNumber ASC LIMIT 1"
    )
    suspend fun getNextLocalTrack(feedUrl: String, isShortAudio: Boolean, currentTrackNumber: Int): EpisodeEntity?
}

@Database(
    entities = [PodcastEntity::class, EpisodeEntity::class, LocalFolderEntity::class],
    version = 3,
    exportSchema = false,
)
abstract class PodcastDatabase : RoomDatabase() {
    abstract fun podcastDao(): PodcastDao

    companion object {
        @Volatile
        private var instance: PodcastDatabase? = null

        fun getInstance(context: Context): PodcastDatabase {
            return instance ?: synchronized(this) {
                instance ?: Room.databaseBuilder(
                    context.applicationContext,
                    PodcastDatabase::class.java,
                    "ondacast_db",
                )
                    .fallbackToDestructiveMigration(dropAllTables = true)
                    .build()
                    .also { instance = it }
            }
        }
    }
}
