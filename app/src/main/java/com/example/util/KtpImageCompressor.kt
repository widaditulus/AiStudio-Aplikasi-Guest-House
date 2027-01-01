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
    private const val MAX_BYTES = 148 * 1024
    private const val MAX_DIMENSION = 1080
    private val SAFE_PHOTO_ID = Regex("^[A-Za-z0-9_-]{1,100}$")

    data class CompressedKtpResult(
        val filePath: String,
        val sizeBytes: Long
    )

    suspend fun compressUriToAppStorage(
        context: Context,
        sourceUri: Uri,
        photoId: String
    ): Result<CompressedKtpResult> = withContext(Dispatchers.IO) {
        if (!SAFE_PHOTO_ID.matches(photoId)) {
            return@withContext Result.failure(
                IllegalArgumentException("ID foto KTP tidak valid.")
            )
        }

        var bitmapToRecycle: Bitmap? = null
        try {
            val resolver = context.contentResolver
            val boundsOpts = BitmapFactory.Options().apply { inJustDecodeBounds = true }
            val boundsRead = resolver.openInputStream(sourceUri)?.use { input ->
                BitmapFactory.decodeStream(input, null, boundsOpts)
                true
            } ?: false
            if (!boundsRead || boundsOpts.outWidth <= 0 || boundsOpts.outHeight <= 0) {
                return@withContext Result.failure(
                    IllegalArgumentException("Format atau isi foto KTP tidak valid.")
                )
            }

            var sampleSize = 1
            val longest = maxOf(boundsOpts.outWidth, boundsOpts.outHeight)
            while (longest / sampleSize > MAX_DIMENSION) {
                sampleSize *= 2
            }

            val decodeOpts = BitmapFactory.Options().apply { inSampleSize = sampleSize }
            val decoded = resolver.openInputStream(sourceUri)?.use { input ->
                BitmapFactory.decodeStream(input, null, decodeOpts)
            } ?: return@withContext Result.failure(
                IllegalStateException("Gagal memproses bitmap KTP.")
            )

            val scaled = scaleDownIfNeeded(decoded, MAX_DIMENSION)
            if (scaled !== decoded) decoded.recycle()
            bitmapToRecycle = scaled

            val baos = ByteArrayOutputStream()
            var quality = 85
            if (!scaled.compress(Bitmap.CompressFormat.JPEG, quality, baos)) {
                return@withContext Result.failure(
                    IllegalStateException("Gagal mengompresi foto KTP.")
                )
            }

            while (baos.size() > MAX_BYTES && quality > 25) {
                quality = (quality - 10).coerceAtLeast(25)
                baos.reset()
                if (!scaled.compress(Bitmap.CompressFormat.JPEG, quality, baos)) {
                    return@withContext Result.failure(
                        IllegalStateException("Gagal mengompresi foto KTP.")
                    )
                }
            }

            var currentBitmap = scaled
            while (baos.size() > MAX_BYTES && currentBitmap.width > 400) {
                val ratio = 0.75f
                val nextW = (currentBitmap.width * ratio).toInt().coerceAtLeast(320)
                val nextH = (currentBitmap.height * ratio).toInt().coerceAtLeast(200)
                val resized = Bitmap.createScaledBitmap(currentBitmap, nextW, nextH, true)
                if (resized !== currentBitmap) currentBitmap.recycle()
                currentBitmap = resized
                bitmapToRecycle = currentBitmap
                baos.reset()
                if (!currentBitmap.compress(Bitmap.CompressFormat.JPEG, 50, baos)) {
                    return@withContext Result.failure(
                        IllegalStateException("Gagal mengompresi foto KTP.")
                    )
                }
            }

            if (baos.size() > MAX_BYTES) {
                return@withContext Result.failure(
                    IllegalStateException("Ukuran foto KTP masih melebihi batas 148 KB.")
                )
            }

            val dir = File(context.filesDir, "ktp_photos")
            if (!dir.exists() && !dir.mkdirs()) {
                return@withContext Result.failure(
                    IllegalStateException("Folder penyimpanan foto KTP tidak dapat dibuat.")
                )
            }

            val outFile = File(dir, "$photoId.jpg")
            val tempFile = File(dir, "$photoId.jpg.tmp")
            try {
                FileOutputStream(tempFile).use { fos ->
                    fos.write(baos.toByteArray())
                    fos.fd.sync()
                }
                if (outFile.exists() && !outFile.delete()) {
                    throw IllegalStateException("File foto KTP lama tidak dapat diganti.")
                }
                if (!tempFile.renameTo(outFile)) {
                    throw IllegalStateException("File foto KTP gagal disimpan secara atomik.")
                }
            } finally {
                if (tempFile.exists()) tempFile.delete()
            }

            Result.success(
                CompressedKtpResult(
                    filePath = outFile.absolutePath,
                    sizeBytes = outFile.length()
                )
            )
        } catch (e: Exception) {
            Result.failure(e)
        } finally {
            bitmapToRecycle?.let { if (!it.isRecycled) it.recycle() }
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
