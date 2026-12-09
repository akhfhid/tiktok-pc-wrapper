/**
 * TikTok PC View — Injected JavaScript Runtime
 *
 * Fungsi utama:
 * 1. Anti-deteksi: menyembunyikan `navigator.webdriver` & menyelaraskan fingerprint desktop.
 * 2. Menyuntikkan CSS mobile-restyle dan mengatur class `tiktok-pc-mobile-mode` pada <html>.
 * 3. Memasang MutationObserver untuk SPA TikTok yang me-render DOM secara dinamis.
 * 4. Mendeteksi halaman video (/@user/video/<id>) dan menampilkan tombol floating Download.
 * 5. Mengambil URL <video src> dari DOM / PerformanceResourceTiming untuk download.
 */
(function () {
    "use strict";

    // =========================================================================
    // 1. ANTI-DETEKSI WEBDRIVER & FINGERPRINT DESKTOP
    // =========================================================================
    try {
        if (navigator.webdriver !== false) {
            Object.defineProperty(navigator, "webdriver", {
                get: function () { return false; },
                configurable: true
            });
        }
        Object.defineProperty(navigator, "platform", {
            get: function () { return "Win32"; },
            configurable: true
        });
        if (!window.chrome) {
            window.chrome = { runtime: {} };
        }
    } catch (e) {
        // Abaikan jika properti tidak dapat didefinisikan ulang
    }

    // Hindari inisialisasi ganda jika onPageFinished dipanggil ulang di SPA
    if (window.__tiktokPcViewInitialized) {
        if (typeof window.__tiktokPcApplyNow === "function") {
            window.__tiktokPcApplyNow();
        }
        return;
    }
    window.__tiktokPcViewInitialized = true;

    var STYLE_ID = "tiktok-pc-mobile-style";
    var DOWNLOAD_BTN_ID = "tiktok-pc-download-btn";
    var restyleEnabled = true;
    var safeTopPx = 28;
    var safeBottomPx = 24;
    var lastReportedHref = "";
    var rafPending = false;

    // =========================================================================
    // 2. API YANG DIPANGGIL DARI ANDROID (Kotlin -> evaluateJavascript)
    // =========================================================================
    window.__tiktokPcInjectCss = function (cssText) {
        var head = document.head || document.documentElement;
        if (!head) return;
        var styleEl = document.getElementById(STYLE_ID);
        if (!styleEl) {
            styleEl = document.createElement("style");
            styleEl.id = STYLE_ID;
            styleEl.type = "text/css";
            head.appendChild(styleEl);
        }
        if (styleEl.textContent !== cssText) {
            styleEl.textContent = cssText;
        }
        applyRestyleClass();
    };

    window.__tiktokPcSetRestyle = function (enabled) {
        restyleEnabled = Boolean(enabled);
        applyRestyleClass();
        scheduleDomPass();
    };

    window.__tiktokPcSetInsets = function (topPx, bottomPx) {
        safeTopPx = Number(topPx) || 0;
        safeBottomPx = Number(bottomPx) || 0;
        var root = document.documentElement;
        if (root) {
            root.style.setProperty("--safe-top", safeTopPx + "px");
            root.style.setProperty("--safe-bottom", safeBottomPx + "px");
        }
    };

    function applyRestyleClass() {
        var root = document.documentElement;
        if (!root) return;

        // Jangan paksa layout mobile saat berada di halaman login penuh agar captcha/QR aman
        var isLoginRoute = /^\/login/i.test(window.location.pathname || "");
        if (restyleEnabled && !isLoginRoute) {
            root.classList.add("tiktok-pc-mobile-mode");
        } else {
            root.classList.remove("tiktok-pc-mobile-mode");
        }
    }

    // =========================================================================
    // 3. DETEKSI HALAMAN VIDEO & EKSTRAKSI URL MP4
    // =========================================================================
    function isVideoDetailPage() {
        var path = window.location.pathname || "";
        return /\/@[^/]+\/video\/\d+/i.test(path) || /\/video\/\d+/i.test(path);
    }

    function findBestVideoUrl() {
        // Prioritas 1: Elemen <video> aktif di DOM yang memiliki URL https (bukan blob:)
        var videos = document.querySelectorAll("video");
        for (var i = 0; i < videos.length; i++) {
            var v = videos[i];
            var candidate = v.currentSrc || v.src || "";
            if (!candidate) {
                var sourceEl = v.querySelector("source");
                if (sourceEl) candidate = sourceEl.src || "";
            }
            if (candidate && candidate.indexOf("http") === 0 && candidate.indexOf("blob:") !== 0) {
                return candidate;
            }
        }

        // Prioritas 2: PerformanceResourceTiming untuk request video/mp4 dari CDN TikTok
        try {
            if (window.performance && typeof window.performance.getEntriesByType === "function") {
                var entries = window.performance.getEntriesByType("resource");
                for (var j = entries.length - 1; j >= 0; j--) {
                    var name = entries[j].name || "";
                    if (
                        name.indexOf("http") === 0 &&
                        (name.indexOf(".mp4") !== -1 ||
                            name.indexOf("mime_type=video_mp4") !== -1 ||
                            name.indexOf("/video/tos/") !== -1)
                    ) {
                        return name;
                    }
                }
            }
        } catch (err) {
            // Abaikan error performance API
        }

        return "";
    }

    function ensureDownloadButton() {
        var onVideoPage = isVideoDetailPage();
        var existing = document.getElementById(DOWNLOAD_BTN_ID);

        if (!onVideoPage) {
            if (existing && existing.parentNode) {
                existing.parentNode.removeChild(existing);
            }
            return;
        }

        if (!existing && document.body) {
            var btn = document.createElement("button");
            btn.id = DOWNLOAD_BTN_ID;
            btn.type = "button";
            btn.setAttribute("aria-label", "Download Video");
            btn.innerHTML =
                '<svg viewBox="0 0 24 24" aria-hidden="true">' +
                '<path d="M12 16l-5-5h3V4h4v7h3l-5 5zm-7 4h14v-2H5v2z"/>' +
                "</svg>" +
                "<span>Download</span>";

            btn.addEventListener("click", function (ev) {
                ev.preventDefault();
                ev.stopPropagation();
                var videoUrl = findBestVideoUrl();
                var pageUrl = window.location.href;
                if (window.TikTokPCBridge && typeof window.TikTokPCBridge.onDownloadRequested === "function") {
                    window.TikTokPCBridge.onDownloadRequested(pageUrl, videoUrl);
                }
            });

            document.body.appendChild(btn);
        }
    }

    // =========================================================================
    // 4. SINKRONISASI PERUBAHAN SPA & MUTATION OBSERVER
    // =========================================================================
    function notifyUrlIfChanged() {
        var href = window.location.href;
        if (href !== lastReportedHref) {
            lastReportedHref = href;
            if (window.TikTokPCBridge && typeof window.TikTokPCBridge.onPageStateChanged === "function") {
                window.TikTokPCBridge.onPageStateChanged(href, isVideoDetailPage());
            }
        }
    }

    function runDomPass() {
        rafPending = false;
        applyRestyleClass();
        ensureDownloadButton();
        notifyUrlIfChanged();

        // Kirim URL video DOM jika terdeteksi agar Android siap mendownload kapan saja
        if (isVideoDetailPage()) {
            var detected = findBestVideoUrl();
            if (detected && window.TikTokPCBridge && typeof window.TikTokPCBridge.onVideoUrlDetected === "function") {
                window.TikTokPCBridge.onVideoUrlDetected(detected);
            }
        }
    }

    function scheduleDomPass() {
        if (rafPending) return;
        rafPending = true;
        window.requestAnimationFrame(runDomPass);
    }

    window.__tiktokPcApplyNow = runDomPass;

    // Hook history API untuk deteksi navigasi SPA TikTok secara real-time
    try {
        var origPushState = history.pushState;
        history.pushState = function () {
            var res = origPushState.apply(this, arguments);
            scheduleDomPass();
            return res;
        };
        var origReplaceState = history.replaceState;
        history.replaceState = function () {
            var res = origReplaceState.apply(this, arguments);
            scheduleDomPass();
            return res;
        };
        window.addEventListener("popstate", scheduleDomPass);
    } catch (e) {
        // Abaikan jika history API tidak dapat di-hook
    }

    // MutationObserver untuk re-apply styling setiap kali TikTok merender feed baru
    function startObserver() {
        var target = document.body || document.documentElement;
        if (!target) return;
        var observer = new MutationObserver(function () {
            scheduleDomPass();
        });
        observer.observe(target, { childList: true, subtree: true });
        runDomPass();
    }

    if (document.readyState === "loading") {
        document.addEventListener("DOMContentLoaded", startObserver);
    } else {
        startObserver();
    }
})();
