package io.github.xdrive.data

import android.app.DownloadManager
import android.content.Context
import android.net.Uri
import android.os.Environment

/**
 * Triggers native Android DownloadManager downloads to Downloads/xDrive/
 * with Authorization header and system notification progress (no memory limit).
 */
object DownloadHelper {
    fun enqueue(context: Context, file: DriveFile, account: DriveAccount): Long {
        val isGoogleApp = file.isGoogleApp
        val url = if (isGoogleApp) {
            DriveApiClient.exportPdfUrl(file.id)
        } else {
            DriveApiClient.mediaUrl(file.id)
        }
        var name = file.name.replace(Regex("[\\\\/:*?\"<>|]"), "_").ifBlank { "file" }
        if (isGoogleApp && !name.endsWith(".pdf", ignoreCase = true)) {
            name += ".pdf"
        }
        val dm = context.getSystemService(Context.DOWNLOAD_SERVICE) as DownloadManager
        val req = DownloadManager.Request(Uri.parse(url))
            .setTitle(name)
            .setDescription("Mengunduh dari Drive Gabungan")
            .addRequestHeader("Authorization", "Bearer ${account.token}")
            .setNotificationVisibility(DownloadManager.Request.VISIBILITY_VISIBLE_NOTIFY_COMPLETED)
            .setDestinationInExternalPublicDir(Environment.DIRECTORY_DOWNLOADS, "xDrive/$name")
            .setAllowedOverMetered(true)
            .setAllowedOverRoaming(true)
        if (isGoogleApp) {
            req.setMimeType("application/pdf")
        } else if (file.mimeType.isNotBlank()) {
            req.setMimeType(file.mimeType)
        }
        return dm.enqueue(req)
    }
}
