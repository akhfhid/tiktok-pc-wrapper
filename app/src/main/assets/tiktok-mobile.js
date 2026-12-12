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
    var lastDetectedVideoUrl = "";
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

        // Tiga class dengan tanggung jawab terpisah:
        //  - tiktok-pc-mobile-mode : sembunyikan chrome desktop (sidebar/header).
        //                            Berlaku di SEMUA halaman, supaya sidebar tidak
        //                            muncul lagi saat pindah ke Discover/Profile.
        //  - tiktok-pc-feed-mode   : aturan fullscreen untuk feed For You.
        //  - tiktok-pc-video-mode  : aturan fullscreen untuk halaman detail video.
        var path = window.location.pathname || "";
        var isLoginRoute = /^\/login/i.test(path);
        var isFeedRoute = path === "/" || path === "" ||
            /^\/(foryou|following)\/?$/i.test(path);
        var isVideoPage = isVideoDetailPage();

        // Login/captcha tetap layout desktop agar aman.
        var restyled = restyleEnabled && !isLoginRoute;
        root.classList.toggle("tiktok-pc-mobile-mode", restyled);
        root.classList.toggle("tiktok-pc-feed-mode", restyled && isFeedRoute);
        root.classList.toggle("tiktok-pc-video-mode", restyled && isVideoPage);
    }

    // =========================================================================
    // 3. DETEKSI HALAMAN VIDEO & EKSTRAKSI URL MP4
    // =========================================================================

    /**
     * Paksa video di halaman detail memenuhi seluruh layar.
     *
     * PENTING: jangan pernah memaksa `transform: none` atau melepas video dengan
     * `position: fixed`. TikTok memakai transform untuk compositing layer GPU;
     * mematikannya membuat AUDIO jalan tapi FRAME video membeku.
     *
     * Pendekatan aman: hanya atur ukuran/overflow pada rantai parent, tanpa
     * menyentuh transform & tanpa memindahkan video dari alirannya.
     */
    function ensureVideoFullscreen() {
        if (!isVideoDetailPage()) return;

        var videos = document.querySelectorAll("video");
        if (!videos.length) return;

        var mainVideo = null;
        var bestArea = 0;
        for (var i = 0; i < videos.length; i++) {
            var r = videos[i].getBoundingClientRect();
            var area = r.width * r.height;
            if (area > bestArea && r.width > 80) {
                bestArea = area;
                mainVideo = videos[i];
            }
        }
        if (!mainVideo) return;

        // Video: isi layar, crop ala TikTok mobile.
        // setImportant hanya menulis bila nilainya berbeda, supaya DOM pass yang
        // berulang tidak terus-menerus menginvalidasi style elemen <video>.
        var s = mainVideo.style;
        setImportant(s, "width", "100vw");
        setImportant(s, "height", "100dvh");
        setImportant(s, "max-width", "100vw");
        setImportant(s, "max-height", "100dvh");
        setImportant(s, "object-fit", "cover");
        setImportant(s, "object-position", "center center");
        setImportant(s, "margin", "0px");
        setImportant(s, "padding", "0px");
        setImportant(s, "border-radius", "0px");

        // Rantai parent: cukup longgarkan batas aspect-ratio pada 2 level terdekat.
        // JANGAN memaksa height 100dvh berulang di banyak level — tinggi akan
        // menumpuk dan mendorong video keluar layar. JANGAN sentuh transform
        // (mematikan compositing GPU -> audio jalan tapi frame beku).
        var node = mainVideo.parentElement;
        for (var depth = 0; depth < 2 && node; depth++) {
            if (node === document.body || node === document.documentElement) break;
            var st = node.style;
            setImportant(st, "max-height", "none");
            setImportant(st, "max-width", "none");
            setImportant(st, "aspect-ratio", "auto");
            setImportant(st, "padding", "0px");
            setImportant(st, "margin", "0px");
            node = node.parentElement;
        }
    }

    function setImportant(style, prop, value) {
        if (style.getPropertyValue(prop) === value &&
            style.getPropertyPriority(prop) === "important") {
            return;
        }
        style.setProperty(prop, value, "important");
    }

    // =========================================================================
    // 3c. CSS DINAMIS DARI REMOTE SELECTOR CONFIG
    // =========================================================================

    /**
     * Membangun <style> dari `window.__tiktokPcSelectors` (diisi Kotlin dari
     * assets/selectors.json atau cache remote). Style ini ditambahkan setelah
     * stylesheet utama, sehingga perubahan selektor di repo langsung berlaku
     * tanpa perlu rebuild APK.
     */
    var REMOTE_STYLE_ID = "tiktok-pc-remote-style";

    function ensureRemoteSelectorStyles() {
        var cfg = window.__tiktokPcSelectors;
        if (!cfg || !cfg.selectors) return;

        var s = cfg.selectors;
        function list(name) {
            var v = s[name];
            return v && v.length ? v.join(",") : "";
        }

        var css = [];

        function block(scope, selectors, declarations) {
            if (!selectors) return;
            var scoped = selectors.split(",").map(function (sel) {
                return scope + " " + sel.trim();
            }).join(", ");
            css.push(scoped + "{" + declarations + "}");
        }

        var sidebar = list("sidebar");
        var header = list("header");
        var feedItem = list("feedItem");
        var feedVideoWrapper = list("feedVideoWrapper");
        var videoWrapper = list("videoWrapper");
        var actionRail = list("actionRail");
        var caption = list("caption");
        var commentPanel = list("commentPanel");
        var followButton = list("followButton");

        // Sidebar disembunyikan di semua halaman
        block("html.tiktok-pc-mobile-mode", sidebar,
            "display:none!important;width:0!important;min-width:0!important;pointer-events:none!important;");

        // Header disembunyikan hanya saat fullscreen video
        block("html.tiktok-pc-video-mode", header,
            "display:none!important;height:0!important;min-height:0!important;overflow:hidden!important;");

        // Item feed setinggi layar
        block("html.tiktok-pc-feed-mode", feedItem,
            "width:100vw!important;max-width:100vw!important;height:100dvh!important;min-height:100dvh!important;" +
            "margin:0!important;padding:0!important;position:relative!important;background:#000!important;");

        // Wrapper video di feed
        block("html.tiktok-pc-feed-mode", feedVideoWrapper,
            "width:100vw!important;max-width:100vw!important;height:100dvh!important;max-height:100dvh!important;" +
            "margin:0!important;border-radius:0!important;overflow:hidden!important;background:#000!important;");

        // Wrapper video di halaman detail
        block("html.tiktok-pc-video-mode", videoWrapper,
            "width:100vw!important;max-width:100vw!important;height:100dvh!important;max-height:100dvh!important;" +
            "aspect-ratio:auto!important;margin:0!important;padding:0!important;border-radius:0!important;background:#000!important;");

        // Panel komentar disembunyikan saat mode video
        block("html.tiktok-pc-video-mode", commentPanel,
            "display:none!important;width:0!important;");

        // Action rail di kanan
        block("html.tiktok-pc-mobile-mode", actionRail,
            "position:absolute!important;right:10px!important;bottom:96px!important;z-index:1200!important;" +
            "display:flex!important;flex-direction:column!important;align-items:center!important;gap:12px!important;margin:0!important;");

        // Caption di kiri bawah
        block("html.tiktok-pc-mobile-mode", caption,
            "position:absolute!important;left:14px!important;right:76px!important;bottom:84px!important;" +
            "z-index:1150!important;color:#fff!important;text-shadow:0 1px 4px rgba(0,0,0,.85)!important;pointer-events:auto!important;");

        // Tombol Ikuti versi kecil
        block("html.tiktok-pc-mobile-mode", followButton,
            "width:auto!important;height:26px!important;min-height:26px!important;min-width:0!important;" +
            "padding:0 10px!important;margin-left:6px!important;border-radius:4px!important;background:#fe2c55!important;" +
            "color:#fff!important;font-size:13px!important;line-height:26px!important;font-weight:600!important;");

        if (!css.length) return;

        var head = document.head || document.documentElement;
        if (!head) return;

        var el = document.getElementById(REMOTE_STYLE_ID);
        if (!el) {
            el = document.createElement("style");
            el.id = REMOTE_STYLE_ID;
            el.type = "text/css";
            head.appendChild(el);
        }
        // Tulis ulang HANYA bila isinya berubah. Fungsi ini dipanggil di setiap
        // DOM pass (setiap mutasi DOM TikTok); mengganti isi <style> tanpa syarat
        // memaksa Chromium menghitung ulang style & layout seluruh dokumen
        // puluhan kali per detik selama video diputar.
        var nextCss = css.join("\n");
        if (el.textContent !== nextCss) {
            el.textContent = nextCss;
        }
    }

    // =========================================================================
    // 3b. BOTTOM NAVIGATION ALA MOBILE (pengganti sidebar desktop)
    // =========================================================================
    var NAV_ID = "tiktok-pc-bottom-nav";

    function ensureBottomNav() {
        var existing = document.getElementById(NAV_ID);
        var mobileMode = restyleEnabled &&
            document.documentElement.classList.contains("tiktok-pc-mobile-mode");
        if (!mobileMode) {
            if (existing) existing.remove();
            return;
        }
        if (existing) return;

        var items = [
            { label: "Home", path: "/foryou", icon: "M12 3l9 8h-3v9h-5v-6h-2v6H6v-9H3z" },
            { label: "Discover", path: "/explore", icon: "M12 2a10 10 0 100 20 10 10 0 000-20zm0 14a4 4 0 110-8 4 4 0 010 8z" },
            { label: "Upload", path: "/upload", icon: "M12 5v14M5 12h14" },
            { label: "Inbox", path: "/messages", icon: "M3 5h18v14H3z M3 6l9 7 9-7" },
            { label: "Profile", path: "/profile", icon: "M12 12a4 4 0 100-8 4 4 0 000 8zm-8 8a8 8 0 0116 0z" }
        ];

        var nav = document.createElement("div");
        nav.id = NAV_ID;
        nav.setAttribute("style", [
            "position:fixed",
            "left:0",
            "right:0",
            "bottom:0",
            "height:56px",
            "background:#000",
            "display:flex",
            "align-items:stretch",
            "z-index:2147482000",
            "border-top:1px solid rgba(255,255,255,0.12)",
            "padding-bottom:env(safe-area-inset-bottom,0px)",
            "box-sizing:content-box",
            "font-family:system-ui,-apple-system,sans-serif"
        ].join(";"));

        items.forEach(function (item, idx) {
            var btn = document.createElement("button");
            btn.type = "button";
            btn.setAttribute("data-nav-index", String(idx));
            btn.setAttribute("aria-label", item.label);
            btn.setAttribute("style", [
                "flex:1",
                "background:transparent",
                "border:0",
                "color:#fff",
                "display:flex",
                "flex-direction:column",
                "align-items:center",
                "justify-content:center",
                "gap:2px",
                "padding:0",
                "-webkit-tap-highlight-color:transparent",
                "cursor:pointer"
            ].join(";"));

            var isUpload = item.label === "Upload";
            var svg = document.createElementNS("http://www.w3.org/2000/svg", "svg");
            svg.setAttribute("viewBox", "0 0 24 24");
            svg.setAttribute("width", isUpload ? "30" : "22");
            svg.setAttribute("height", isUpload ? "30" : "22");
            svg.setAttribute("fill", "none");
            svg.setAttribute("stroke", isUpload ? "#fff" : "currentColor");
            svg.setAttribute("stroke-width", isUpload ? "2.5" : "1.8");
            svg.setAttribute("stroke-linecap", "round");
            svg.setAttribute("stroke-linejoin", "round");

            if (isUpload) {
                var rect = document.createElementNS("http://www.w3.org/2000/svg", "rect");
                rect.setAttribute("x", "2"); rect.setAttribute("y", "2");
                rect.setAttribute("width", "20"); rect.setAttribute("height", "20");
                rect.setAttribute("rx", "6");
                rect.setAttribute("fill", "none");
                rect.setAttribute("stroke", "#fff");
                rect.setAttribute("stroke-width", "1.8");
                svg.appendChild(rect);
            }

            var pathEl = document.createElementNS("http://www.w3.org/2000/svg", "path");
            pathEl.setAttribute("d", item.icon);
            svg.appendChild(pathEl);

            var labelEl = document.createElement("span");
            labelEl.textContent = item.label;
            labelEl.setAttribute("style", "font-size:10px;line-height:1;opacity:0.85");

            btn.appendChild(svg);
            if (!isUpload) btn.appendChild(labelEl);

            btn.addEventListener("click", function (ev) {
                ev.preventDefault();
                ev.stopPropagation();
                // Reload penuh: paling andal, tidak bergantung router internal TikTok.
                // Sertakan penanda sesi desktop agar tetap varian PC.
                try {
                    var sep = item.path.indexOf("?") === -1 ? "?" : "&";
                    window.location.href = item.path + sep + "is_from_webapp=1&sender_device=pc";
                } catch (e) {}
            });

            nav.appendChild(btn);
        });

        document.body.appendChild(nav);
    }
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

    // =========================================================================
    // 3d. HEMAT DECODER: HANYA VIDEO YANG TERLIHAT YANG BOLEH JALAN
    // =========================================================================
    /**
     * Feed desktop TikTok menyiapkan beberapa <video> sekaligus. Video yang
     * tetap diputar di luar layar (mis. video sebelumnya yang belum di-pause,
     * atau tetangga yang diputar muted) ikut memakai decoder hardware. Di SoC
     * kelas bawah instance decoder hardware terbatas; video berikutnya bisa
     * jatuh ke decoder software sehingga patah-patah.
     *
     * Video yang SEPENUHNYA di luar viewport (dan punya ukuran nyata, jadi
     * bukan elemen tersembunyi untuk musik) di-pause setelah 700 ms. Bila video
     * itu kembali terlihat >= 50%, diputar lagi — hanya yang di-pause oleh kita.
     */
    var OFFSCREEN_PAUSE_MS = 700;
    var visibilityObserver = null;
    var OBSERVED_FLAG = "__tiktokPcVisWatched";

    function pauseIfStillOffscreen(video) {
        if (video.__tiktokPcPauseTimer) return;
        video.__tiktokPcPauseTimer = window.setTimeout(function () {
            video.__tiktokPcPauseTimer = 0;
            if (!video.__tiktokPcOffscreen || video.paused || video.ended) return;
            if (!document.documentElement.contains(video)) return;
            try {
                video.__tiktokPcPausedByWrapper = true;
                video.pause();
            } catch (e) {
                video.__tiktokPcPausedByWrapper = false;
            }
        }, OFFSCREEN_PAUSE_MS);
    }

    function onVisibilityEntries(entries) {
        for (var i = 0; i < entries.length; i++) {
            var entry = entries[i];
            var video = entry.target;
            var box = entry.boundingClientRect;
            var hasSize = box && box.width > 1 && box.height > 1;
            if (!entry.isIntersecting || entry.intersectionRatio === 0) {
                // Elemen tanpa ukuran (display:none, audio musik) jangan disentuh.
                video.__tiktokPcOffscreen = hasSize;
                if (hasSize && !video.paused) pauseIfStillOffscreen(video);
            } else {
                video.__tiktokPcOffscreen = false;
                if (video.__tiktokPcPausedByWrapper && entry.intersectionRatio >= 0.5) {
                    video.__tiktokPcPausedByWrapper = false;
                    if (video.paused) {
                        try {
                            var p = video.play();
                            if (p && typeof p.catch === "function") p.catch(function () {});
                        } catch (e) {
                            // Abaikan (autoplay policy dsb.).
                        }
                    }
                }
            }
        }
    }

    /**
     * Dipanggil Android saat memori menipis (onTrimMemory): pause SEKARANG semua
     * video yang sedang diputar di luar layar, tanpa menunggu jeda 700 ms.
     */
    window.__tiktokPcTrimMemory = function () {
        var videos = document.getElementsByTagName("video");
        for (var i = 0; i < videos.length; i++) {
            var v = videos[i];
            if (v.__tiktokPcOffscreen && !v.paused) {
                try {
                    v.__tiktokPcPausedByWrapper = true;
                    v.pause();
                } catch (e) {
                    v.__tiktokPcPausedByWrapper = false;
                }
            }
        }
    };

    function watchVideoVisibility() {
        if (typeof window.IntersectionObserver !== "function") return;
        if (!visibilityObserver) {
            visibilityObserver = new IntersectionObserver(onVisibilityEntries, {
                threshold: [0, 0.5]
            });
            // Event media tidak bubbling; capture agar video yang mulai diputar
            // di luar layar langsung dijadwalkan untuk di-pause.
            document.addEventListener("play", function (ev) {
                var t = ev.target;
                if (t && t.__tiktokPcOffscreen) pauseIfStillOffscreen(t);
            }, true);
        }
        var videos = document.getElementsByTagName("video");
        for (var i = 0; i < videos.length; i++) {
            if (!videos[i][OBSERVED_FLAG]) {
                videos[i][OBSERVED_FLAG] = true;
                visibilityObserver.observe(videos[i]);
            }
        }
    }

    function runDomPass() {
        rafPending = false;
        lastDomPassAt = Date.now();
        watchVideoVisibility();
        applyRestyleClass();
        ensureRemoteSelectorStyles();
        ensureDownloadButton();
        ensureVideoFullscreen();
        ensureBottomNav();
        notifyUrlIfChanged();

        // Kirim URL video DOM jika terdeteksi agar Android siap mendownload kapan saja
        if (isVideoDetailPage()) {
            var detected = findBestVideoUrl();
            if (detected && detected !== lastDetectedVideoUrl &&
                window.TikTokPCBridge && typeof window.TikTokPCBridge.onVideoUrlDetected === "function") {
                lastDetectedVideoUrl = detected;
                window.TikTokPCBridge.onVideoUrlDetected(detected);
            }
        } else {
            // Android menghapus URL DOM saat keluar dari halaman video.
            lastDetectedVideoUrl = "";
        }
    }

    function scheduleDomPass() {
        if (rafPending) return;
        rafPending = true;
        window.requestAnimationFrame(runDomPass);
    }

    // Mutasi DOM TikTok terjadi terus selama video diputar. DOM pass dibatasi
    // paling sering tiap DOM_PASS_MIN_INTERVAL ms agar main thread tetap lega
    // (navigasi SPA tetap memakai scheduleDomPass langsung).
    var DOM_PASS_MIN_INTERVAL = 300;
    var lastDomPassAt = 0;
    var throttleTimer = 0;

    function scheduleDomPassThrottled() {
        if (rafPending || throttleTimer) return;
        var wait = DOM_PASS_MIN_INTERVAL - (Date.now() - lastDomPassAt);
        if (wait <= 0) {
            scheduleDomPass();
            return;
        }
        throttleTimer = window.setTimeout(function () {
            throttleTimer = 0;
            scheduleDomPass();
        }, wait);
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
            scheduleDomPassThrottled();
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
