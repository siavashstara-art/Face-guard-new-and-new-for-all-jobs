package com.example.afrina.facecard.core.media

import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.net.Uri
import androidx.core.content.FileProvider
import com.example.afrina.facecard.model.PhotoCategory
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.File
import java.io.FileOutputStream
import java.util.UUID

/**
 * Extensible media storage abstraction for FaceCard business photographs.
 * Current implementation stores compressed JPEG files in app-private filesDir,
 * isolated per businessId, ready for future cloud object-storage synchronization.
 */
interface MediaStoragePort {
    suspend fun saveFromTempFile(
        businessId: String,
        category: PhotoCategory,
        tempFile: File,
    ): Result<String>

    suspend fun saveFromUri(
        businessId: String,
        category: PhotoCategory,
        sourceUri: Uri,
    ): Result<String>

    suspend fun deleteLocalFile(localFilePath: String): Boolean

    fun createTempCameraCaptureTarget(): Pair<File, Uri>
}

class LocalPrivateMediaStorage(
    private val context: Context,
) : MediaStoragePort {

    private val mediaRoot: File
        get() = File(context.filesDir, "facecard_media").apply { mkdirs() }

    private val tempCameraRoot: File
        get() = File(context.cacheDir, "facecard_camera").apply { mkdirs() }

    override fun createTempCameraCaptureTarget(): Pair<File, Uri> {
        val tempFile = File(tempCameraRoot, "cap_${UUID.randomUUID()}.jpg")
        val authority = "${context.packageName}.fileprovider"
        val uri = FileProvider.getUriForFile(context, authority, tempFile)
        return tempFile to uri
    }

    override suspend fun saveFromTempFile(
        businessId: String,
        category: PhotoCategory,
        tempFile: File,
    ): Result<String> = withContext(Dispatchers.IO) {
        runCatching {
            require(businessId.isNotBlank()) { "businessId is required for media isolation." }
            require(tempFile.exists() && tempFile.length() > 0L) { "Captured image file is empty." }

            val targetDir = File(mediaRoot, sanitizeSegment(businessId)).apply { mkdirs() }
            val destFile = File(
                targetDir,
                "${category.name.lowercase()}_${System.currentTimeMillis()}_${UUID.randomUUID().toString().take(6)}.jpg",
            )
            compressAndCopyBitmap(sourceFile = tempFile, destFile = destFile)
            tempFile.delete()
            destFile.absolutePath
        }
    }

    override suspend fun saveFromUri(
        businessId: String,
        category: PhotoCategory,
        sourceUri: Uri,
    ): Result<String> = withContext(Dispatchers.IO) {
        runCatching {
            require(businessId.isNotBlank()) { "businessId is required for media isolation." }
            val tempCopy = File(tempCameraRoot, "pick_${UUID.randomUUID()}.tmp")
            context.contentResolver.openInputStream(sourceUri)?.use { input ->
                FileOutputStream(tempCopy).use { output -> input.copyTo(output) }
            } ?: error("Unable to open selected image stream.")

            try {
                val targetDir = File(mediaRoot, sanitizeSegment(businessId)).apply { mkdirs() }
                val destFile = File(
                    targetDir,
                    "${category.name.lowercase()}_${System.currentTimeMillis()}_${UUID.randomUUID().toString().take(6)}.jpg",
                )
                compressAndCopyBitmap(sourceFile = tempCopy, destFile = destFile)
                destFile.absolutePath
            } finally {
                tempCopy.delete()
            }
        }
    }

    override suspend fun deleteLocalFile(localFilePath: String): Boolean = withContext(Dispatchers.IO) {
        runCatching {
            val target = File(localFilePath)
            val canonicalRoot = mediaRoot.canonicalPath
            val canonicalTarget = target.canonicalPath
            if (canonicalTarget.startsWith(canonicalRoot) && target.exists()) {
                target.delete()
            } else {
                false
            }
        }.getOrDefault(false)
    }

    private fun compressAndCopyBitmap(sourceFile: File, destFile: File) {
        val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
        BitmapFactory.decodeFile(sourceFile.absolutePath, bounds)
        if (bounds.outWidth <= 0 || bounds.outHeight <= 0) {
            // Fallback raw copy if file is synthetic in unit tests
            sourceFile.copyTo(destFile, overwrite = true)
            return
        }

        val maxDim = 1600
        var sampleSize = 1
        while ((bounds.outWidth / sampleSize) > maxDim || (bounds.outHeight / sampleSize) > maxDim) {
            sampleSize *= 2
        }

        val decodeOpts = BitmapFactory.Options().apply { inSampleSize = sampleSize }
        val bitmap = BitmapFactory.decodeFile(sourceFile.absolutePath, decodeOpts)
        if (bitmap == null) {
            sourceFile.copyTo(destFile, overwrite = true)
            return
        }
        try {
            FileOutputStream(destFile).use { out ->
                bitmap.compress(Bitmap.CompressFormat.JPEG, 84, out)
            }
        } finally {
            bitmap.recycle()
        }
    }

    private fun sanitizeSegment(raw: String): String =
        raw.replace(Regex("[^a-zA-Z0-9_-]"), "_").take(64).ifBlank { "default" }
}
