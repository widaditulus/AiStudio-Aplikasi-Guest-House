package com.example.util

import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.net.Uri
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.ByteArrayOutputStream
import java.io.File
import java.io.FileOutputStream

object KtpImageCompressor {
    private const val MAX_BYTES = 148 * 1024 // Strictly < 150 KB
    private const val MAX_DIMENSION = 1080

    data class CompressedKtpResult(
        val filePath: String,
        val sizeBytes: Long
    )

    suspend fun compressUriToAppStorage(
        context: Context,
        sourceUri: Uri,
        photoId: String
    ): Result<CompressedKtpResult> = withContext(Dispatchers.IO) {
        try {
            val resolver = context.contentResolver
            val boundsOpts = BitmapFactory.Options().apply { inJustDecodeBounds = true }
            resolver.openInputStream(sourceUri)?.use { input ->
                BitmapFactory.decodeStream(input, null, boundsOpts)
            } ?: return@withContext Result.failure(IllegalStateException("Gagal membaca foto KTP"))

            var sampleSize = 1
            val longest = maxOf(boundsOpts.outWidth, boundsOpts.outHeight)
            while (longest / sampleSize > MAX_DIMENSION) {
                sampleSize *= 2
            }

            val decodeOpts = BitmapFactory.Options().apply { inSampleSize = sampleSize }
            val decoded = resolver.openInputStream(sourceUri)?.use { input ->
                BitmapFactory.decodeStream(input, null, decodeOpts)
            } ?: return@withContext Result.failure(IllegalStateException("Gagal memproses bitmap KTP"))

            val scaled = scaleDownIfNeeded(decoded, MAX_DIMENSION)
            if (scaled !== decoded) decoded.recycle()

            val baos = ByteArrayOutputStream()
            var quality = 85
            scaled.compress(Bitmap.CompressFormat.JPEG, quality, baos)
            while (baos.size() > MAX_BYTES && quality > 25) {
                baos.reset()
                quality -= 10
                scaled.compress(Bitmap.CompressFormat.JPEG, quality, baos)
            }

            // If still above 150KB, scale down dimensions further
            var currentBitmap = scaled
            while (baos.size() > MAX_BYTES && currentBitmap.width > 400) {
                val nextW = (currentBitmap.width * 0.75f).toInt().coerceAtLeast(320)
                val nextH = (currentBitmap.height * 0.75f).toInt().coerceAtLeast(200)
                val resized = Bitmap.createScaledBitmap(currentBitmap, nextW, nextH, true)
                if (resized !== currentBitmap) currentBitmap.recycle()
                currentBitmap = resized
                baos.reset()
                currentBitmap.compress(Bitmap.CompressFormat.JPEG, 55, baos)
            }
            currentBitmap.recycle()

            val dir = File(context.filesDir, "ktp_photos").apply { mkdirs() }
            val outFile = File(dir, "$photoId.jpg")
            FileOutputStream(outFile).use { fos ->
                fos.write(baos.toByteArray())
            }

            Result.success(
                CompressedKtpResult(
                    filePath = outFile.absolutePath,
                    sizeBytes = outFile.length()
                )
            )
        } catch (e: Exception) {
            Result.failure(e)
        }
    }

    private fun scaleDownIfNeeded(bitmap: Bitmap, maxDim: Int): Bitmap {
        val w = bitmap.width
        val h = bitmap.height
        if (w <= maxDim && h <= maxDim) return bitmap
        val ratio = minOf(maxDim.toFloat() / w, maxDim.toFloat() / h)
        val newW = (w * ratio).toInt().coerceAtLeast(1)
        val newH = (h * ratio).toInt().coerceAtLeast(1)
        return Bitmap.createScaledBitmap(bitmap, newW, newH, true)
    }
}
