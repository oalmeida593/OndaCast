package com.example.data

import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.os.Build
import java.io.ByteArrayOutputStream
import kotlin.math.max

/**
 * Capas guardadas no aparelho em formato leve e menor: no maximo 512px
 * no maior lado, WebP qualidade 80 (JPEG em Android antigo). A lista
 * exibe miniatura de ~156px e o player ~640px, entao guardar a imagem
 * original (1000px+, PNG enorme) so pesava disco, memoria e rolagem.
 */
object CoverImageOptimizer {

    data class OptimizedCover(val bytes: ByteArray, val extension: String)

    private const val MAX_DIMENSION_PX = 512
    private const val QUALITY = 80

    /**
     * Reduz [bytes] se for imagem valida maior que o limite ou formato
     * pesado. Se nao der para decodificar, devolve null e quem chamou
     * decide (guardar original ou descartar).
     */
    fun optimize(bytes: ByteArray): OptimizedCover? {
        if (bytes.isEmpty()) return null
        return try {
            val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
            BitmapFactory.decodeByteArray(bytes, 0, bytes.size, bounds)
            val width = bounds.outWidth
            val height = bounds.outHeight
            if (width <= 0 || height <= 0) return null

            var sampleSize = 1
            while (max(width, height) / (sampleSize * 2) >= MAX_DIMENSION_PX) {
                sampleSize *= 2
            }
            val options = BitmapFactory.Options().apply {
                inSampleSize = sampleSize
                inPreferredConfig = Bitmap.Config.RGB_565
            }
            val decoded = BitmapFactory.decodeByteArray(bytes, 0, bytes.size, options)
                ?: return null

            val scaled = if (max(decoded.width, decoded.height) > MAX_DIMENSION_PX) {
                val scale = MAX_DIMENSION_PX.toFloat() / max(decoded.width, decoded.height)
                val targetWidth = (decoded.width * scale).toInt().coerceAtLeast(1)
                val targetHeight = (decoded.height * scale).toInt().coerceAtLeast(1)
                Bitmap.createScaledBitmap(decoded, targetWidth, targetHeight, true)
            } else {
                decoded
            }

            val useWebp = Build.VERSION.SDK_INT >= Build.VERSION_CODES.R
            val format = if (useWebp) {
                Bitmap.CompressFormat.WEBP_LOSSY
            } else {
                Bitmap.CompressFormat.JPEG
            }
            val output = ByteArrayOutputStream()
            val compressed = scaled.compress(format, QUALITY, output)
            if (scaled !== decoded) scaled.recycle()
            decoded.recycle()
            if (!compressed || output.size() == 0) return null

            val optimizedBytes = output.toByteArray()
            // Se a original ja era menor (ex.: JPEG pequeno), fica com ela.
            if (optimizedBytes.size >= bytes.size && max(width, height) <= MAX_DIMENSION_PX) {
                return null
            }
            OptimizedCover(
                bytes = optimizedBytes,
                extension = if (useWebp) "webp" else "jpg",
            )
        } catch (_: Exception) {
            null
        }
    }
}
