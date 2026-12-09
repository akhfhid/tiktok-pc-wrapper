package com.example

import android.webkit.CookieManager
import android.webkit.WebView

/**
 * Mengelola persistensi cookie login TikTok agar sesi akun tetap tersimpan
 * di antara sesi aplikasi.
 */
object CookiePersistence {

    fun enablePersistentCookies(webView: WebView) {
        val cookieManager = CookieManager.getInstance()
        cookieManager.setAcceptCookie(true)
        cookieManager.setAcceptThirdPartyCookies(webView, true)
    }

    fun flush() {
        runCatching {
            CookieManager.getInstance().flush()
        }
    }

    fun getCookieHeader(url: String): String? {
        return runCatching {
            CookieManager.getInstance().getCookie(url)
        }.getOrNull()
    }
}
