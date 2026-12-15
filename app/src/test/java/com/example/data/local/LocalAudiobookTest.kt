package com.example.data.local

import android.content.Context
import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import com.example.data.PodcastRepository
import com.example.data.model.EpisodeItem
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.test.runTest
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36])
class LocalAudiobookTest {

    private lateinit var database: PodcastDatabase
    private lateinit var repository: PodcastRepository

    @Before
    fun setup() {
        val context = ApplicationProvider.getApplicationContext<Context>()
        database = Room.inMemoryDatabaseBuilder(context, PodcastDatabase::class.java)
            .allowMainThreadQueries()
            .build()
        repository = PodcastRepository(context, database.podcastDao())
    }

    @After
    fun tearDown() {
        database.close()
    }

    @Test
    fun `natural sorting places chapter 2 before chapter 10`() {
        val raw = listOf("Cap 10.mp3", "Cap 2.mp3", "Cap 1.mp3", "Cap 20.mp3")
        val sorted = raw.sortedWith { a, b -> LocalAudiobookScanner.naturalCompare(a, b) }
        assertEquals(listOf("Cap 1.mp3", "Cap 2.mp3", "Cap 10.mp3", "Cap 20.mp3"), sorted)
    }

    @Test
    fun `separates audio shorter than 10 minutes and preserves audiobook resume position`() = runTest {
        val dao = database.podcastDao()
        val folderUri = "content://com.android.externalstorage.documents/tree/primary%3AAudiobooks%2FDuna"

        dao.upsertLocalFolder(
            LocalFolderEntity(
                treeUri = folderUri,
                title = "Duna",
                author = "Frank Herbert",
                coverUri = "",
                trackCount = 3,
                audiobookTrackCount = 2,
                shortTrackCount = 1,
                totalDurationMs = 3_810_000L,
            )
        )

        val musicTrack = EpisodeItem(
            id = "music_1",
            feedUrl = folderUri,
            podcastTitle = "Duna",
            podcastArtworkUrl = "",
            title = "Trilha Sonora",
            description = "",
            audioUrl = "$folderUri/0",
            artworkUrl = "",
            pubDate = "Faixa 1 de 3",
            publishedEpochMs = 1L,
            durationMs = 210_000L, // 3m30s -> < 10 min
            isLocal = true,
            trackNumber = 1,
        )
        val chapter1 = EpisodeItem(
            id = "track_1",
            feedUrl = folderUri,
            podcastTitle = "Duna",
            podcastArtworkUrl = "",
            title = "Capítulo 1",
            description = "",
            audioUrl = "$folderUri/1",
            artworkUrl = "",
            pubDate = "Faixa 2 de 3",
            publishedEpochMs = 2L,
            durationMs = 1_800_000L, // 30m -> >= 10 min
            isLocal = true,
            trackNumber = 2,
        )
        val chapter2 = chapter1.copy(
            id = "track_2",
            title = "Capítulo 2",
            audioUrl = "$folderUri/2",
            pubDate = "Faixa 3 de 3",
            trackNumber = 3,
        )

        assertTrue(musicTrack.isShortAudio)
        assertFalse(chapter1.isShortAudio)

        dao.upsertEpisodes(listOf(musicTrack.toEntity(), chapter1.toEntity(), chapter2.toEntity()))

        // Stop in Chapter 2 at 12:34 (754,000 ms)
        repository.savePlaybackProgress(
            episode = chapter2,
            positionMs = 754_000L,
            durationMs = 1_800_000L,
            completed = false,
        )

        // Playing a <10 min music track should not overwrite the audiobook chapter resume marker
        repository.savePlaybackProgress(
            episode = musicTrack,
            positionMs = 45_000L,
            durationMs = 210_000L,
            completed = false,
        )

        val folder = dao.getLocalFolder(folderUri)!!.toDomain()
        assertEquals("track_2", folder.lastTrackId)
        assertEquals("Capítulo 2", folder.lastTrackTitle)

        val resumeTrack = repository.getResumeTrackForFolder(folder)!!
        assertEquals("track_2", resumeTrack.id)
        assertEquals(754_000L, resumeTrack.positionMs)

        val shortTracks = repository.observeAllLocalShortTracks().first()
        assertEquals(1, shortTracks.size)
        assertEquals("music_1", shortTracks.first().id)

        val recentAudiobook = repository.observeMostRecentLocalAudiobookTrack().first()!!
        assertEquals("track_2", recentAudiobook.id)
    }

    @Test
    fun `multiple subfolder entries coexist independently in library`() = runTest {
        val dao = database.podcastDao()
        val parentTree = "content://com.android.externalstorage.documents/tree/primary%3ABiblioteca"
        val sub1 = "$parentTree/document/primary%3ABiblioteca%2FLivro1"
        val sub2 = "$parentTree/document/primary%3ABiblioteca%2FLivro2"
        val sub3 = "$parentTree/document/primary%3ABiblioteca%2FLivro3"

        listOf(sub1 to "Livro 1", sub2 to "Livro 2", sub3 to "Livro 3").forEachIndexed { idx, (uri, title) ->
            dao.upsertLocalFolder(
                LocalFolderEntity(
                    treeUri = uri,
                    title = title,
                    author = "Autor $idx",
                    coverUri = "",
                    trackCount = 2,
                    audiobookTrackCount = 2,
                    shortTrackCount = 0,
                    totalDurationMs = 2_400_000L,
                    addedAt = 1_000L + idx,
                )
            )
        }

        val folders = repository.observeLocalFolders().first()
        assertEquals(3, folders.size)
        assertEquals(setOf("Livro 1", "Livro 2", "Livro 3"), folders.map { it.title }.toSet())

        val emptyBatch = repository.scanAndSaveLocalFoldersBatch(emptyList()) {}
        assertEquals(0, emptyBatch.total)
        assertEquals(0, emptyBatch.succeeded)
    }
}
