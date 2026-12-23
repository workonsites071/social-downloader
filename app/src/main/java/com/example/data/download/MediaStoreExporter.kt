package com.example.data.download

import android.content.ContentValues
import android.content.Context
import android.net.Uri
import android.os.Build
import android.os.Environment
import android.provider.DocumentsContract
import android.provider.MediaStore
import androidx.core.content.FileProvider
import com.example.data.model.MediaCategory
import java.io.File
import java.io.FileInputStream

data class ExportResult(
    val contentUri: Uri,
    val localPath: String?
)

object MediaStoreExporter {

    fun exportToMediaStore(
        context: Context,
        sourceFile: File,
        fileName: String,
        mimeType: String,
        category: MediaCategory,
        customTreeUri: String = ""
    ): ExportResult {
        val safeMime = mimeType.substringBefore(';').trim().ifBlank {
            when (category) {
                MediaCategory.VIDEO -> "video/mp4"
                MediaCategory.AUDIO -> "audio/mpeg"
                MediaCategory.OTHER -> "application/octet-stream"
            }
        }

        // 1. Honor user-selected custom SAF folder when configured
        if (customTreeUri.isNotBlank()) {
            try {
                val treeUri = Uri.parse(customTreeUri)
                val docId = DocumentsContract.getTreeDocumentId(treeUri)
                val parentDocUri = DocumentsContract.buildDocumentUriUsingTree(treeUri, docId)
                val createdUri = DocumentsContract.createDocument(
                    context.contentResolver,
                    parentDocUri,
                    safeMime,
                    fileName
                )
                if (createdUri != null) {
                    context.contentResolver.openOutputStream(createdUri)?.use { out ->
                        FileInputStream(sourceFile).use { input ->
                            input.copyTo(out, bufferSize = 64 * 1024)
                        }
                    } ?: error("Unable to open custom folder output stream")
                    sourceFile.delete()
                    return ExportResult(contentUri = createdUri, localPath = null)
                }
            } catch (_: Exception) {
                // Fall back gracefully to MediaStore if permission was revoked or folder removed
            }
        }

        // 2. Zero-permission MediaStore Scoped Storage default path
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            val resolver = context.contentResolver
            val (collection, relativePath) = when (category) {
                MediaCategory.VIDEO -> MediaStore.Video.Media.EXTERNAL_CONTENT_URI to "${Environment.DIRECTORY_MOVIES}/PulseDL"
                MediaCategory.AUDIO -> MediaStore.Audio.Media.EXTERNAL_CONTENT_URI to "${Environment.DIRECTORY_MUSIC}/PulseDL"
                MediaCategory.OTHER -> MediaStore.Downloads.EXTERNAL_CONTENT_URI to "${Environment.DIRECTORY_DOWNLOADS}/PulseDL"
            }

            val values = ContentValues().apply {
                put(MediaStore.MediaColumns.DISPLAY_NAME, fileName)
                put(MediaStore.MediaColumns.MIME_TYPE, safeMime)
                put(MediaStore.MediaColumns.RELATIVE_PATH, relativePath)
                put(MediaStore.MediaColumns.IS_PENDING, 1)
            }

            val itemUri = resolver.insert(collection, values)
            if (itemUri != null) {
                try {
                    resolver.openOutputStream(itemUri)?.use { out ->
                        FileInputStream(sourceFile).use { input ->
                            input.copyTo(out, bufferSize = 64 * 1024)
                        }
                    } ?: error("Unable to open MediaStore output stream")

                    val readyValues = ContentValues().apply {
                        put(MediaStore.MediaColumns.IS_PENDING, 0)
                    }
                    resolver.update(itemUri, readyValues, null, null)
                    sourceFile.delete()
                    return ExportResult(contentUri = itemUri, localPath = null)
                } catch (_: Exception) {
                    runCatching { resolver.delete(itemUri, null, null) }
                }
            }
        }

        // 3. Internal FileProvider fallback
        val folder = File(context.filesDir, "downloads").apply { mkdirs() }
        val target = uniqueFile(folder, fileName)
        sourceFile.copyTo(target, overwrite = true)
        sourceFile.delete()
        val uri = FileProvider.getUriForFile(
            context,
            "${context.packageName}.fileprovider",
            target
        )
        return ExportResult(contentUri = uri, localPath = target.absolutePath)
    }

    private fun uniqueFile(dir: File, name: String): File {
        var candidate = File(dir, name)
        if (!candidate.exists()) return candidate
        val base = name.substringBeforeLast('.', name)
        val ext = name.substringAfterLast('.', "")
        var idx = 1
        while (candidate.exists()) {
            val nextName = if (ext.isNotEmpty()) "${base}_$idx.$ext" else "${base}_$idx"
            candidate = File(dir, nextName)
            idx++
        }
        return candidate
    }
}
