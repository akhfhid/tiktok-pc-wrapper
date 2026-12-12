package com.example

import android.content.Context
import android.webkit.WebView
import androidx.webkit.ScriptHandler
import androidx.webkit.WebViewCompat
import androidx.webkit.WebViewFeature
import org.json.JSONObject

/**
 * Membaca file assets/tiktok-mobile.css & assets/tiktok-mobile.js lalu menyuntikkannya
 * ke halaman TikTok Desktop untuk mengubah tampilan menjadi fullscreen vertikal mobile.
 *
 * Selain itu, kelas ini juga menyuntikkan konfigurasi selektor dari
 * [RemoteSelectorConfig] agar perbaikan selektor bisa dilakukan tanpa rebuild APK.
 */
class MobileStyleInjector(private val context: Context) {

    /** true bila codec guard sudah terpasang sebagai document-start script. */
    private var codecGuardAtDocumentStart = false

    /** Handle document-start script agar bisa diganti saat kualitas video diubah. */
    private var codecGuardHandler: ScriptHandler? = null

    /** Nilai `window.__tiktokPcQualityCap` (lihat [VideoQualityPrefs]). */
    private var qualityCap: Int = VideoQualityPrefs.SCREEN_CAP

    /** Codec guard + konfigurasi batas resolusi, siap disuntikkan. */
    private fun codecGuardScript(): String =
        "window.__tiktokPcQualityCap=$qualityCap;\n$codecGuardJs"

    private val codecGuardJs: String by lazy {
        runCatching {
            context.assets.open("tiktok-codec.js").bufferedReader().use { it.readText() }
        }.getOrDefault("")
    }

    private val cssContent: String by lazy {
        runCatching {
            context.assets.open("tiktok-mobile.css").bufferedReader().use { it.readText() }
        }.getOrDefault("")
    }

    private val jsContent: String by lazy {
        runCatching {
            context.assets.open("tiktok-mobile.js").bufferedReader().use { it.readText() }
        }.getOrDefault("")
    }

    private val uxCssContent: String by lazy {
        runCatching {
            context.assets.open("tiktok-ux.css").bufferedReader().use { it.readText() }
        }.getOrDefault("")
    }

    private val uxJsContent: String by lazy {
        runCatching {
            context.assets.open("tiktok-ux.js").bufferedReader().use { it.readText() }
        }.getOrDefault("")
    }

    private val featuresJsContent: String by lazy {
        runCatching {
            context.assets.open("tiktok-features.js").bufferedReader().use { it.readText() }
        }.getOrDefault("")
    }

    /**
     * Memasang assets/tiktok-codec.js agar berjalan di awal setiap dokumen TikTok,
     * SEBELUM player TikTok memeriksa dukungan codec. Skrip ini melaporkan
     * H.265/HEVC (`hvc1`/`hev1`/`bytevc1`) dan H.266 sebagai tidak didukung,
     * sehingga player desktop TikTok memilih varian H.264. Decoder HEVC hardware
     * di banyak HP hanya mengeluarkan beberapa frame pertama untuk stream
     * TikTok desktop lalu macet, sementara audio tetap berjalan.
     *
     * Wajib dipanggil sebelum `loadUrl()` pertama.
     */
    fun installDocumentStartScripts(webView: WebView, cap: Int = qualityCap) {
        qualityCap = cap
        if (codecGuardJs.isEmpty()) return
        if (!WebViewFeature.isFeatureSupported(WebViewFeature.DOCUMENT_START_SCRIPT)) return
        runCatching { codecGuardHandler?.remove() }
        codecGuardHandler = null
        codecGuardHandler = runCatching {
            WebViewCompat.addDocumentStartJavaScript(webView, codecGuardScript(), TIKTOK_ORIGIN_RULES)
        }.getOrNull()
        codecGuardAtDocumentStart = codecGuardHandler != null
    }

    /**
     * Ganti batas resolusi video. Berlaku untuk dokumen berikutnya, jadi
     * pemanggil sebaiknya me-reload halaman setelahnya.
     */
    fun setQualityCap(webView: WebView, cap: Int) {
        if (cap == qualityCap && codecGuardHandler != null) return
        installDocumentStartScripts(webView, cap)
    }

    /**
     * Fallback untuk WebView lama tanpa DOCUMENT_START_SCRIPT: suntik codec guard
     * sedini mungkin (onPageStarted). Tidak sejamin document-start script, tetapi
     * tetap berlaku untuk video yang dimuat setelahnya (feed, swipe, SPA).
     */
    fun injectEarly(webView: WebView) {
        if (codecGuardAtDocumentStart || codecGuardJs.isEmpty()) return
        webView.evaluateJavascript(codecGuardScript(), null)
    }

    fun injectInto(
        webView: WebView,
        restyleEnabled: Boolean,
        safeTopPx: Int,
        safeBottomPx: Int
    ) {
        // 0. Fallback codec guard (no-op bila sudah terpasang di document start).
        injectEarly(webView)

        // 1. Konfigurasi selektor harus tersedia SEBELUM skrip utama berjalan.
        injectRemoteSelectors(webView)

        // 2. Skrip inti (restyle + navigasi + fullscreen video)
        if (jsContent.isNotEmpty()) {
            webView.evaluateJavascript(jsContent, null)
        }

        // 3. CSS inti
        if (cssContent.isNotEmpty()) {
            val quotedCss = JSONObject.quote(cssContent)
            webView.evaluateJavascript(
                "window.__tiktokPcInjectCss && window.__tiktokPcInjectCss($quotedCss);",
                null
            )
        }

        // 4. Lapisan UX tambahan (gesture, mute, pull-to-refresh)
        if (uxCssContent.isNotEmpty()) {
            val quotedUxCss = JSONObject.quote(uxCssContent)
            webView.evaluateJavascript(
                "(function(){var id='tiktok-pc-ux-style';var el=document.getElementById(id);" +
                    "if(!el){el=document.createElement('style');el.id=id;" +
                    "(document.head||document.documentElement).appendChild(el);}" +
                    "el.textContent=$quotedUxCss;})();",
                null
            )
        }
        if (uxJsContent.isNotEmpty()) {
            webView.evaluateJavascript(uxJsContent, null)
            webView.evaluateJavascript(
                "window.__tiktokPcUxInit && window.__tiktokPcUxInit();",
                null
            )
        }

        // 5. Helper fitur (search, inbox, profile, upload, logout)
        if (featuresJsContent.isNotEmpty()) {
            webView.evaluateJavascript(featuresJsContent, null)
        }

        updateSafeInsets(webView, safeTopPx, safeBottomPx)
        setRestyleEnabled(webView, restyleEnabled)
    }

    /**
     * Menyuntikkan selektor aktif sebagai `window.__tiktokPcSelectors`.
     * Sumbernya cache remote bila ada, atau assets/selectors.json.
     */
    private fun injectRemoteSelectors(webView: WebView) {
        val json = runCatching {
            RemoteSelectorConfig.toJsJson(RemoteSelectorConfig.current(context))
        }.getOrNull() ?: return

        webView.evaluateJavascript(
            "window.__tiktokPcSelectors = $json;",
            null
        )
    }

    fun setRestyleEnabled(webView: WebView, enabled: Boolean) {
        webView.evaluateJavascript(
            "window.__tiktokPcSetRestyle && window.__tiktokPcSetRestyle($enabled);",
            null
        )
    }

    fun updateSafeInsets(webView: WebView, safeTopPx: Int, safeBottomPx: Int) {
        webView.evaluateJavascript(
            "window.__tiktokPcSetInsets && window.__tiktokPcSetInsets($safeTopPx, $safeBottomPx);",
            null
        )
    }

    /**
     * Panggil helper fitur dari sisi Kotlin, misalnya saat tombol native ditekan.
     */
    fun callFeature(webView: WebView, function: String, argument: String? = null) {
        val arg = argument?.let { JSONObject.quote(it) } ?: ""
        webView.evaluateJavascript(
            "window.__tiktokPcFeatures && window.__tiktokPcFeatures.$function" +
                " && window.__tiktokPcFeatures.$function($arg);",
            null
        )
    }

    private companion object {
        /** Origin TikTok tempat codec guard dijalankan (termasuk subdomain). */
        val TIKTOK_ORIGIN_RULES = setOf(
            "https://tiktok.com",
            "https://*.tiktok.com"
        )
    }
}
