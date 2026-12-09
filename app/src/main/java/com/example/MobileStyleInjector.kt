package com.example

import android.content.Context
import android.webkit.WebView
import org.json.JSONObject

/**
 * Membaca file assets/tiktok-mobile.css & assets/tiktok-mobile.js lalu menyuntikkannya
 * ke halaman TikTok Desktop untuk mengubah tampilan menjadi fullscreen vertikal mobile.
 */
class MobileStyleInjector(context: Context) {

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

    fun injectInto(
        webView: WebView,
        restyleEnabled: Boolean,
        safeTopPx: Int,
        safeBottomPx: Int
    ) {
        if (jsContent.isNotEmpty()) {
            webView.evaluateJavascript(jsContent, null)
        }
        if (cssContent.isNotEmpty()) {
            val quotedCss = JSONObject.quote(cssContent)
            webView.evaluateJavascript("window.__tiktokPcInjectCss && window.__tiktokPcInjectCss($quotedCss);", null)
        }
        updateSafeInsets(webView, safeTopPx, safeBottomPx)
        setRestyleEnabled(webView, restyleEnabled)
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
}
