package com.example.data.local

import com.example.data.PodcastRepository
import com.example.data.model.DEVICE_AUDIOBOOK_FEED_KEY
import com.example.data.model.DEVICE_MUSIC_FEED_KEY
import com.example.data.model.DEVICE_PODCAST_FEED_KEY
import com.example.data.model.EpisodeItem
import com.example.data.model.SHORT_AUDIO_THRESHOLD_MS
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class DeviceMediaOrganizerTest {
    @Test
    fun whatsappAudioAndVoiceNotesAreExcluded() {
        assertTrue(
            LocalAudiobookScanner.isWhatsAppAudio(
                nameOrPath = "PTT-20260312-WA0014.opus",
                relativePath = "Android/media/com.whatsapp/WhatsApp/Media/WhatsApp Voice Notes/202611/PTT-20260312-WA0014.opus",
            )
        )
        assertTrue(
            LocalAudiobookScanner.isWhatsAppAudio(
                nameOrPath = "AUD-20250901-WA0002.mp3",
                relativePath = "Music/AUD-20250901-WA0002.mp3",
            )
        )
        assertTrue(
            LocalAudiobookScanner.isWhatsAppAudio(
                nameOrPath = "WhatsApp Audio",
                relativePath = "WhatsApp/Media/WhatsApp Audio/song.m4a",
            )
        )
        assertFalse(
            LocalAudiobookScanner.isWhatsAppAudio(
                nameOrPath = "Capitulo 01 - Duna.mp3",
                relativePath = "Audiobooks/Duna/Capitulo 01 - Duna.mp3",
            )
        )
        assertFalse(
            LocalAudiobookScanner.isWhatsAppAudio(
                nameOrPath = "Track 05.flac",
                relativePath = "Music/Albums/Track 05.flac",
            )
        )
    }

    @Test
    fun classifiesAudioByTenMinuteThreshold() {
        assertEquals(
            AudioDurationCategory.MUSIC_SHORT,
            DeviceMediaOrganizer.classifyDuration(durationMs = 3L * 60L * 1000L),
        )
        assertEquals(
            AudioDurationCategory.MUSIC_SHORT,
            DeviceMediaOrganizer.classifyDuration(durationMs = SHORT_AUDIO_THRESHOLD_MS - 1L),
        )
        assertEquals(
            AudioDurationCategory.PODCAST_LONG,
            DeviceMediaOrganizer.classifyDuration(durationMs = SHORT_AUDIO_THRESHOLD_MS),
        )
        assertEquals(
            AudioDurationCategory.PODCAST_LONG,
            DeviceMediaOrganizer.classifyDuration(durationMs = 45L * 60L * 1000L),
        )
    }

    @Test
    fun classifiesDeviceTracksIntoAudiobooksPodcastsAndMusic() {
        assertEquals(
            AudioDurationCategory.MUSIC_SHORT,
            DeviceMediaOrganizer.classifyDeviceTrack(
                durationMs = 4L * 60L * 1000L,
                displayName = "Faixa 1.mp3",
                relativePath = "Music/Faixa 1.mp3",
                title = "Faixa 1",
                album = "Album",
                folderLongCount = 1,
            )
        )
        assertEquals(
            AudioDurationCategory.AUDIOBOOK_LONG,
            DeviceMediaOrganizer.classifyDeviceTrack(
                durationMs = 20L * 60L * 1000L,
                displayName = "Capitulo 01.mp3",
                relativePath = "Audiobooks/Duna/Capitulo 01.mp3",
                title = "Capitulo 01",
                album = "Duna",
                folderLongCount = 1,
            )
        )
        assertEquals(
            AudioDurationCategory.AUDIOBOOK_LONG,
            DeviceMediaOrganizer.classifyDeviceTrack(
                durationMs = 18L * 60L * 1000L,
                displayName = "Parte 02.mp3",
                relativePath = "Books/O Hobbit/Parte 02.mp3",
                title = "Parte 02",
                album = "O Hobbit",
                folderLongCount = 4,
            )
        )
        assertEquals(
            AudioDurationCategory.AUDIOBOOK_LONG,
            DeviceMediaOrganizer.classifyDeviceTrack(
                durationMs = 55L * 60L * 1000L,
                displayName = "Historia Completa.mp3",
                relativePath = "Download/Historia Completa.mp3",
                title = "Historia Completa",
                album = "Download",
                folderLongCount = 1,
            )
        )
        assertEquals(
            AudioDurationCategory.PODCAST_LONG,
            DeviceMediaOrganizer.classifyDeviceTrack(
                durationMs = 25L * 60L * 1000L,
                displayName = "Podcast Tech Ep 42.mp3",
                relativePath = "Download/Podcast Tech Ep 42.mp3",
                title = "Episodio 42 - Tecnologia",
                album = "Download",
                folderLongCount = 3,
            )
        )
    }

    @Test
    fun protectsPodcastAppDownloadsAndAppManagedDirectories() {
        assertTrue(
            DeviceMediaOrganizer.isProtectedAppDownload(
                nameOrPath = "ep01.mp3",
                relativePath = "Android/data/com.bambuna.podcastaddict/files/podcast/ep01.mp3",
            )
        )
        assertTrue(
            DeviceMediaOrganizer.isProtectedAppDownload(
                nameOrPath = "ep02.mp3",
                relativePath = "Android/media/de.danoeh.antennapod/media/ep02.mp3",
            )
        )
        assertTrue(
            DeviceMediaOrganizer.isProtectedAppDownload(
                nameOrPath = "ep03.mp3",
                relativePath = "Download/AntennaPod/Show/ep03.mp3",
            )
        )
        assertTrue(
            DeviceMediaOrganizer.isProtectedAppDownload(
                nameOrPath = "ep04.mp3",
                relativePath = "PocketCasts/Show/ep04.mp3",
            )
        )
        assertTrue(
            DeviceMediaOrganizer.isProtectedAppDownload(
                nameOrPath = "ep05.mp3",
                relativePath = ".podcast_cache/ep05.mp3",
            )
        )
        assertFalse(
            DeviceMediaOrganizer.isProtectedAppDownload(
                nameOrPath = "Capitulo 01.mp3",
                relativePath = "Download/Duna/Capitulo 01.mp3",
            )
        )
        assertFalse(
            DeviceMediaOrganizer.isProtectedAppDownload(
                nameOrPath = "MeuPodcast.mp3",
                relativePath = "Podcasts/MeuPodcast.mp3",
            )
        )
    }

    @Test
    fun autoOrganizeDoesNotMovePodcastDownloadsOrAlreadyOrganizedFolders() {
        val base = EpisodeItem(
            id = "ms_1",
            feedUrl = DEVICE_PODCAST_FEED_KEY,
            podcastTitle = "Podcasts",
            podcastArtworkUrl = "",
            title = "Episodio 10",
            description = "",
            audioUrl = "content://media/external/audio/media/1",
            artworkUrl = "",
            pubDate = "",
            publishedEpochMs = 0L,
            durationMs = 25L * 60L * 1000L,
            isLocal = true,
            isShortAudio = false,
            relativePath = "Download/Episodio 10.mp3",
        )
        assertTrue(DeviceMediaOrganizer.isProtectedFromAutoOrganize(base))

        val inPodcastsDir = base.copy(
            feedUrl = DEVICE_AUDIOBOOK_FEED_KEY,
            relativePath = "Podcasts/ShowA/ep1.mp3",
        )
        assertTrue(DeviceMediaOrganizer.isProtectedFromAutoOrganize(inPodcastsDir))

        val safImported = base.copy(
            feedUrl = "content://com.android.externalstorage.documents/tree/primary%3ALivros",
            relativePath = "Duna/Capitulo 01.mp3",
        )
        assertTrue(DeviceMediaOrganizer.isProtectedFromAutoOrganize(safImported))

        val freeDownloadBook = base.copy(
            feedUrl = DEVICE_AUDIOBOOK_FEED_KEY,
            relativePath = "Download/Livro Completo.m4b",
        )
        assertFalse(DeviceMediaOrganizer.isProtectedFromAutoOrganize(freeDownloadBook))

        val freeDownloadMusic = base.copy(
            feedUrl = DEVICE_MUSIC_FEED_KEY,
            durationMs = 3L * 60L * 1000L,
            isShortAudio = true,
            relativePath = "Download/Musica.mp3",
        )
        assertFalse(DeviceMediaOrganizer.isProtectedFromAutoOrganize(freeDownloadMusic))
    }

    @Test
    fun detectsAlreadyInTargetDirectoryForMediaStoreAndLegacyPaths() {
        val targetRel = DeviceMediaOrganizer.extractTreeRelativeDir("primary:Music/OndaCast")
        assertEquals("music/ondacast", targetRel)

        assertTrue(
            DeviceMediaOrganizer.isAlreadyInTargetDirectory(
                trackRelativePath = "Music/OndaCast/faixa.mp3",
                targetRelDir = targetRel,
            )
        )
        assertTrue(
            DeviceMediaOrganizer.isAlreadyInTargetDirectory(
                trackRelativePath = "/storage/emulated/0/Music/OndaCast/faixa.mp3",
                targetRelDir = targetRel,
            )
        )
        assertFalse(
            DeviceMediaOrganizer.isAlreadyInTargetDirectory(
                trackRelativePath = "Download/faixa.mp3",
                targetRelDir = targetRel,
            )
        )
        assertFalse(
            DeviceMediaOrganizer.isAlreadyInTargetDirectory(
                trackRelativePath = "Music/OndaCast/Subfolder/faixa.mp3",
                targetRelDir = targetRel,
            )
        )
    }

    @Test
    fun dedupeLocalTracksCollapsesCopiesWithoutHidingDistinctChapters() {
        val downloadOrig = EpisodeItem(
            id = "ms_1",
            feedUrl = DEVICE_MUSIC_FEED_KEY,
            podcastTitle = "Download",
            podcastArtworkUrl = "",
            title = "Musica Legal",
            description = "",
            audioUrl = "content://media/external/audio/media/1",
            artworkUrl = "",
            pubDate = "",
            publishedEpochMs = 0L,
            durationMs = 180_200L,
            isLocal = true,
            isShortAudio = true,
            relativePath = "Download/Musica Legal.mp3",
        )
        val musicCopy = downloadOrig.copy(
            id = "ms_2",
            podcastTitle = "Music",
            audioUrl = "content://media/external/audio/media/2",
            relativePath = "Music/Musica Legal_1.mp3",
        )
        // Download vs copy in Music -> collapses to 1 item
        val collapsedCross = PodcastRepository.dedupeLocalTracks(listOf(downloadOrig, musicCopy))
        assertEquals(1, collapsedCross.size)

        // Same folder original + _1 copy -> keeps original
        val musicOrig = musicCopy.copy(
            id = "ms_3",
            audioUrl = "content://media/external/audio/media/3",
            relativePath = "Music/Musica Legal.mp3",
        )
        val collapsedSame = PodcastRepository.dedupeLocalTracks(listOf(musicCopy, musicOrig))
        assertEquals(listOf("ms_3"), collapsedSame.map { it.id })

        // SAF folder track + MediaStore scan duplicate -> keeps SAF track
        val safTrack = musicOrig.copy(
            id = "saf_1",
            feedUrl = "content://com.android.externalstorage.documents/tree/primary%3AMusic",
            durationMs = 180_600L,
        )
        val collapsedSaf = PodcastRepository.dedupeLocalTracks(listOf(musicOrig, safTrack))
        assertEquals(listOf("saf_1"), collapsedSaf.map { it.id })

        // Distinct numbered chapters Part_1 and Part_2 with matching duration -> keeps both
        val part1 = musicOrig.copy(
            id = "ch_1",
            feedUrl = DEVICE_AUDIOBOOK_FEED_KEY,
            podcastTitle = "Livro",
            title = "Part_1",
            isShortAudio = false,
            durationMs = 900_000L,
            relativePath = "Audiobooks/Livro/Part_1.mp3",
        )
        val part2 = part1.copy(
            id = "ch_2",
            title = "Part_2",
            audioUrl = "content://media/external/audio/media/4",
            relativePath = "Audiobooks/Livro/Part_2.mp3",
        )
        val distinctParts = PodcastRepository.dedupeLocalTracks(listOf(part1, part2))
        assertEquals(listOf("ch_1", "ch_2"), distinctParts.map { it.id })
    }
}
