package com.kkubunge.jangbibyeong.util

import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.ImageDecoder
import android.graphics.Matrix
import android.net.Uri
import android.os.Build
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
        val tempFile = File(context.cacheDir, "import_${UUID.randomUUID().toString().replace("-", "").take(12)}.tmp")
        try {
            // 공유 인텐트 URI는 1회성 파이프나 임시 권한인 경우가 많으므로 단 1회만 스트림을 열어 로컬 캐시로 복사한다.
            val copied = context.contentResolver.openInputStream(uri)?.use { input ->
                FileOutputStream(tempFile).use { output ->
                    input.copyTo(output)
                }
                true
            } ?: false

            if (!copied || !tempFile.exists() || tempFile.length() <= 0L) {
                return@withContext null
            }

            var rawBitmap: Bitmap? = null
            var alreadyOriented = false

            val boundsOpts = BitmapFactory.Options().apply { inJustDecodeBounds = true }
            BitmapFactory.decodeFile(tempFile.absolutePath, boundsOpts)
            if (boundsOpts.outWidth > 0 && boundsOpts.outHeight > 0) {
                var sampleSize = 1
                while (
                    boundsOpts.outWidth / sampleSize > MAX_SAVE_DIMENSION * 2 ||
                    boundsOpts.outHeight / sampleSize > MAX_SAVE_DIMENSION * 2
                ) {
                    sampleSize *= 2
                }
                val decodeOpts = BitmapFactory.Options().apply { inSampleSize = sampleSize }
                rawBitmap = BitmapFactory.decodeFile(tempFile.absolutePath, decodeOpts)
            }

            // BitmapFactory가 실패한 경우(예: 일부 HEIC/HDR 포맷) API 28+ ImageDecoder로 폴백
            if (rawBitmap == null && Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) {
                rawBitmap = runCatching {
                    val source = ImageDecoder.createSource(tempFile)
                    ImageDecoder.decodeBitmap(source) { decoder, info, _ ->
                        decoder.allocator = ImageDecoder.ALLOCATOR_SOFTWARE
                        val maxSide = maxOf(info.size.width, info.size.height)
                        if (maxSide > MAX_SAVE_DIMENSION) {
                            val ratio = MAX_SAVE_DIMENSION.toFloat() / maxSide.toFloat()
                            decoder.setTargetSize(
                                (info.size.width * ratio).toInt().coerceAtLeast(1),
                                (info.size.height * ratio).toInt().coerceAtLeast(1),
                            )
                        }
                    }
                }.getOrNull()
                if (rawBitmap != null) {
                    // ImageDecoder는 EXIF 회전을 자체 적용한다.
                    alreadyOriented = true
                }
            }

            val bitmap = rawBitmap ?: return@withContext null

            val rotationDegrees = if (alreadyOriented) {
                0
            } else {
                // EXIF가 없거나 손상된 이미지(PNG, WEBP, 스크린샷 등)에서 실패하지 않도록 안전하게 처리
                runCatching {
                    readRotationDegrees(ExifInterface(tempFile.absolutePath))
                }.getOrDefault(0)
            }

            val transformed = scaleAndRotate(bitmap, rotationDegrees, MAX_SAVE_DIMENSION)
            val fileName = "gear_${UUID.randomUUID().toString().replace("-", "").take(12)}.jpg"
            val destFile = resolvePhotoFile(context, fileName)

            FileOutputStream(destFile).use { out ->
                transformed.compress(Bitmap.CompressFormat.JPEG, 85, out)
            }
            if (transformed !== bitmap) bitmap.recycle()
            transformed.recycle()
            fileName
        } catch (_: Exception) {
            null
        } finally {
            runCatching { if (tempFile.exists()) tempFile.delete() }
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
