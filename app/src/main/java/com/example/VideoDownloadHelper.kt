package com.example

import android.app.DownloadManager
import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.net.Uri
import android.os.Environment
import android.widget.Toast

/**
 * Helper untuk mengunduh video TikTok ke folder Movies/TikTokPC melalui DownloadManager,
 * dengan fallback menyalin tautan video ke clipboard jika URL langsung gagal diambil.
 */
object VideoDownloadHelper {

    fun downloadOrCopyFallback(
        context: Context,
        pageUrl: String,
        domVideoUrl: String?,
        interceptedVideoUrl: String?
    ) {
        val directUrl = listOfNotNull(domVideoUrl, interceptedVideoUrl)
            .firstOrNull { it.startsWith("http://") || it.startsWith("https://") }

        if (directUrl == null) {
            copyVideoLinkFallback(context, pageUrl)
            Toast.makeText(
                context,
                context.getString(R.string.download_failed_copied),
                Toast.LENGTH_LONG
            ).show()
            return
        }

        val videoId = extractVideoId(pageUrl) ?: System.currentTimeMillis().toString()
        val fileName = "tiktok_${videoId}_${System.currentTimeMillis()}.mp4"

        try {
            val request = DownloadManager.Request(Uri.parse(directUrl)).apply {
                setTitle("TikTok Video $videoId")
                setDescription("Menyimpan ke Movies/TikTokPC")
                setMimeType("video/mp4")
                addRequestHeader("User-Agent", DesktopModeHelper.DESKTOP_USER_AGENT)
                addRequestHeader("Referer", "https://www.tiktok.com/")
                CookiePersistence.getCookieHeader(directUrl)?.let { cookie ->
                    if (cookie.isNotBlank()) {
                        addRequestHeader("Cookie", cookie)
                    }
                }
                setNotificationVisibility(
                    DownloadManager.Request.VISIBILITY_VISIBLE_NOTIFY_COMPLETED
                )
                setDestinationInExternalPublicDir(
                    Environment.DIRECTORY_MOVIES,
                    "TikTokPC/$fileName"
                )
            }

            val downloadManager =
                context.getSystemService(Context.DOWNLOAD_SERVICE) as? DownloadManager
            if (downloadManager != null) {
                downloadManager.enqueue(request)
                Toast.makeText(
                    context,
                    context.getString(R.string.download_started),
                    Toast.LENGTH_SHORT
                ).show()
            } else {
                copyVideoLinkFallback(context, pageUrl)
                Toast.makeText(
                    context,
                    context.getString(R.string.download_failed_copied),
                    Toast.LENGTH_LONG
                ).show()
            }
        } catch (_: Exception) {
            copyVideoLinkFallback(context, pageUrl)
            Toast.makeText(
                context,
                context.getString(R.string.download_failed_copied),
                Toast.LENGTH_LONG
            ).show()
        }
    }

    private fun copyVideoLinkFallback(context: Context, pageUrl: String) {
        val cleanUrl = buildCleanVideoPageUrl(pageUrl)
        val clipboard = context.getSystemService(Context.CLIPBOARD_SERVICE) as? ClipboardManager
        clipboard?.setPrimaryClip(ClipData.newPlainText("TikTok Video Link", cleanUrl))
    }

    private fun extractVideoId(url: String): String? {
        val match = Regex("/video/(\\d+)").find(url)
        return match?.groupValues?.getOrNull(1)
    }

    private fun buildCleanVideoPageUrl(pageUrl: String): String {
        val uri = runCatching { Uri.parse(pageUrl) }.getOrNull() ?: return pageUrl
        val path = uri.path ?: return pageUrl
        return "https://www.tiktok.com$path"
    }
}
