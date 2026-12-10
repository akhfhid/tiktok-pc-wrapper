package com.example

import android.webkit.CookieManager
import java.net.URLEncoder

/**
 * Kumpulan URL halaman TikTok desktop beserta helper sesi (login/logout).
 *
 * Setiap URL yang dihasilkan fungsi di object ini sudah melewati
 * [DesktopModeHelper.withDesktopQuery], sehingga TikTok menyajikan varian
 * web-desktop (lihat [DesktopModeHelper.DESKTOP_QUERY]).
 *
 * Catatan: konstanta [HOME], [DISCOVER], [UPLOAD], [INBOX], dan [PROFILE]
 * sengaja masih berupa URL polos karena harus berupa `const val`. Sebelum
 * dimuat ke WebView, bungkus dulu dengan [desktop] atau
 * [DesktopModeHelper.withDesktopQuery].
 */
object TikTokPages {

    const val HOME = "https://www.tiktok.com/foryou"
    const val DISCOVER = "https://www.tiktok.com/explore"
    const val UPLOAD = "https://www.tiktok.com/upload"
    const val INBOX = "https://www.tiktok.com/messages"
    const val PROFILE = "https://www.tiktok.com/profile"

    private const val SITE_ORIGIN = "https://www.tiktok.com"
    private const val SEARCH_URL = "https://www.tiktok.com/search"
    private const val VIDEO_URL = "https://www.tiktok.com/video"

    private const val SESSION_COOKIE = "sessionid"
    private const val DISPLAY_NAME_PLACEHOLDER = "Pengguna TikTok"

    /**
     * Menambahkan penanda sesi desktop ke [url].
     * URL non-TikTok dikembalikan apa adanya oleh [DesktopModeHelper].
     */
    fun desktop(url: String): String = DesktopModeHelper.withDesktopQuery(url)

    /**
     * URL halaman hasil pencarian.
     * Query di-encode UTF-8 supaya karakter seperti spasi, `&`, atau `#` aman.
     */
    fun search(query: String): String {
        val keyword = query.trim()
        if (keyword.isEmpty()) return desktop(SEARCH_URL)
        return desktop("$SEARCH_URL?q=${urlEncode(keyword)}")
    }

    /**
     * URL profil publik berdasarkan uniqueId.
     * Awalan `@` pada [uniqueId] dihapus supaya tidak menjadi `@@user`.
     * Bila uniqueId kosong, kembali ke halaman profil generik.
     */
    fun profileOf(uniqueId: String): String {
        val id = sanitizeUniqueId(uniqueId)
        return if (id.isEmpty()) desktop(PROFILE) else desktop("$SITE_ORIGIN/@$id")
    }

    /**
     * URL halaman detail video.
     *
     * Bila [uniqueId] null/kosong, dipakai rute pendek `/video/<id>`; TikTok
     * mengalihkannya ke URL kanonik selama item masih tersedia. Bila videoId
     * tidak valid, kembali ke [HOME].
     */
    fun video(uniqueId: String?, videoId: String): String {
        val id = videoId.filter { it.isDigit() }
        if (id.isEmpty()) return desktop(HOME)

        val user = sanitizeUniqueId(uniqueId.orEmpty())
        return if (user.isEmpty()) {
            desktop("$VIDEO_URL/$id")
        } else {
            desktop("$SITE_ORIGIN/@$user/video/$id")
        }
    }

    /**
     * Bernilai true bila cookie `sessionid` TikTok ada dan tidak kosong.
     * Semua akses [CookieManager] dibungkus aman dari exception.
     */
    fun isLoggedIn(): Boolean {
        val sessionId = sessionIdCookie()
        return !sessionId.isNullOrBlank()
    }

    /**
     * Placeholder nama tampilan akun.
     *
     * Cookie `sessionid` hanya berisi token, bukan username. Nama tampilan
     * sebenarnya baru tersedia di DOM (sidebar/profil) dan harus dibaca lewat
     * JavaScript (`evaluateJavascript`), bukan dari sisi native.
     *
     * @return null bila belum login, atau penanda netral bila sesi ada.
     */
    fun currentUserName(): String? {
        if (!isLoggedIn()) return null
        // Nilai ini bukan username asli; ganti dengan hasil pembacaan DOM via JS.
        return DISPLAY_NAME_PLACEHOLDER
    }

    /**
     * Menghapus sesi TikTok (logout).
     *
     * CookieManager tidak menyediakan hapus per-domain, jadi cookie TikTok
     * dikedaluwarsakan satu per satu berdasarkan nama yang terbaca dari header
     * cookie: varian host-only (www.tiktok.com) dan varian Domain=.tiktok.com.
     * Bila daftar nama tidak terbaca sama sekali, seluruh cookie WebView
     * dihapus sebagai upaya terakhir (aplikasi ini hanya memakai TikTok).
     */
    fun logout() {
        runCatching {
            val cookieManager = CookieManager.getInstance()
            val cookieHeader = cookieManager.getCookie(SITE_ORIGIN).orEmpty()
            val names = cookieNames(cookieHeader)

            if (names.isEmpty()) {
                // Tidak ada cookie yang bisa dikedaluwarsakan secara terarah.
                cookieManager.removeAllCookies(null)
            } else {
                names.forEach { name ->
                    cookieManager.setCookie(SITE_ORIGIN, "$name=; Max-Age=0; Path=/")
                    cookieManager.setCookie(
                        SITE_ORIGIN,
                        "$name=; Max-Age=0; Path=/; Domain=.tiktok.com"
                    )
                }
            }
            cookieManager.flush()
        }
    }

    /** Membaca nilai cookie [SESSION_COOKIE] dari header cookie TikTok. */
    private fun sessionIdCookie(): String? {
        val header = runCatching {
            CookieManager.getInstance().getCookie(SITE_ORIGIN)
        }.getOrNull()
        return cookieValue(header, SESSION_COOKIE)
    }

    private fun cookieValue(header: String?, name: String): String? {
        if (header.isNullOrBlank()) return null
        return header.split(';')
            .map { it.trim() }
            .firstOrNull { it.startsWith("$name=") }
            ?.substringAfter('=')
            ?.trim()
    }

    private fun cookieNames(header: String?): List<String> {
        if (header.isNullOrBlank()) return emptyList()
        return header.split(';')
            .map { it.substringBefore('=').trim() }
            .filter { it.isNotEmpty() }
            .distinct()
    }

    /** Menyisakan karakter yang legal untuk uniqueId TikTok (huruf, angka, `.`, `_`). */
    private fun sanitizeUniqueId(raw: String): String {
        return raw.trim()
            .removePrefix("@")
            .filter { it.isLetterOrDigit() || it == '.' || it == '_' }
    }

    private fun urlEncode(value: String): String {
        return runCatching {
            // URLEncoder memakai `+` untuk spasi; `%20` lebih aman di path/query web.
            URLEncoder.encode(value, "UTF-8").replace("+", "%20")
        }.getOrDefault("")
    }
}
