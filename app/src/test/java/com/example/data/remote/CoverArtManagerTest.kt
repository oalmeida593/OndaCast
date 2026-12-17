package com.example.data.remote

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class CoverArtManagerTest {

    @Test
    fun `normalizeSearchQuery cleans folder tags extensions and track prefixes`() {
        assertEquals(
            "Duna Frank Herbert",
            CoverArtManager.normalizeSearchQuery("01 - Duna [128kbps] (Audiobook) Frank_Herbert.mp3"),
        )
        assertEquals(
            "Dom Casmurro",
            CoverArtManager.normalizeSearchQuery("Dom_Casmurro (Unabridged) [MP3] Parte 2"),
        )
    }

    @Test
    fun `normalizeAuthor ignores placeholder local folder labels`() {
        assertEquals("", CoverArtManager.normalizeAuthor("Pasta local (12 faixas)"))
        assertEquals("", CoverArtManager.normalizeAuthor("Criador independente"))
        assertEquals("", CoverArtManager.normalizeAuthor("Autor desconhecido"))
        assertEquals("Machado de Assis", CoverArtManager.normalizeAuthor("  Machado de Assis  "))
    }

    @Test
    fun `upgradeItunesArtworkUrl promotes resolution and https`() {
        val input = "http://is1-ssl.mzstatic.com/image/thumb/Music/v4/cover/100x100bb.jpg"
        assertEquals(
            "https://is1-ssl.mzstatic.com/image/thumb/Music/v4/cover/512x512bb.jpg",
            CoverArtManager.upgradeItunesArtworkUrl(input),
        )
    }

    @Test
    fun `upgradeGoogleBooksUrl upgrades zoom and removes curl`() {
        val input = "http://books.google.com/books/content?id=abc&printsec=frontcover&img=1&zoom=1&edge=curl"
        assertEquals(
            "https://books.google.com/books/content?id=abc&printsec=frontcover&img=1&zoom=2",
            CoverArtManager.upgradeGoogleBooksUrl(input),
        )
    }

    @Test
    fun `isValidImagePayload accepts valid jpeg and png and rejects tiny or html payloads`() {
        val validJpeg = ByteArray(2048).apply {
            this[0] = 0xFF.toByte()
            this[1] = 0xD8.toByte()
            this[2] = 0xFF.toByte()
        }
        assertTrue(CoverArtManager.isValidImagePayload(validJpeg, "image/jpeg"))

        val validPng = ByteArray(2048).apply {
            this[0] = 0x89.toByte()
            this[1] = 0x50.toByte()
            this[2] = 0x4E.toByte()
            this[3] = 0x47.toByte()
        }
        assertTrue(CoverArtManager.isValidImagePayload(validPng, "image/png"))

        val htmlBytes = "<html>404</html>".repeat(100).toByteArray()
        assertFalse(CoverArtManager.isValidImagePayload(htmlBytes, "text/html"))

        val tinyJpeg = byteArrayOf(0xFF.toByte(), 0xD8.toByte(), 0xFF.toByte(), 0xE0.toByte())
        assertFalse(CoverArtManager.isValidImagePayload(tinyJpeg, "image/jpeg"))
    }
}
