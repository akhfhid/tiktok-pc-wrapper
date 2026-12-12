package com.example

/**
 * Daftar blokir request telemetri yang SENGAJA sempit.
 *
 * TikTok web mengirim log monitoring & analitik terus-menerus selama video
 * diputar. Request ini tidak dibutuhkan untuk feed, video, login, captcha, atau
 * komentar, tetapi tetap memakan CPU (serialisasi, kompresi, retry), memori,
 * dan kuota data — terasa di SoC kelas bawah.
 *
 * Aturan pemblokiran (semua harus cocok host + path, kecuali tracker pihak ketiga):
 * - `mon*.tiktokv.com|.us|tiktokw.us` + path `/monitor_browser/collect/...`:
 *   batch monitoring Slardar (error/performa/CSP). Path ini tercantum sebagai
 *   tujuan laporan CSP TikTok sendiri.
 * - `mcs*.tiktokv.com|.us|tiktokw.us` + path berakhiran `/list`: batch event
 *   analitik TEA. Path lain di host mcs (mis. pembuatan `webid`) TIDAK diblokir.
 * - Google Analytics / Tag Manager / DoubleClick: tracker pihak ketiga murni.
 *
 * SENGAJA TIDAK DIBLOKIR: host CDN video, `/api/` TikTok (feed, item, komentar),
 * login/passport, captcha/verify, `mssdk`/`xlog` (SDK keamanan/anti-bot —
 * memblokirnya berisiko memicu captcha atau menolak request), dan bundle JS/CSS.
 *
 * Berkas ini murni Kotlin (tanpa API Android) supaya mudah diuji & disesuaikan.
 */
object RequestBlocklist {

    /** Jenis isi pengganti untuk request yang diblokir. */
    enum class Kind { JSON, SCRIPT, EMPTY }

    private val TELEMETRY_ROOTS = listOf(".tiktokv.com", ".tiktokv.us", ".tiktokw.us")

    private val THIRD_PARTY_TRACKERS = listOf(
        "google-analytics.com",
        "analytics.google.com",
        "googletagmanager.com",
        "doubleclick.net"
    )

    /**
     * @return jenis respons pengganti bila request harus diblokir, atau null bila
     * request harus diteruskan seperti biasa.
     */
    fun match(host: String, path: String): Kind? {
        val h = host.lowercase()
        val p = path.lowercase()

        for (tracker in THIRD_PARTY_TRACKERS) {
            if (h == tracker || h.endsWith(".$tracker")) {
                return if (p.endsWith(".js") || p.contains("/gtag/js") || p.contains("/gtm.js")) {
                    Kind.SCRIPT
                } else {
                    Kind.EMPTY
                }
            }
        }

        if (TELEMETRY_ROOTS.none { h.endsWith(it) }) return null
        val label = h.substringBefore('.')

        // Slardar / monitoring browser.
        if ((label == "mon" || label.startsWith("mon-")) &&
            p.startsWith("/monitor_browser/collect/")
        ) {
            return Kind.JSON
        }

        // TEA analytics batch (mcs, mcs-va, mcs-sg, ...). webid & lainnya dibiarkan.
        if ((label == "mcs" || label.startsWith("mcs-")) &&
            (p == "/list" || p.endsWith("/v1/list") || p.endsWith("/v2/list"))
        ) {
            return Kind.JSON
        }

        return null
    }
}
