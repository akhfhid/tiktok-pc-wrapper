package com.example

import android.annotation.SuppressLint
import android.webkit.CookieManager
import android.webkit.WebResourceRequest
import android.webkit.WebResourceResponse
import android.webkit.WebSettings
import android.webkit.WebView
import okhttp3.OkHttpClient
import okhttp3.Request
import java.util.concurrent.TimeUnit

/**
 * Helper untuk mengonfigurasi WebView agar berperilaku seperti Chrome Desktop Windows 10
 * serta menyelaraskan header User-Agent di subrequest jika diperlukan.
 */
object DesktopModeHelper {

    const val DESKTOP_USER_AGENT: String =
        "Mozilla/5.0 (Windows NT 10.0; Win64; x64) AppleWebKit/537.36 (KHTML, like Gecko) Chrome/120.0.0.0 Safari/537.36"

    const val EXPLORE_URL: String = "https://www.tiktok.com/explore"

    private val okHttpClient: OkHttpClient by lazy {
        OkHttpClient.Builder()
            .connectTimeout(15, TimeUnit.SECONDS)
            .readTimeout(20, TimeUnit.SECONDS)
            .followRedirects(true)
            .followSslRedirects(true)
            .build()
    }

    @SuppressLint("SetJavaScriptEnabled")
    fun configureWebSettings(webView: WebView) {
        webView.settings.apply {
            userAgentString = DESKTOP_USER_AGENT
            javaScriptEnabled = true
            domStorageEnabled = true
            @Suppress("DEPRECATION")
            databaseEnabled = true
            cacheMode = WebSettings.LOAD_DEFAULT
            mediaPlaybackRequiresUserGesture = false

            // Pinch-to-zoom aktif tanpa tombol zoom bawaan
            setSupportZoom(true)
            builtInZoomControls = true
            displayZoomControls = false

            // Viewport desktop penuh
            useWideViewPort = true
            loadWithOverviewMode = true

            // Tangani window.open() di WebView yang sama melalui WebChromeClient.onCreateWindow
            setSupportMultipleWindows(true)
            javaScriptCanOpenWindowsAutomatically = true

            mixedContentMode = WebSettings.MIXED_CONTENT_COMPATIBILITY_MODE
            allowFileAccess = false
            allowContentAccess = true
        }
    }

    /**
     * Header desktop standar yang dikirim saat memuat URL utama.
     */
    fun buildDesktopHeaders(): Map<String, String> = mapOf(
        "User-Agent" to DESKTOP_USER_AGENT,
        "Accept-Language" to "id-ID,id;q=0.9,en-US;q=0.8,en;q=0.7"
    )

    /**
     * Memastikan subrequest GET yang tidak membawa User-Agent desktop tetap di-override
     * menggunakan OkHttp dengan CookieManager tersinkronisasi.
     *
     * Request POST/PUT/DELETE (yang memiliki body) dan request Range video streaming
     * dibiarkan ditangani langsung oleh Chromium WebView agar login, komentar, dan
     * streaming video tidak terganggu.
     */
    fun interceptWithDesktopUserAgentIfNeeded(request: WebResourceRequest): WebResourceResponse? {
        if (!request.method.equals("GET", ignoreCase = true)) return null
        val headers = request.requestHeaders ?: emptyMap()
        if (headers.containsKey("Range") || headers.containsKey("range")) return null

        val currentUa = headers["User-Agent"] ?: headers["user-agent"]
        if (currentUa == DESKTOP_USER_AGENT) {
            return null
        }

        val url = request.url.toString()
        if (!url.startsWith("http://") && !url.startsWith("https://")) return null

        return try {
            val cookieManager = CookieManager.getInstance()
            val reqBuilder = Request.Builder()
                .url(url)
                .header("User-Agent", DESKTOP_USER_AGENT)

            headers.forEach { (key, value) ->
                if (!key.equals("User-Agent", ignoreCase = true) &&
                    !key.equals("Host", ignoreCase = true)
                ) {
                    reqBuilder.header(key, value)
                }
            }

            cookieManager.getCookie(url)?.let { cookies ->
                if (cookies.isNotBlank()) {
                    reqBuilder.header("Cookie", cookies)
                }
            }

            val response = okHttpClient.newCall(reqBuilder.build()).execute()
            response.headers("Set-Cookie").forEach { setCookie ->
                cookieManager.setCookie(url, setCookie)
            }

            val contentType = response.header("Content-Type") ?: "text/plain"
            val mimeType = contentType.substringBefore(";").trim().ifEmpty { "application/octet-stream" }
            val encoding = contentType.substringAfter("charset=", "UTF-8")
                .substringBefore(";")
                .trim()
                .ifEmpty { "UTF-8" }

            val responseHeaders = mutableMapOf<String, String>()
            for (i in 0 until response.headers.size) {
                val name = response.headers.name(i)
                if (!name.equals("Set-Cookie", ignoreCase = true)) {
                    responseHeaders[name] = response.headers.value(i)
                }
            }

            val bodyStream = response.body?.byteStream() ?: return null
            val reasonPhrase = response.message.ifBlank { "OK" }

            WebResourceResponse(
                mimeType,
                encoding,
                response.code,
                reasonPhrase,
                responseHeaders,
                bodyStream
            )
        } catch (_: Exception) {
            null
        }
    }
}
