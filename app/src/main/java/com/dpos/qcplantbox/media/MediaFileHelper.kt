package com.dpos.qcplantbox.media

import android.content.Context
import android.content.Intent
import android.net.Uri
import android.provider.OpenableColumns
import android.webkit.MimeTypeMap
import androidx.core.content.FileProvider
import coil3.request.ImageRequest
import coil3.request.crossfade
import java.io.File
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import java.util.UUID

data class PreparedLocalFile(
    val file: File,
    val fileName: String,
    val mimeType: String
)

object MediaFileHelper {

    fun createCameraOutput(context: Context): Pair<File, Uri> {
        val camDir = File(context.filesDir, "pending_media").apply { mkdirs() }
        val file = File(
            camDir,
            "RAW_${System.currentTimeMillis()}_${UUID.randomUUID().toString().take(6)}.jpg"
        )
        val uri = FileProvider.getUriForFile(
            context,
            "${context.packageName}.fileprovider",
            file
        )
        return file to uri
    }

    /**
     * Copies picked image or document at exact original size (zero compression, zero watermark).
     */
    fun copyUriToTempFile(context: Context, uri: Uri, defaultExt: String = "bin"): PreparedLocalFile? {
        return runCatching {
            val cr = context.contentResolver
            val mimeType = cr.getType(uri) ?: "application/octet-stream"
            var displayName: String? = null
            cr.query(uri, arrayOf(OpenableColumns.DISPLAY_NAME), null, null, null)?.use { cursor ->
                if (cursor.moveToFirst()) {
                    val idx = cursor.getColumnIndex(OpenableColumns.DISPLAY_NAME)
                    if (idx >= 0) displayName = cursor.getString(idx)
                }
            }
            val extFromMime = MimeTypeMap.getSingleton().getExtensionFromMimeType(mimeType) ?: defaultExt
            val cleanName = displayName?.takeIf { it.isNotBlank() }
                ?: "FILE_${System.currentTimeMillis()}.$extFromMime"

            val tempDir = File(context.filesDir, "pending_media").apply { mkdirs() }
            val outFile = File(tempDir, "${UUID.randomUUID()}_$cleanName")
            cr.openInputStream(uri)?.use { input ->
                outFile.outputStream().use { output ->
                    input.copyTo(output)
                }
            } ?: return null

            PreparedLocalFile(
                file = outFile,
                fileName = cleanName,
                mimeType = mimeType
            )
        }.getOrNull()
    }

    fun buildSafeImageRequest(context: Context, file: File, maxSizePx: Int = 1024): ImageRequest {
        return ImageRequest.Builder(context)
            .data(file)
            .size(maxSizePx, maxSizePx)
            .crossfade(true)
            .build()
    }

    fun openFileExternally(context: Context, localPath: String, mimeType: String) {
        val file = File(localPath)
        if (!file.exists()) return
        val uri = FileProvider.getUriForFile(
            context,
            "${context.packageName}.fileprovider",
            file
        )
        val intent = Intent(Intent.ACTION_VIEW).apply {
            setDataAndType(uri, mimeType.ifBlank { "*/*" })
            addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
            addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        }
        runCatching {
            context.startActivity(Intent.createChooser(intent, "Open attachment"))
        }
    }

    fun formatBytes(bytes: Long): String {
        if (bytes < 1024) return "$bytes B"
        val kb = bytes / 1024.0
        if (kb < 1024) return String.format(Locale.US, "%.1f KB", kb)
        val mb = kb / 1024.0
        if (mb < 1024) return String.format(Locale.US, "%.2f MB", mb)
        val gb = mb / 1024.0
        return String.format(Locale.US, "%.2f GB", gb)
    }

    fun formatTimestamp(millis: Long): String {
        val sdf = SimpleDateFormat("MMM dd, yyyy • hh:mm a", Locale.US)
        return sdf.format(Date(millis))
    }
}
