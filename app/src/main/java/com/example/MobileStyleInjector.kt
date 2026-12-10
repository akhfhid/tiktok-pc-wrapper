package com.example

import android.content.Context
import android.webkit.WebView
import org.json.JSONObject

/**
 * Membaca file assets/tiktok-mobile.css & assets/tiktok-mobile.js lalu menyuntikkannya
 * ke halaman TikTok Desktop untuk mengubah tampilan menjadi fullscreen vertikal mobile.
 *
 * Selain itu, kelas ini juga menyuntikkan konfigurasi selektor dari
 * [RemoteSelectorConfig] agar perbaikan selektor bisa dilakukan tanpa rebuild APK.
 */
class MobileStyleInjector(private val context: Context) {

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

    fun injectInto(
        webView: WebView,
        restyleEnabled: Boolean,
        safeTopPx: Int,
        safeBottomPx: Int
    ) {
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
}
