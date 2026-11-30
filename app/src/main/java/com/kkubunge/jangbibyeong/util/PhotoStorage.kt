package com.kkubunge.jangbibyeong.util

import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Matrix
import android.net.Uri
import android.util.LruCache
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.asImageBitmap
import androidx.core.content.FileProvider
import androidx.exifinterface.media.ExifInterface
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.File
import java.io.FileOutputStream
import java.util.UUID

object PhotoStorage {
    private const val PHOTO_DIR_NAME = "gear_photos"
    private const val MAX_SAVE_DIMENSION = 1440

    private val bitmapCache = object : LruCache<String, ImageBitmap>(24 * 1024) {
        override fun sizeOf(key: String, value: ImageBitmap): Int {
            return (value.width * value.height * 4) / 1024
        }
    }

    fun photoDir(context: Context): File {
        return File(context.filesDir, PHOTO_DIR_NAME).apply { mkdirs() }
    }

    fun resolvePhotoFile(context: Context, relativeFileName: String): File {
        val cleanName = File(relativeFileName).name
        return File(photoDir(context), cleanName)
    }

    fun createTempCameraUri(context: Context): Pair<File, Uri> {
        val tempDir = File(context.cacheDir, "camera_temp").apply { mkdirs() }
        val tempFile = File(tempDir, "capture_${System.currentTimeMillis()}.jpg")
        val uri = FileProvider.getUriForFile(
            context,
            "${context.packageName}.fileprovider",
            tempFile,
        )
        return tempFile to uri
    }

    suspend fun importPhotoFromUri(context: Context, uri: Uri): String? = withContext(Dispatchers.IO) {
        try {
            val boundsOpts = BitmapFactory.Options().apply { inJustDecodeBounds = true }
            context.contentResolver.openInputStream(uri)?.use { stream ->
                BitmapFactory.decodeStream(stream, null, boundsOpts)
            }
            if (boundsOpts.outWidth <= 0 || boundsOpts.outHeight <= 0) return@withContext null

            var sampleSize = 1
            while (
                boundsOpts.outWidth / sampleSize > MAX_SAVE_DIMENSION * 2 ||
                boundsOpts.outHeight / sampleSize > MAX_SAVE_DIMENSION * 2
            ) {
                sampleSize *= 2
            }

            val decodeOpts = BitmapFactory.Options().apply { inSampleSize = sampleSize }
            val rawBitmap = context.contentResolver.openInputStream(uri)?.use { stream ->
                BitmapFactory.decodeStream(stream, null, decodeOpts)
            } ?: return@withContext null

            val rotationDegrees = context.contentResolver.openInputStream(uri)?.use { stream ->
                readRotationDegrees(ExifInterface(stream))
            } ?: 0

            val transformed = scaleAndRotate(rawBitmap, rotationDegrees, MAX_SAVE_DIMENSION)
            val fileName = "gear_${UUID.randomUUID().toString().replace("-", "").take(12)}.jpg"
            val destFile = resolvePhotoFile(context, fileName)

            FileOutputStream(destFile).use { out ->
                transformed.compress(Bitmap.CompressFormat.JPEG, 85, out)
            }
            if (transformed !== rawBitmap) rawBitmap.recycle()
            transformed.recycle()
            fileName
        } catch (_: Exception) {
            null
        }
    }

    suspend fun loadImageBitmap(
        context: Context,
        relativeFileName: String,
        maxDimensionPx: Int = 800,
    ): ImageBitmap? = withContext(Dispatchers.IO) {
        val cacheKey = "$relativeFileName@$maxDimensionPx"
        bitmapCache.get(cacheKey)?.let { return@withContext it }

        val file = resolvePhotoFile(context, relativeFileName)
        if (!file.exists()) return@withContext null

        try {
            val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
            BitmapFactory.decodeFile(file.absolutePath, bounds)
            if (bounds.outWidth <= 0 || bounds.outHeight <= 0) return@withContext null

            var sampleSize = 1
            while (
                bounds.outWidth / sampleSize > maxDimensionPx * 2 ||
                bounds.outHeight / sampleSize > maxDimensionPx * 2
            ) {
                sampleSize *= 2
            }

            val opts = BitmapFactory.Options().apply { inSampleSize = sampleSize }
            val bmp = BitmapFactory.decodeFile(file.absolutePath, opts) ?: return@withContext null
            val imageBitmap = bmp.asImageBitmap()
            bitmapCache.put(cacheKey, imageBitmap)
            imageBitmap
        } catch (_: Exception) {
            null
        }
    }

    fun deletePhotoIfUnused(context: Context, relativeFileName: String, stillReferenced: Set<String>) {
        if (relativeFileName in stillReferenced) return
        runCatching {
            val file = resolvePhotoFile(context, relativeFileName)
            if (file.exists()) file.delete()
        }
    }

    fun clearMemoryCache() {
        bitmapCache.evictAll()
    }

    private fun readRotationDegrees(exif: ExifInterface): Int {
        return when (
            exif.getAttributeInt(
                ExifInterface.TAG_ORIENTATION,
                ExifInterface.ORIENTATION_NORMAL,
            )
        ) {
            ExifInterface.ORIENTATION_ROTATE_90 -> 90
            ExifInterface.ORIENTATION_ROTATE_180 -> 180
            ExifInterface.ORIENTATION_ROTATE_270 -> 270
            else -> 0
        }
    }

    private fun scaleAndRotate(src: Bitmap, degrees: Int, maxDim: Int): Bitmap {
        val maxSide = maxOf(src.width, src.height)
        val scale = if (maxSide > maxDim) maxDim.toFloat() / maxSide.toFloat() else 1f
        if (scale == 1f && degrees == 0) return src

        val matrix = Matrix().apply {
            if (scale < 1f) postScale(scale, scale)
            if (degrees != 0) postRotate(degrees.toFloat())
        }
        return Bitmap.createBitmap(src, 0, 0, src.width, src.height, matrix, true)
    }
}
