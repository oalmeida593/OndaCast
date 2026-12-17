package com.example.player

import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.media.MediaMetadataRetriever
import android.net.Uri
import android.os.Bundle
import android.speech.tts.TextToSpeech
import android.speech.tts.UtteranceProgressListener
import android.speech.tts.Voice
import com.example.R
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeout
import java.io.File
import java.io.FileInputStream
import java.io.FileOutputStream
import java.io.RandomAccessFile
import java.nio.ByteBuffer
import java.nio.ByteOrder
import java.util.Locale
import java.util.concurrent.atomic.AtomicBoolean
import kotlin.coroutines.resume
import kotlin.coroutines.resumeWithException

data class SynthesizedAudioResult(
    val audioFile: File,
    val audioUri: String,
    val durationMs: Long,
)

/**
 * Converte um roteiro de boletim em um arquivo de áudio .wav real usando o
 * motor nativo TextToSpeech do Android, permitindo reproduzir o episódio no
 * player ExoPlayer/Media3 exatamente como um podcast (barra de progresso,
 * velocidade, pausa, notificação, segundo plano e retomada Bluetooth).
 */
class LocalNewsSpeechSynthesizer(
    context: Context,
) {
    private val appContext = context.applicationContext
    val bulletinsDir: File = File(appContext.filesDir, BULLETINS_DIR_NAME)

    fun ensureCoverFileUri(): String {
        return try {
            bulletinsDir.mkdirs()
            val coverFile = File(bulletinsDir, COVER_FILE_NAME)
            if (coverFile.exists() && coverFile.length() > 1_024L) {
                return Uri.fromFile(coverFile).toString()
            }
            val bitmap = BitmapFactory.decodeResource(
                appContext.resources,
                R.drawable.img_live_news_cover,
            ) ?: return ""
            try {
                val temp = File(bulletinsDir, "$COVER_FILE_NAME.tmp")
                FileOutputStream(temp).use { out ->
                    bitmap.compress(Bitmap.CompressFormat.JPEG, 88, out)
                }
                if (temp.length() > 0L) {
                    if (coverFile.exists()) coverFile.delete()
                    temp.renameTo(coverFile)
                    Uri.fromFile(coverFile).toString()
                } else {
                    temp.delete()
                    ""
                }
            } finally {
                bitmap.recycle()
            }
        } catch (_: Exception) {
            ""
        }
    }

    suspend fun synthesizeToWav(
        text: String,
        outputFileName: String,
        onChunkProgress: ((completed: Int, total: Int) -> Unit)? = null,
    ): SynthesizedAudioResult {
        val cleanedText = text.trim()
        require(cleanedText.isNotEmpty()) { "Roteiro vazio para narração." }

        val tempFiles = mutableListOf<File>()
        var tts: TextToSpeech? = null
        val outputFile = withContext(Dispatchers.IO) {
            bulletinsDir.mkdirs()
            File(bulletinsDir, outputFileName)
        }

        try {
            val engine = createAndConfigureTts()
            tts = engine
            val maxChars = TextToSpeech.getMaxSpeechInputLength().coerceIn(500, 3_500)
            val chunks = splitTextIntoChunks(cleanedText, maxChars)
            val runId = System.currentTimeMillis()

            chunks.forEachIndexed { index, chunk ->
                onChunkProgress?.invoke(index, chunks.size)
                val partFile = withContext(Dispatchers.IO) {
                    File(bulletinsDir, "tmp_${runId}_$index.wav").also {
                        if (it.exists()) it.delete()
                    }
                }
                tempFiles.add(partFile)
                synthesizeSingleChunk(
                    tts = engine,
                    text = chunk,
                    targetFile = partFile,
                    utteranceId = "ondacast_news_${runId}_$index",
                )
            }
            onChunkProgress?.invoke(chunks.size, chunks.size)

            val durationMs = withContext(Dispatchers.IO) {
                val mergedDuration = mergeWavFiles(tempFiles, outputFile)
                if (mergedDuration > 0L) mergedDuration else readDurationWithRetriever(outputFile)
            }

            if (!outputFile.exists() || outputFile.length() <= 44L) {
                throw IllegalStateException("O arquivo de áudio gerado ficou vazio.")
            }

            return SynthesizedAudioResult(
                audioFile = outputFile,
                audioUri = Uri.fromFile(outputFile).toString(),
                durationMs = durationMs.coerceAtLeast(0L),
            )
        } catch (ce: CancellationException) {
            withContext(NonCancellable + Dispatchers.IO) {
                outputFile.delete()
            }
            throw ce
        } catch (e: Exception) {
            withContext(NonCancellable + Dispatchers.IO) {
                outputFile.delete()
            }
            throw e
        } finally {
            withContext(NonCancellable + Dispatchers.Main.immediate) {
                try {
                    tts?.setOnUtteranceProgressListener(null)
                    tts?.stop()
                    tts?.shutdown()
                } catch (_: Exception) {
                }
            }
            withContext(NonCancellable + Dispatchers.IO) {
                tempFiles.forEach { file ->
                    try {
                        file.delete()
                    } catch (_: Exception) {
                    }
                }
            }
        }
    }

    private suspend fun createAndConfigureTts(): TextToSpeech =
        withTimeout(INIT_TIMEOUT_MS) {
            withContext(Dispatchers.Main.immediate) {
                val engine = suspendCancellableCoroutine<TextToSpeech> { cont ->
                    val lock = Any()
                    var settled = false
                    var instance: TextToSpeech? = null
                    var earlyStatus: Int? = null

                    fun finish(status: Int, created: TextToSpeech) {
                        val shouldDeliver = synchronized(lock) {
                            if (settled) {
                                false
                            } else {
                                settled = true
                                true
                            }
                        }
                        if (!shouldDeliver) {
                            try {
                                created.shutdown()
                            } catch (_: Exception) {
                            }
                            return
                        }
                        if (status == TextToSpeech.SUCCESS) {
                            cont.resume(created)
                        } else {
                            try {
                                created.shutdown()
                            } catch (_: Exception) {
                            }
                            cont.resumeWithException(IllegalStateException(TTS_UNAVAILABLE_MESSAGE))
                        }
                    }

                    val createdEngine = TextToSpeech(appContext) { status ->
                        val ref = synchronized(lock) {
                            if (instance == null) {
                                earlyStatus = status
                                null
                            } else {
                                instance
                            }
                        }
                        if (ref != null) {
                            finish(status, ref)
                        }
                    }

                    val pendingEarly = synchronized(lock) {
                        instance = createdEngine
                        earlyStatus
                    }
                    if (pendingEarly != null) {
                        finish(pendingEarly, createdEngine)
                    }

                    cont.invokeOnCancellation {
                        val shouldShutdown = synchronized(lock) {
                            if (settled) {
                                false
                            } else {
                                settled = true
                                true
                            }
                        }
                        if (shouldShutdown) {
                            try {
                                createdEngine.shutdown()
                            } catch (_: Exception) {
                            }
                        }
                    }
                }

                try {
                    configurePortugueseVoice(engine)
                    engine.setSpeechRate(1.02f)
                    engine.setPitch(1.0f)
                    engine
                } catch (e: Exception) {
                    try {
                        engine.shutdown()
                    } catch (_: Exception) {
                    }
                    throw e
                }
            }
        }

    private fun configurePortugueseVoice(tts: TextToSpeech) {
        val ptBr = Locale.forLanguageTag("pt-BR")
        val ptGeneric = Locale.forLanguageTag("pt")

        val preferredLocales = buildList {
            add(ptBr)
            add(ptGeneric)
            val deviceLocale = Locale.getDefault()
            if (deviceLocale.language.equals("pt", ignoreCase = true) &&
                !contains(deviceLocale)
            ) {
                add(deviceLocale)
            }
        }

        var languageConfigured = false
        for (locale in preferredLocales) {
            val availability = tts.setLanguage(locale)
            if (availability != TextToSpeech.LANG_MISSING_DATA &&
                availability != TextToSpeech.LANG_NOT_SUPPORTED
            ) {
                languageConfigured = true
                break
            }
        }

        // Prefere uma voz local de alta qualidade em pt-BR quando disponível para
        // soar mais natural e evitar falhas de rede durante a síntese.
        try {
            val bestVoice = tts.voices
                ?.asSequence()
                ?.filter { voice ->
                    voice.locale?.language.equals("pt", ignoreCase = true) &&
                        !voice.isNetworkConnectionRequired &&
                        voice.features?.contains(TextToSpeech.Engine.KEY_FEATURE_NOT_INSTALLED) != true
                }
                ?.sortedWith(
                    compareByDescending<Voice> { it.locale?.country.equals("BR", ignoreCase = true) }
                        .thenByDescending { it.quality }
                        .thenBy { it.latency },
                )
                ?.firstOrNull()

            if (bestVoice != null && tts.setVoice(bestVoice) == TextToSpeech.SUCCESS) {
                languageConfigured = true
            }
        } catch (_: Exception) {
            // Alguns motores OEM lançam exceção ao consultar getVoices(); mantém setLanguage.
        }

        if (!languageConfigured) {
            throw IllegalStateException(
                "Voz em português indisponível neste aparelho. Ative ou baixe o idioma " +
                    "Português (Brasil) em Configurações > Acessibilidade > Conversão de texto em voz.",
            )
        }
    }

    private suspend fun synthesizeSingleChunk(
        tts: TextToSpeech,
        text: String,
        targetFile: File,
        utteranceId: String,
    ) = withTimeout(CHUNK_TIMEOUT_MS) {
        suspendCancellableCoroutine<Unit> { cont ->
            val settled = AtomicBoolean(false)

            tts.setOnUtteranceProgressListener(
                object : UtteranceProgressListener() {
                    override fun onStart(id: String?) = Unit

                    override fun onDone(id: String?) {
                        if (id != utteranceId) return
                        if (settled.compareAndSet(false, true)) {
                            if (targetFile.exists() && targetFile.length() > 44L) {
                                cont.resume(Unit)
                            } else {
                                cont.resumeWithException(
                                    IllegalStateException("Não foi possível gravar o áudio gerado."),
                                )
                            }
                        }
                    }

                    @Deprecated("Deprecated in Java")
                    override fun onError(id: String?) {
                        if (id != utteranceId) return
                        if (settled.compareAndSet(false, true)) {
                            cont.resumeWithException(
                                IllegalStateException("Falha ao sintetizar a voz do boletim."),
                            )
                        }
                    }

                    override fun onError(id: String?, errorCode: Int) {
                        if (id != utteranceId) return
                        if (settled.compareAndSet(false, true)) {
                            cont.resumeWithException(
                                IllegalStateException(
                                    "Falha ao sintetizar a voz do boletim (código $errorCode).",
                                ),
                            )
                        }
                    }

                    override fun onStop(id: String?, interrupted: Boolean) {
                        if (id != utteranceId) return
                        if (settled.compareAndSet(false, true)) {
                            cont.cancel(CancellationException("Síntese interrompida."))
                        }
                    }
                },
            )

            cont.invokeOnCancellation {
                if (settled.compareAndSet(false, true)) {
                    try {
                        tts.stop()
                    } catch (_: Exception) {
                    }
                }
            }

            val enqueueStatus = tts.synthesizeToFile(text, Bundle(), targetFile, utteranceId)
            if (enqueueStatus != TextToSpeech.SUCCESS && settled.compareAndSet(false, true)) {
                cont.resumeWithException(
                    IllegalStateException("O motor de voz do aparelho não conseguiu iniciar a gravação."),
                )
            }
        }
    }

    private fun readDurationWithRetriever(file: File): Long {
        val retriever = MediaMetadataRetriever()
        return try {
            retriever.setDataSource(file.absolutePath)
            retriever.extractMetadata(MediaMetadataRetriever.METADATA_KEY_DURATION)
                ?.toLongOrNull()
                ?.coerceAtLeast(0L)
                ?: 0L
        } catch (_: Exception) {
            0L
        } finally {
            try {
                retriever.release()
            } catch (_: Exception) {
            }
        }
    }

    internal data class WavInfo(
        val audioFormat: Int,
        val channels: Int,
        val sampleRate: Int,
        val byteRate: Int,
        val blockAlign: Int,
        val bitsPerSample: Int,
        val dataOffset: Long,
        val dataSize: Long,
    ) {
        val isPcm: Boolean get() = audioFormat == 1 && byteRate > 0 && blockAlign > 0
        val durationMs: Long get() = if (byteRate > 0 && dataSize > 0L) (dataSize * 1_000L) / byteRate else 0L
        fun sameFormatAs(other: WavInfo): Boolean =
            audioFormat == other.audioFormat &&
                channels == other.channels &&
                sampleRate == other.sampleRate &&
                bitsPerSample == other.bitsPerSample &&
                blockAlign == other.blockAlign
    }

    companion object {
        const val BULLETINS_DIR_NAME: String = "news_bulletins"
        const val COVER_FILE_NAME: String = "live_news_cover.jpg"

        private const val INIT_TIMEOUT_MS = 15_000L
        private const val CHUNK_TIMEOUT_MS = 90_000L
        private const val PAUSE_BETWEEN_CHUNKS_MS = 280L
        private const val IO_BUFFER_SIZE = 16 * 1024

        private const val TTS_UNAVAILABLE_MESSAGE =
            "O mecanismo de voz do Android não está disponível agora. " +
                "Verifique Configurações > Acessibilidade > Conversão de texto em voz."

        private val PARAGRAPH_SPLIT_REGEX = Regex("""\n{2,}""")
        private val SENTENCE_SPLIT_REGEX = Regex("""(?<=[.!?])\s+""")

        internal fun splitTextIntoChunks(text: String, maxChars: Int): List<String> {
            val trimmed = text.trim()
            if (trimmed.isEmpty()) return emptyList()
            val limit = maxChars.coerceAtLeast(100)
            if (trimmed.length <= limit) return listOf(trimmed)

            val result = mutableListOf<String>()
            val current = StringBuilder()

            fun flushCurrent() {
                if (current.isNotEmpty()) {
                    result.add(current.toString().trim())
                    current.setLength(0)
                }
            }

            fun appendUnit(unit: String, separator: String) {
                val cleanUnit = unit.trim()
                if (cleanUnit.isEmpty()) return
                if (current.isEmpty()) {
                    if (cleanUnit.length <= limit) {
                        current.append(cleanUnit)
                    } else {
                        appendOversizedUnit(cleanUnit, limit, result)
                    }
                    return
                }
                if (current.length + separator.length + cleanUnit.length <= limit) {
                    current.append(separator).append(cleanUnit)
                } else {
                    flushCurrent()
                    if (cleanUnit.length <= limit) {
                        current.append(cleanUnit)
                    } else {
                        appendOversizedUnit(cleanUnit, limit, result)
                    }
                }
            }

            val paragraphs = trimmed.split(PARAGRAPH_SPLIT_REGEX)
            for (paragraph in paragraphs) {
                val cleanParagraph = paragraph.trim()
                if (cleanParagraph.isEmpty()) continue
                if (cleanParagraph.length <= limit) {
                    appendUnit(cleanParagraph, "\n\n")
                } else {
                    val sentences = cleanParagraph.split(SENTENCE_SPLIT_REGEX)
                    for (sentence in sentences) {
                        appendUnit(sentence, " ")
                    }
                }
            }
            flushCurrent()
            return result
        }

        private fun appendOversizedUnit(unit: String, limit: Int, out: MutableList<String>) {
            var start = 0
            while (start < unit.length) {
                val maxEnd = (start + limit).coerceAtMost(unit.length)
                if (maxEnd == unit.length) {
                    val tail = unit.substring(start).trim()
                    if (tail.isNotEmpty()) out.add(tail)
                    break
                }
                val spaceIdx = unit.lastIndexOf(' ', maxEnd - 1)
                val end = if (spaceIdx > start) spaceIdx else maxEnd
                val piece = unit.substring(start, end).trim()
                if (piece.isNotEmpty()) out.add(piece)
                start = if (spaceIdx > start) end + 1 else end
            }
        }

        internal fun inspectWav(file: File): WavInfo? {
            if (!file.exists() || file.length() < 44L) return null
            val fileLength = file.length()
            RandomAccessFile(file, "r").use { raf ->
                val riffHeader = ByteArray(12)
                if (raf.read(riffHeader) != 12) return null
                val riffId = String(riffHeader, 0, 4, Charsets.US_ASCII)
                val waveId = String(riffHeader, 8, 4, Charsets.US_ASCII)
                if (riffId != "RIFF" || waveId != "WAVE") return null

                var audioFormat = -1
                var channels = 0
                var sampleRate = 0
                var byteRate = 0
                var blockAlign = 0
                var bitsPerSample = 0
                var dataOffset = -1L
                var dataSize = 0L

                val chunkHeader = ByteArray(8)
                var pos = 12L
                while (pos + 8L <= fileLength) {
                    raf.seek(pos)
                    if (raf.read(chunkHeader) != 8) break
                    val chunkId = String(chunkHeader, 0, 4, Charsets.US_ASCII)
                    val rawSize = ByteBuffer.wrap(chunkHeader, 4, 4)
                        .order(ByteOrder.LITTLE_ENDIAN)
                        .int
                        .toLong() and 0xFFFFFFFFL
                    val payloadStart = pos + 8L
                    val safeSize = rawSize.coerceAtMost((fileLength - payloadStart).coerceAtLeast(0L))

                    when (chunkId) {
                        "fmt " -> {
                            if (safeSize >= 16L) {
                                val fmtBytes = ByteArray(16)
                                raf.readFully(fmtBytes)
                                val bb = ByteBuffer.wrap(fmtBytes).order(ByteOrder.LITTLE_ENDIAN)
                                audioFormat = bb.short.toInt() and 0xFFFF
                                channels = bb.short.toInt() and 0xFFFF
                                sampleRate = bb.int
                                byteRate = bb.int
                                blockAlign = bb.short.toInt() and 0xFFFF
                                bitsPerSample = bb.short.toInt() and 0xFFFF
                            }
                        }

                        "data" -> {
                            dataOffset = payloadStart
                            dataSize = safeSize
                        }
                    }

                    if (audioFormat != -1 && dataOffset >= 0L) break
                    val paddedSize = rawSize + (rawSize and 1L)
                    if (paddedSize < 0L || payloadStart + paddedSize <= pos) break
                    pos = payloadStart + paddedSize
                }

                if (audioFormat == -1 || dataOffset < 0L) return null
                return WavInfo(
                    audioFormat = audioFormat,
                    channels = channels,
                    sampleRate = sampleRate,
                    byteRate = byteRate,
                    blockAlign = blockAlign,
                    bitsPerSample = bitsPerSample,
                    dataOffset = dataOffset,
                    dataSize = dataSize,
                )
            }
        }

        internal fun mergeWavFiles(inputs: List<File>, output: File): Long {
            val validInputs = inputs.filter { it.exists() && it.length() > 44L }
            if (validInputs.isEmpty()) return 0L

            output.parentFile?.mkdirs()
            if (output.exists()) output.delete()

            if (validInputs.size == 1) {
                val single = validInputs.first()
                if (!single.renameTo(output)) {
                    single.copyTo(output, overwrite = true)
                }
                return inspectWav(output)?.durationMs ?: 0L
            }

            val inspected = validInputs.map { it to inspectWav(it) }
            val firstInfo = inspected.firstOrNull()?.second
            val allCompatiblePcm = firstInfo != null &&
                firstInfo.isPcm &&
                inspected.all { (_, info) -> info != null && info.isPcm && info.sameFormatAs(firstInfo) }

            if (!allCompatiblePcm || firstInfo == null) {
                val fallback = validInputs.first()
                fallback.copyTo(output, overwrite = true)
                return firstInfo?.durationMs ?: 0L
            }

            val rawPauseBytes = ((firstInfo.byteRate.toLong() * PAUSE_BETWEEN_CHUNKS_MS) / 1_000L).toInt()
            val alignedPauseBytes = (rawPauseBytes / firstInfo.blockAlign) * firstInfo.blockAlign
            val silenceBuffer = if (alignedPauseBytes > 0) ByteArray(alignedPauseBytes) else ByteArray(0)

            var totalDataBytes = 0L
            inspected.forEachIndexed { idx, (_, info) ->
                totalDataBytes += info!!.dataSize
                if (idx < inspected.lastIndex) {
                    totalDataBytes += silenceBuffer.size.toLong()
                }
            }

            val header = buildPcmWavHeader(firstInfo, totalDataBytes)
            val buffer = ByteArray(IO_BUFFER_SIZE)
            FileOutputStream(output).use { out ->
                out.write(header)
                inspected.forEachIndexed { idx, (file, info) ->
                    val wav = info!!
                    copyFileSlice(
                        source = file,
                        offset = wav.dataOffset,
                        length = wav.dataSize,
                        out = out,
                        buffer = buffer,
                    )
                    if (idx < inspected.lastIndex && silenceBuffer.isNotEmpty()) {
                        out.write(silenceBuffer)
                    }
                }
            }

            return if (firstInfo.byteRate > 0) (totalDataBytes * 1_000L) / firstInfo.byteRate else 0L
        }

        private fun copyFileSlice(
            source: File,
            offset: Long,
            length: Long,
            out: FileOutputStream,
            buffer: ByteArray,
        ) {
            FileInputStream(source).use { input ->
                var skipped = 0L
                while (skipped < offset) {
                    val step = input.skip(offset - skipped)
                    if (step <= 0L) break
                    skipped += step
                }
                var remaining = length
                while (remaining > 0L) {
                    val toRead = remaining.coerceAtMost(buffer.size.toLong()).toInt()
                    val read = input.read(buffer, 0, toRead)
                    if (read <= 0) break
                    out.write(buffer, 0, read)
                    remaining -= read.toLong()
                }
            }
        }

        private fun buildPcmWavHeader(info: WavInfo, totalDataBytes: Long): ByteArray {
            val clampedData = totalDataBytes.coerceAtMost(Int.MAX_VALUE.toLong() - 36L)
            val bb = ByteBuffer.allocate(44).order(ByteOrder.LITTLE_ENDIAN)
            bb.put("RIFF".toByteArray(Charsets.US_ASCII))
            bb.putInt((36L + clampedData).toInt())
            bb.put("WAVE".toByteArray(Charsets.US_ASCII))
            bb.put("fmt ".toByteArray(Charsets.US_ASCII))
            bb.putInt(16)
            bb.putShort(1.toShort())
            bb.putShort(info.channels.toShort())
            bb.putInt(info.sampleRate)
            bb.putInt(info.byteRate)
            bb.putShort(info.blockAlign.toShort())
            bb.putShort(info.bitsPerSample.toShort())
            bb.put("data".toByteArray(Charsets.US_ASCII))
            bb.putInt(clampedData.toInt())
            return bb.array()
        }
    }
}
