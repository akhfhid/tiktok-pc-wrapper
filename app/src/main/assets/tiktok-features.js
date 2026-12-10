/**
 * TikTok PC View - Helper fitur navigasi halaman.
 *
 * Berkas ini hanya menyediakan API JavaScript, tidak membuat elemen UI apa pun.
 * Dimuat dari Kotlin dengan membaca assets/tiktok-features.js lalu
 * `webView.evaluateJavascript(isiBerkas, null)` setelah halaman selesai dimuat.
 *
 * Setiap navigasi selalu membawa penanda sesi desktop
 * `is_from_webapp=1&sender_device=pc` agar TikTok tetap menyajikan varian
 * web-desktop, sama seperti DesktopModeHelper.DESKTOP_QUERY di sisi Kotlin.
 *
 * Ditulis ES5 (tanpa arrow function, template literal, atau optional chaining)
 * supaya aman di WebView lama (minSdk 24).
 */
(function () {
    "use strict";

    // Hindari pemasangan ganda saat file ini dievaluasi berulang kali.
    if (window.__tiktokPcFeaturesInstalled) {
        return;
    }
    window.__tiktokPcFeaturesInstalled = true;

    var DESKTOP_QUERY = "is_from_webapp=1&sender_device=pc";
    var ORIGIN = "https://www.tiktok.com";

    /**
     * Menambahkan penanda sesi desktop ke URL.
     * Memakai `&` bila URL sudah memiliki query string.
     */
    function withDesktopQuery(url) {
        if (!url) return url;
        if (url.indexOf("is_from_webapp=") !== -1 &&
            url.indexOf("sender_device=") !== -1) {
            return url;
        }
        var separator = url.indexOf("?") === -1 ? "?" : "&";
        return url + separator + DESKTOP_QUERY;
    }

    /** Mengubah path relatif menjadi URL absolut milik tiktok.com. */
    function toAbsolute(path) {
        if (!path) return ORIGIN;
        if (path.indexOf("/") === 0) return ORIGIN + path;
        return path;
    }

    /** Navigasi penuh (bukan SPA pushState) agar session check tetap jalan. */
    function navigate(path) {
        var target = withDesktopQuery(toAbsolute(path));
        window.location.href = target;
    }

    function encodeQuery(value) {
        var text = value === null || value === undefined ? "" : String(value);
        try {
            return encodeURIComponent(text);
        } catch (e) {
            return "";
        }
    }

    /** Menormalkan uniqueId: buang spasi, awalan `@`, dan karakter tidak legal. */
    function normalizeUniqueId(value) {
        var id = value === null || value === undefined ? "" : String(value);
        id = id.replace(/^\s+|\s+$/g, "");
        if (id.charAt(0) === "@") id = id.substring(1);
        return id.replace(/[^A-Za-z0-9._]/g, "");
    }

    /** Cek sesi dari cookie: TikTok menyimpan sesi login di cookie `sessionid`. */
    function isLoggedIn() {
        if (typeof document === "undefined" || !document.cookie) return false;
        return document.cookie.indexOf("sessionid=") !== -1;
    }

    window.__tiktokPcFeatures = {
        /** Navigasi ke /search?q=<query> (query di-encode). */
        openSearch: function (query) {
            var keyword = query === null || query === undefined ? "" : String(query);
            navigate("/search?q=" + encodeQuery(keyword));
        },

        /** Navigasi ke halaman upload video. */
        openUpload: function () {
            navigate("/upload");
        },

        /** Navigasi ke halaman pesan (inbox). */
        openInbox: function () {
            navigate("/messages");
        },

        /**
         * Navigasi ke profil /@uniqueId, atau /profile bila uniqueId kosong.
         */
        openProfile: function (uniqueId) {
            var id = normalizeUniqueId(uniqueId);
            navigate(id ? "/@" + id : "/profile");
        },

        /**
         * Logout: panggil bridge Android (TikTokPCBridge) bila tersedia untuk
         * menghapus cookie sesi, lalu reload halaman.
         */
        logout: function () {
            try {
                if (window.TikTokPcBridge &&
                    typeof window.TikTokPcBridge.logout === "function") {
                    window.TikTokPcBridge.logout();
                }
            } catch (e) {
                // Bridge tidak tersedia atau menolak; reload tetap dijalankan.
            }
            window.location.reload();
        },

        /** Cek cepat status login dari cookie `sessionid`. */
        isLoggedIn: isLoggedIn
    };
})();
