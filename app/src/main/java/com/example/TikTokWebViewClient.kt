package com.example

import android.graphics.Bitmap
import android.net.Uri
import android.webkit.WebResourceError
import android.webkit.WebResourceRequest
import android.webkit.WebResourceResponse
import android.webkit.WebView
import android.webkit.WebViewClient
import java.io.ByteArrayInputStream

/**
 * Custom WebViewClient untuk:
 * - Memblokir redirect ke aplikasi native TikTok (intent://, tiktok://, /download)
 * - Memuat seluruh domain TikTok & OAuth login di dalam WebView
 * - Menanyakan konfirmasi sebelum membuka tautan non-TikTok di browser eksternal
 * - Menyuntikkan CSS & JS mobile restyle saat onPageFinished
 * - Mendeteksi URL video .mp4 dari request CDN untuk fitur Download
 * - Auto-redirect ke /explore setelah login berhasil
 * - Menangani error halaman utama (offline)
 */
class TikTokWebViewClient(
    private val styleInjector: MobileStyleInjector,
    private val isRestyleEnabled: () -> Boolean,
    private val safeInsetsProvider: () -> Pair<Int, Int>,
    private val onUrlUpdated: (String) -> Unit,
    private val onNativeAppBlocked: (String) -> Unit,
    private val onExternalLinkRequested: (String) -> Unit,
    private val onVideoStreamDetected: (String) -> Unit,
    private val onPageLoadingChanged: (Boolean) -> Unit,
    private val onMainFrameError: (String) -> Unit
) : WebViewClient() {

    private var wasOnLoginFlow = false

    override fun shouldOverrideUrlLoading(view: WebView?, request: WebResourceRequest?): Boolean {
        val uri = request?.url ?: return false
        return handleUriNavigation(view, uri)
    }

    @Deprecated("Deprecated in Java")
    override fun shouldOverrideUrlLoading(view: WebView?, url: String?): Boolean {
        val uri = url?.let { runCatching { Uri.parse(it) }.getOrNull() } ?: return false
        return handleUriNavigation(view, uri)
    }

    private fun handleUriNavigation(view: WebView?, uri: Uri): Boolean {
        val urlString = uri.toString()
        val scheme = uri.scheme?.lowercase().orEmpty()
        val host = uri.host?.lowercase().orEmpty()
        val path = uri.path?.lowercase().orEmpty()

        // 1. Blokir upaya membuka app native TikTok atau halaman unduh APK/Play Store TikTok
        if (isNativeAppAttempt(scheme, host, path, urlString)) {
            // Jika intent:// memiliki browser_fallback_url yang bukan /download, muat fallback-nya
            val fallbackUrl = extractIntentFallbackUrl(urlString)
            if (fallbackUrl != null && !fallbackUrl.contains("/download", ignoreCase = true)) {
                view?.loadUrl(
                    DesktopModeHelper.withDesktopQuery(fallbackUrl),
                    DesktopModeHelper.buildDesktopHeaders()
                )
            } else {
                onNativeAppBlocked(urlString)
            }
            return true
        }

        // 2. Hanya proses HTTP/HTTPS lebih lanjut; skema tak dikenal diblokir aman
        if (scheme != "http" && scheme != "https") {
            return true
        }

        // 3. Domain TikTok & domain login/captcha (Google/Apple/FB OAuth) tetap di dalam WebView
        if (isAllowedInWebViewHost(host)) {
            if (path.startsWith("/login")) {
                wasOnLoginFlow = true
            }
            return false
        }

        // 4. URL eksternal di luar TikTok -> tanya user apakah ingin dibuka di browser eksternal
        onExternalLinkRequested(urlString)
        return true
    }

    override fun shouldInterceptRequest(
        view: WebView?,
        request: WebResourceRequest?
    ): WebResourceResponse? {
        if (request == null) return null

        // Telemetri/analitik yang jelas tidak dibutuhkan: jawab lokal tanpa ke jaringan.
        val blockKind = RequestBlocklist.match(
            request.url.host.orEmpty(),
            request.url.path.orEmpty()
        )
        if (blockKind != null) {
            return blockedResponse(blockKind, request.requestHeaders)
        }

        val url = request.url.toString()
        if (isLikelyVideoStreamUrl(url, request.requestHeaders)) {
            onVideoStreamDetected(url)
            // Stream media selalu ditangani langsung oleh Chromium. Request media
            // tanpa header Range sebelumnya ikut diproksikan lewat OkHttp (sinkron,
            // di luar pipeline media Chromium), sehingga segmen video bisa tertinggal
            // dari audio. UA desktop sudah diset di WebSettings, jadi proxy tidak perlu.
            return null
        }

        return DesktopModeHelper.interceptWithDesktopUserAgentIfNeeded(request)
    }

    override fun onPageStarted(view: WebView?, url: String?, favicon: Bitmap?) {
        super.onPageStarted(view, url, favicon)
        onPageLoadingChanged(true)
        // Fallback codec guard untuk WebView tanpa DOCUMENT_START_SCRIPT.
        val startHost = url?.let { runCatching { Uri.parse(it).host?.lowercase() }.getOrNull() }.orEmpty()
        if (view != null && isTikTokHost(startHost)) {
            styleInjector.injectEarly(view)
        }
        if (!url.isNullOrBlank()) {
            onUrlUpdated(url)
            val path = runCatching { Uri.parse(url).path?.lowercase().orEmpty() }.getOrDefault("")
            if (path.startsWith("/login")) {
                wasOnLoginFlow = true
            }
        }
    }

    override fun onPageFinished(view: WebView?, url: String?) {
        super.onPageFinished(view, url)
        onPageLoadingChanged(false)
        if (view == null || url.isNullOrBlank()) return

        onUrlUpdated(url)
        CookiePersistence.flush()

        val uri = runCatching { Uri.parse(url) }.getOrNull() ?: return
        val host = uri.host?.lowercase().orEmpty()
        val path = uri.path?.lowercase().orEmpty()

        // Setelah login berhasil dan TikTok mengarahkan kembali ke /foryou atau /explore
        if (wasOnLoginFlow && isTikTokHost(host) && !path.startsWith("/login")) {
            if (path.startsWith("/foryou") || path == "/" || path.isEmpty()) {
                wasOnLoginFlow = false
                view.loadUrl(
                    DesktopModeHelper.withDesktopQuery(DesktopModeHelper.EXPLORE_URL),
                    DesktopModeHelper.buildDesktopHeaders()
                )
                return
            } else if (path.startsWith("/explore")) {
                wasOnLoginFlow = false
            }
        }

        if (isTikTokHost(host)) {
            val (topPx, bottomPx) = safeInsetsProvider()
            styleInjector.injectInto(
                webView = view,
                restyleEnabled = isRestyleEnabled(),
                safeTopPx = topPx,
                safeBottomPx = bottomPx
            )
        }
    }

    override fun onReceivedError(
        view: WebView?,
        request: WebResourceRequest?,
        error: WebResourceError?
    ) {
        super.onReceivedError(view, request, error)
        if (request?.isForMainFrame == true) {
            onPageLoadingChanged(false)
            onMainFrameError(request.url.toString())
        }
    }

    companion object {
        /**
         * Respons pengganti untuk request yang diblokir [RequestBlocklist].
         * Status 200 + header CORS supaya SDK telemetri menganggap pengiriman
         * berhasil dan tidak mengulang (retry) terus-menerus.
         */
        private fun blockedResponse(
            kind: RequestBlocklist.Kind,
            requestHeaders: Map<String, String>?
        ): WebResourceResponse {
            val (mime, body) = when (kind) {
                RequestBlocklist.Kind.JSON -> "application/json" to "{}"
                RequestBlocklist.Kind.SCRIPT -> "text/javascript" to ""
                RequestBlocklist.Kind.EMPTY -> "text/plain" to ""
            }
            val origin = requestHeaders?.entries
                ?.firstOrNull { it.key.equals("Origin", ignoreCase = true) }
                ?.value
            val headers = mutableMapOf("Cache-Control" to "no-store")
            if (!origin.isNullOrBlank()) {
                headers["Access-Control-Allow-Origin"] = origin
                headers["Access-Control-Allow-Credentials"] = "true"
            }
            return WebResourceResponse(
                mime,
                "utf-8",
                200,
                "OK",
                headers,
                ByteArrayInputStream(body.toByteArray(Charsets.UTF_8))
            )
        }

        fun isTikTokHost(host: String): Boolean {
            return host == "tiktok.com" ||
                host.endsWith(".tiktok.com") ||
                host == "tiktokv.com" ||
                host.endsWith(".tiktokv.com") ||
                host == "tiktokcdn.com" ||
                host.endsWith(".tiktokcdn.com")
        }

        private fun isAllowedInWebViewHost(host: String): Boolean {
            if (isTikTokHost(host)) return true
            // Domain pendukung autentikasi/captcha TikTok
            return host == "byteoversea.com" ||
                host.endsWith(".byteoversea.com") ||
                host == "ibytedtos.com" ||
                host.endsWith(".ibytedtos.com") ||
                host == "ttwstatic.com" ||
                host.endsWith(".ttwstatic.com") ||
                host == "accounts.google.com" ||
                host.endsWith(".google.com") ||
                host == "appleid.apple.com" ||
                host.endsWith(".facebook.com") ||
                host.endsWith(".vk.com") ||
                host.endsWith(".line.me")
        }

        private fun isNativeAppAttempt(
            scheme: String,
            host: String,
            path: String,
            fullUrl: String
        ): Boolean {
            if (scheme == "intent" || scheme == "snssdk1233" || scheme == "snssdk1180" ||
                scheme == "musically" || scheme == "tiktok" || scheme == "market"
            ) {
                return true
            }
            if (isTikTokHost(host) && (path.startsWith("/download") || path.startsWith("/app-download"))) {
                return true
            }
            if (host == "play.google.com" && fullUrl.contains("musically", ignoreCase = true)) {
                return true
            }
            return false
        }

        private fun extractIntentFallbackUrl(intentUrl: String): String? {
            if (!intentUrl.startsWith("intent://", ignoreCase = true)) return null
            val marker = "S.browser_fallback_url="
            val idx = intentUrl.indexOf(marker)
            if (idx == -1) return null
            val encoded = intentUrl.substring(idx + marker.length).substringBefore(";")
            return runCatching { Uri.decode(encoded) }.getOrNull()
        }

        private fun isLikelyVideoStreamUrl(
            url: String,
            headers: Map<String, String>?
        ): Boolean {
            val lower = url.lowercase()
            if (lower.endsWith(".jpg") || lower.endsWith(".jpeg") || lower.endsWith(".png") ||
                lower.endsWith(".webp") || lower.endsWith(".js") || lower.endsWith(".css") ||
                lower.endsWith(".m3u8") || lower.endsWith(".ts")
            ) {
                return false
            }
            val accept = headers?.get("Accept")?.lowercase().orEmpty()
            return lower.contains(".mp4") ||
                lower.contains("mime_type=video_mp4") ||
                lower.contains("/video/tos/") ||
                accept.contains("video/mp4")
        }
    }
}
