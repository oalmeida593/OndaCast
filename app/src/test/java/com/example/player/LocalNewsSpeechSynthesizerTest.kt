package com.example.player

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import java.io.ByteArrayOutputStream
import java.io.File
import java.nio.ByteBuffer
import java.nio.ByteOrder

class LocalNewsSpeechSynthesizerTest {

    @get:Rule
    val tempFolder = TemporaryFolder()

    @Test
    fun `splitTextIntoChunks keeps text intact within limit`() {
        val text = buildString {
            repeat(8) { idx ->
                append("Primeira frase do bloco $idx com detalhes importantes. ")
                append("Segunda frase do bloco $idx para completar a leitura.")
                if (idx < 7) append("\n\n")
            }
        }

        val chunks = LocalNewsSpeechSynthesizer.splitTextIntoChunks(text, maxChars = 180)
        assertTrue(chunks.size > 1)
        assertTrue(chunks.all { it.length <= 180 })
        repeat(8) { idx ->
            assertTrue(chunks.any { it.contains("bloco $idx") })
        }
    }

    @Test
    fun `splitTextIntoChunks handles oversized token without infinite loop`() {
        val giant = "a".repeat(350)
        val chunks = LocalNewsSpeechSynthesizer.splitTextIntoChunks(giant, maxChars = 120)
        assertEquals(3, chunks.size)
        assertTrue(chunks.all { it.length <= 120 })
        assertEquals(350, chunks.sumOf { it.length })
    }

    @Test
    fun `mergeWavFiles concatenates pcm chunks including extra metadata chunk`() {
        val part1 = tempFolder.newFile("part1.wav")
        val part2 = tempFolder.newFile("part2.wav")
        val out = File(tempFolder.root, "merged.wav")

        // 16000 Hz, mono, 16-bit PCM => byteRate = 32000 bytes/sec => 16000 bytes = 500 ms
        part1.writeBytes(buildSampleWav(sampleRate = 16_000, pcmData = ByteArray(16_000) { 1 }, includeListChunk = true))
        part2.writeBytes(buildSampleWav(sampleRate = 16_000, pcmData = ByteArray(8_000) { 2 }, includeListChunk = false))

        val durationMs = LocalNewsSpeechSynthesizer.mergeWavFiles(listOf(part1, part2), out)
        val info = LocalNewsSpeechSynthesizer.inspectWav(out)

        assertNotNull(info)
        assertEquals(1, info!!.audioFormat)
        assertEquals(1, info.channels)
        assertEquals(16_000, info.sampleRate)
        assertEquals(16, info.bitsPerSample)
        // 500 ms + 280 ms pause + 250 ms = 1030 ms
        assertEquals(1_030L, durationMs)
        assertEquals(1_030L, info.durationMs)
    }

    @Test
    fun `mergeWavFiles handles single wav file`() {
        val part = tempFolder.newFile("single.wav")
        val out = File(tempFolder.root, "single_out.wav")
        part.writeBytes(buildSampleWav(sampleRate = 16_000, pcmData = ByteArray(32_000), includeListChunk = false))

        val durationMs = LocalNewsSpeechSynthesizer.mergeWavFiles(listOf(part), out)

        assertTrue(out.exists())
        assertEquals(1_000L, durationMs)
    }

    private fun buildSampleWav(
        sampleRate: Int,
        pcmData: ByteArray,
        includeListChunk: Boolean,
    ): ByteArray {
        val channels = 1
        val bitsPerSample = 16
        val blockAlign = channels * (bitsPerSample / 8)
        val byteRate = sampleRate * blockAlign

        val listPayload = if (includeListChunk) byteArrayOf(1, 2, 3, 4, 5) else byteArrayOf() // odd size tests RIFF padding
        val listSectionSize = if (includeListChunk) 8 + listPayload.size + (listPayload.size and 1) else 0
        val riffChunkSize = 4 + (8 + 16) + listSectionSize + (8 + pcmData.size)

        val out = ByteArrayOutputStream()
        fun writeLeInt(value: Int) {
            out.write(ByteBuffer.allocate(4).order(ByteOrder.LITTLE_ENDIAN).putInt(value).array())
        }
        fun writeLeShort(value: Int) {
            out.write(ByteBuffer.allocate(2).order(ByteOrder.LITTLE_ENDIAN).putShort(value.toShort()).array())
        }

        out.write("RIFF".toByteArray(Charsets.US_ASCII))
        writeLeInt(riffChunkSize)
        out.write("WAVE".toByteArray(Charsets.US_ASCII))

        out.write("fmt ".toByteArray(Charsets.US_ASCII))
        writeLeInt(16)
        writeLeShort(1)
        writeLeShort(channels)
        writeLeInt(sampleRate)
        writeLeInt(byteRate)
        writeLeShort(blockAlign)
        writeLeShort(bitsPerSample)

        if (includeListChunk) {
            out.write("LIST".toByteArray(Charsets.US_ASCII))
            writeLeInt(listPayload.size)
            out.write(listPayload)
            if ((listPayload.size and 1) == 1) out.write(0)
        }

        out.write("data".toByteArray(Charsets.US_ASCII))
        writeLeInt(pcmData.size)
        out.write(pcmData)
        return out.toByteArray()
    }
}
