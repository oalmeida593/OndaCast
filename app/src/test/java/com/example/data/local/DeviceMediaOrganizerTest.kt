package com.example.data.local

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
}
