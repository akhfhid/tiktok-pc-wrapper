/**
 * TikTok PC View — UX Layer (ES5, tanpa library)
 *
 * Fitur:
 * 1. Swipe atas/bawah untuk pindah video di halaman detail (/@user/video/<id>).
 * 2. Double-tap area video untuk like + animasi hati.
 * 3. Long-press 500 ms untuk pause/play.
 * 4. Tombol mute mengambang (kanan atas, hanya halaman video).
 * 5. Pull-to-refresh di feed (/ , /foryou , /following).
 * 6. Tombol search mengambang (kiri atas, hanya feed).
 *
 * Tahan SPA: MutationObserver + interval 3 detik, pembuatan elemen selalu
 * dicek lewat document.getElementById supaya tidak pernah dobel.
 */
(function () {
    "use strict";

    // Panggil ulang init bila script disuntik berkali-kali (onPageFinished SPA).
    if (window.__tiktokPcUxInstalled) {
        if (typeof window.__tiktokPcUxInit === "function") {
            window.__tiktokPcUxInit();
        }
        return;
    }
    window.__tiktokPcUxInstalled = true;

    // =====================================================================
    // 1. KONSTANTA & SELECTOR
    // =====================================================================
    var MUTE_BTN_ID = "tiktok-pc-ux-mute-btn";
    var SEARCH_BTN_ID = "tiktok-pc-ux-search-btn";
    var SETTINGS_BTN_ID = "tiktok-pc-ux-settings-btn";
    var PULL_ID = "tiktok-pc-ux-pull-indicator";
    var HEART_CLASS = "tiktok-pc-ux-heart";
    var STORAGE_KEY = "tiktokPcMuted";

    var SWIPE_MIN_PX = 60;
    var SWIPE_MAX_MS = 800;
    var DOUBLE_TAP_MS = 300;
    var LONG_PRESS_MS = 500;
    var PULL_TRIGGER_PX = 120;
    var PULL_MAX_PX = 160;
    var MOVE_CANCEL_PX = 12;

    var NEXT_SELECTORS = [
        '[data-e2e="arrow-right"]',
        '[data-e2e="video-switch-next"]',
        'button[aria-label*="next"]',
        'button[aria-label*="Next"]',
        '[class*="DivSwitchVideo"]',
        '[class*="ArrowContainer"]'
    ];

    var PREV_SELECTORS = [
        '[data-e2e="arrow-left"]',
        '[data-e2e="video-switch-prev"]',
        'button[aria-label*="previous"]',
        'button[aria-label*="Previous"]',
        '[class*="DivSwitchVideo"]',
        '[class*="ArrowContainer"]'
    ];

    var LIKE_SELECTORS = [
        '[data-e2e="browse-like-icon"]',
        '[data-e2e="like-icon"]',
        'button[aria-label*="Like"]',
        'button[aria-label*="like"]',
        '[class*="DivLikeContainer"]'
    ];

    var PLAY_SELECTORS = [
        '[data-e2e="browse-video-play"]',
        '[data-e2e="video-play"]',
        'button[aria-label*="Play"]',
        'button[aria-label*="Pause"]',
        'button[aria-label*="play"]',
        'button[aria-label*="pause"]',
        '[class*="DivPlayIconContainer"]'
    ];

    var FEED_ITEM_SELECTORS = [
        '[data-e2e="recommend-list-item-container"]',
        'article[data-e2e="feed-item"]',
        '[class*="DivItemContainer"]',
        '[class*="DivFeedItem"]'
    ];

    // Ikon SVG inline (bukan emoji) supaya tajam di semua densitas layar.
    var MUTE_ICON =
        '<svg viewBox="0 0 24 24" aria-hidden="true">' +
        '<path d="M4 9.5h3.4L12 5.6v12.8L7.4 14.5H4z" fill="#fff"/>' +
        '<path class="tiktok-pc-ux-mute-wave" d="M15.4 8.6a4.8 4.8 0 0 1 0 6.8M18 6.3a8.2 8.2 0 0 1 0 11.4" ' +
        'fill="none" stroke="#fff" stroke-width="1.8" stroke-linecap="round"/>' +
        '<path class="tiktok-pc-ux-mute-slash" d="M4 4l16 16" ' +
        'fill="none" stroke="#fff" stroke-width="2" stroke-linecap="round"/>' +
        '</svg>';

    var SEARCH_ICON =
        '<svg viewBox="0 0 24 24" aria-hidden="true">' +
        '<circle cx="10.5" cy="10.5" r="6" fill="none" stroke="#fff" stroke-width="2"/>' +
        '<path d="M15 15l5 5" fill="none" stroke="#fff" stroke-width="2" stroke-linecap="round"/>' +
        '</svg>';

    // Ikon "tune" sederhana: tiga slider.
    var SETTINGS_ICON =
        '<svg viewBox="0 0 24 24" aria-hidden="true">' +
        '<path d="M4 7h9M17 7h3M4 12h3M11 12h9M4 17h11M19 17h1" fill="none" stroke="#fff" ' +
        'stroke-width="2" stroke-linecap="round"/>' +
        '<circle cx="15" cy="7" r="2" fill="none" stroke="#fff" stroke-width="2"/>' +
        '<circle cx="9" cy="12" r="2" fill="none" stroke="#fff" stroke-width="2"/>' +
        '<circle cx="17" cy="17" r="2" fill="none" stroke="#fff" stroke-width="2"/>' +
        '</svg>';

    var HEART_ICON =
        '<svg viewBox="0 0 24 24" aria-hidden="true">' +
        '<path fill="#fe2c55" d="M12 21.35l-1.45-1.32C5.4 15.36 2 12.28 2 8.5 2 5.42 4.42 3 7.5 3c1.74 0 ' +
        '3.41.81 4.5 2.09C13.09 3.81 14.76 3 16.5 3 19.58 3 22 5.42 22 8.5c0 3.78-3.4 6.86-8.55 ' +
        '11.54L12 21.35z"/></svg>';

    var PULL_ICON =
        '<svg class="tiktok-pc-ux-ptr-arrow" viewBox="0 0 24 24" aria-hidden="true">' +
        '<path d="M12 4v13M6 11l6 6 6-6" fill="none" stroke="#fff" stroke-width="2" ' +
        'stroke-linecap="round" stroke-linejoin="round"/></svg>';

    // =====================================================================
    // 2. STATE
    // =====================================================================
    var muted = false;          // state mute yang dipakai saat ini
    var mutePrefSaved = false;  // true bila user pernah menekan tombol mute

    var gesture = null;         // data gesture sentuh yang sedang berjalan
    var longTimer = 0;          // timer long-press
    var lastTapAt = 0;          // waktu tap terakhir (untuk double-tap)
    var lastTapX = 0;
    var lastTapY = 0;

    var pulling = false;        // sedang pull-to-refresh
    var pullDist = 0;
    var reloadPending = false;

    var uiInstalled = false;
    var refreshTimer = 0;
    var observer = null;
    var bootAttempts = 0;

    // =====================================================================
    // 3. HELPER UMUM
    // =====================================================================
    function isVideoDetailPage() {
        var path = window.location.pathname || "";
        return /\/@[^/]+\/video\/\d+/i.test(path) || /\/video\/\d+/i.test(path);
    }

    function isFeedPage() {
        var path = window.location.pathname || "";
        return path === "" || path === "/" || /^\/(foryou|following)\/?$/i.test(path);
    }

    function clamp(value, min, max) {
        if (value < min) return min;
        if (value > max) return max;
        return value;
    }

    function isVisible(el) {
        if (!el || el.nodeType !== 1) return false;
        var rect = el.getBoundingClientRect();
        if (rect.width < 2 || rect.height < 2) return false;
        var style = window.getComputedStyle ? window.getComputedStyle(el) : null;
        if (style) {
            if (style.display === "none" || style.visibility === "hidden") return false;
            if (parseFloat(style.opacity) === 0) return false;
        }
        return true;
    }

    function findWithin(scope, selectors) {
        if (!scope || !scope.querySelectorAll) return null;
        for (var i = 0; i < selectors.length; i++) {
            var list = scope.querySelectorAll(selectors[i]);
            for (var j = 0; j < list.length; j++) {
                if (isVisible(list[j])) return list[j];
            }
        }
        return null;
    }

    function findClickable(selectors) {
        return findWithin(document, selectors);
    }

    // Untuk wrapper generik (mis. DivSwitchVideo), klik tombol di dalamnya
    // jika ada; kalau tidak, klik wrapper-nya langsung.
    function resolveClickTarget(el) {
        if (!el) return null;
        var tag = el.tagName ? el.tagName.toLowerCase() : "";
        if (tag !== "button" && tag !== "a") {
            var inner = findWithin(el, ['button', '[role="button"]', 'a']);
            if (inner) return inner;
        }
        return el;
    }

    function fireClick(el) {
        if (!el) return false;
        try {
            if (typeof el.click === "function") {
                el.click();
                return true;
            }
        } catch (e) {
            // Lanjut ke dispatch event manual.
        }
        try {
            var evt = document.createEvent("MouseEvents");
            evt.initMouseEvent(
                "click", true, true, window, 1, 0, 0, 0, 0,
                false, false, false, false, 0, null
            );
            el.dispatchEvent(evt);
            return true;
        } catch (err) {
            return false;
        }
    }

    function getMainVideo() {
        var videos = document.querySelectorAll("video");
        var best = null;
        var bestArea = 0;
        for (var i = 0; i < videos.length; i++) {
            var rect = videos[i].getBoundingClientRect();
            if (rect.width < 60 || rect.height < 60) continue;
            var area = rect.width * rect.height;
            if (area > bestArea) {
                bestArea = area;
                best = videos[i];
            }
        }
        return best;
    }

    function pointInVideoArea(x, y) {
        var videos = document.querySelectorAll("video");
        for (var i = 0; i < videos.length; i++) {
            var rect = videos[i].getBoundingClientRect();
            if (rect.width < 60 || rect.height < 60) continue;
            if (x >= rect.left - 8 && x <= rect.right + 8 &&
                y >= rect.top - 8 && y <= rect.bottom + 8) {
                return true;
            }
        }
        return false;
    }

    function isAtScrollTop(node) {
        if (window.pageYOffset > 2) return false;

        var el = node;
        while (el && el !== document.documentElement) {
            if (el.scrollTop && el.scrollTop > 2) return false;
            el = el.parentNode;
        }

        var root = document.scrollingElement || document.documentElement;
        if (root && root.scrollTop > 2) return false;
        return true;
    }

    function isFeedAtTop(target) {
        if (!isAtScrollTop(target)) return false;

        var first = null;
        for (var i = 0; i < FEED_ITEM_SELECTORS.length; i++) {
            first = document.querySelector(FEED_ITEM_SELECTORS[i]);
            if (first) break;
        }
        if (first) {
            var rect = first.getBoundingClientRect();
            // Item pertama sudah naik ke atas layar => feed sudah di-scroll.
            if (rect.height > 0 && rect.bottom <= 24) return false;
        }
        return true;
    }

    // =====================================================================
    // 4. FILTER TARGET SENTUH
    // =====================================================================
    function isOurUi(node) {
        var el = node;
        while (el && el !== document.body) {
            if (el.id && el.id.indexOf("tiktok-pc-ux-") === 0) return true;
            if (el.getAttribute) {
                var cls = el.getAttribute("class") || "";
                if (cls.indexOf("tiktok-pc-ux-") !== -1) return true;
            }
            el = el.parentNode;
        }
        return false;
    }

    function isEditable(node) {
        var el = node;
        while (el && el !== document.body) {
            var tag = el.tagName ? el.tagName.toLowerCase() : "";
            if (tag === "input" || tag === "textarea" || tag === "select") return true;
            if (el.isContentEditable) return true;
            if (el.getAttribute && el.getAttribute("role") === "textbox") return true;
            el = el.parentNode;
        }
        return false;
    }

    function isPlayerControl(node) {
        // Target tombol kecil (termasuk ikon di dalamnya) jangan dijadikan gesture.
        // Tombol raksasa (overlay player) tetap dianggap permukaan video.
        var el = node;
        var depth = 0;
        while (el && el !== document.body && depth < 4) {
            var tag = el.tagName ? el.tagName.toLowerCase() : "";
            if (tag === "button") {
                var rect = el.getBoundingClientRect();
                var vw = window.innerWidth || 360;
                var vh = window.innerHeight || 640;
                var isMediaSurface = rect.width >= vw * 0.6 && rect.height >= vh * 0.35;
                if (!isMediaSurface) return true;
            }
            el = el.parentNode;
            depth++;
        }

        // Rail aksi kanan (like/comment/share/follow) dan slider volume/progress.
        el = node;
        depth = 0;
        while (el && el !== document.body && depth < 10) {
            if (el.getAttribute) {
                var e2e = el.getAttribute("data-e2e") || "";
                var cls = el.getAttribute("class") || "";
                var role = el.getAttribute("role") || "";
                if (e2e.indexOf("like") !== -1 ||
                    e2e.indexOf("comment") !== -1 ||
                    e2e.indexOf("share") !== -1 ||
                    e2e.indexOf("follow") !== -1 ||
                    e2e.indexOf("volume") !== -1 ||
                    cls.indexOf("DivActionItem") !== -1 ||
                    cls.indexOf("DivActionBar") !== -1 ||
                    cls.indexOf("DivLike") !== -1 ||
                    role === "slider") {
                    return true;
                }
            }
            el = el.parentNode;
            depth++;
        }
        return false;
    }

    // =====================================================================
    // 5. STATE MUTE (localStorage)
    // =====================================================================
    function readStoredMute() {
        try {
            var raw = window.localStorage.getItem(STORAGE_KEY);
            if (raw === "1" || raw === "true") return true;
            if (raw === "0" || raw === "false") return false;
        } catch (e) {
            // localStorage bisa diblokir di WebView tertentu.
        }
        return null;
    }

    function writeStoredMute(value) {
        try {
            window.localStorage.setItem(STORAGE_KEY, value ? "1" : "0");
        } catch (e) {
            // Abaikan: state tetap jalan untuk sesi halaman ini.
        }
    }

    function syncMutePreference() {
        if (mutePrefSaved) return;

        var stored = readStoredMute();
        if (stored !== null) {
            muted = stored;
            mutePrefSaved = true;
            return;
        }

        // Belum ada preferensi: ikuti state video aktif tanpa memaksanya,
        // supaya autoplay muted TikTok tidak berubah sendiri.
        var video = getMainVideo();
        if (video) {
            muted = Boolean(video.muted);
        }
    }

    // Video yang sedang terlihat di tengah layar (yang ditonton user).
    function isOnScreen(video) {
        if (!video || !video.getBoundingClientRect) return false;
        var rect = video.getBoundingClientRect();
        if (rect.width < 60 || rect.height < 60) return false;
        var cx = (window.innerWidth || 360) / 2;
        var cy = (window.innerHeight || 640) / 2;
        return rect.left <= cx && rect.right >= cx && rect.top <= cy && rect.bottom >= cy;
    }

    function applyMuteToVideos() {
        var videos = document.querySelectorAll("video");
        var main = muted ? null : getMainVideo();
        for (var i = 0; i < videos.length; i++) {
            var v = videos[i];
            // Mute boleh diterapkan ke semua video. Unmute HANYA ke video yang
            // sedang ditonton: TikTok memuat/menyiapkan video tetangga dalam
            // keadaan muted, dan membunyikannya membuat audio terdengar dari
            // video yang gambarnya tidak tampil di layar.
            var want = muted ? true : (v === main || isOnScreen(v) ? false : v.muted);
            if (v.muted !== want) {
                v.muted = want;
            }
        }
    }

    function updateMuteButton() {
        var btn = document.getElementById(MUTE_BTN_ID);
        if (!btn) return;
        if (muted) {
            if (!btn.classList.contains("is-muted")) btn.classList.add("is-muted");
            btn.setAttribute("aria-label", "Nyalakan suara");
        } else {
            if (btn.classList.contains("is-muted")) btn.classList.remove("is-muted");
            btn.setAttribute("aria-label", "Matikan suara");
        }
    }

    function toggleMute() {
        muted = !muted;
        mutePrefSaved = true;
        writeStoredMute(muted);
        applyMuteToVideos();
        updateMuteButton();
    }

    function onMediaPlay(ev) {
        var target = ev.target;
        if (!target || !target.tagName) return;
        if (target.tagName.toLowerCase() !== "video") return;
        if (!mutePrefSaved || target.muted === muted) return;
        // Unmute hanya untuk video yang memang terlihat (lihat applyMuteToVideos).
        if (muted || isOnScreen(target) || target === getMainVideo()) {
            target.muted = muted;
        }
    }

    // =====================================================================
    // 6. AKSI TIKTOK
    // =====================================================================
    function switchVideo(direction) {
        var selectors = direction > 0 ? NEXT_SELECTORS : PREV_SELECTORS;
        var el = findClickable(selectors);
        if (el) {
            fireClick(resolveClickTarget(el));
            return;
        }
        // Fallback: geser container scroll satu layar. Feed desktop TikTok
        // biasanya menggulung di dalam elemen, bukan di window.
        var delta = direction * (window.innerHeight || 600);
        try { window.scrollBy(0, delta); } catch (e) {}
        var containers = document.querySelectorAll(
            '[class*=DivScrollContainer],[class*=DivBodyContainer],[class*=DivFeedContainer],main,[data-e2e=recommend-list]'
        );
        for (var i = 0; i < containers.length; i++) {
            var c = containers[i];
            if (c.scrollHeight > c.clientHeight + 40) {
                c.scrollTop += delta;
                break;
            }
        }
    }

    function closestButton(el) {
        var node = el;
        while (node && node !== document.body) {
            if (node.tagName && node.tagName.toLowerCase() === "button") return node;
            node = node.parentNode;
        }
        return null;
    }

    function findNearVideo(video, selectors) {
        if (!video) return null;
        var scope = video.parentElement;
        var depth = 0;
        while (scope && depth < 6) {
            var found = findWithin(scope, selectors);
            if (found) return found;
            scope = scope.parentElement;
            depth++;
        }
        return null;
    }

    function likeCurrentVideo(x, y) {
        // Animasi hati selalu tampil sebagai umpan balik tap.
        spawnHeart(x, y);

        var video = getMainVideo();
        var el = findNearVideo(video, LIKE_SELECTORS);
        if (!el) el = findClickable(LIKE_SELECTORS);
        if (!el) return;

        // Jangan membatalkan like yang sudah aktif (bila state-nya terbaca).
        var btn = closestButton(el);
        if (btn) {
            var pressed = btn.getAttribute("aria-pressed");
            var label = btn.getAttribute("aria-label") || "";
            if (pressed === "true" ||
                label.indexOf("Unlike") !== -1 || label.indexOf("unlike") !== -1) {
                return;
            }
        }

        fireClick(el);
    }

    function togglePlayPause() {
        var video = getMainVideo();
        var control = findNearVideo(video, PLAY_SELECTORS);
        if (!control) control = findClickable(PLAY_SELECTORS);

        if (control) {
            fireClick(resolveClickTarget(control));
            return;
        }

        // Fallback deterministik: kontrol elemen video langsung.
        if (!video) return;
        try {
            if (video.paused) {
                var promise = video.play();
                if (promise && typeof promise.catch === "function") {
                    promise.catch(function () {});
                }
            } else {
                video.pause();
            }
        } catch (e) {
            // Abaikan kegagalan play() (mis. autoplay policy).
        }
    }

    function spawnHeart(x, y) {
        if (!document.body) return;

        var heart = document.createElement("div");
        heart.className = HEART_CLASS;
        heart.style.left = x + "px";
        heart.style.top = y + "px";
        heart.innerHTML = HEART_ICON;
        document.body.appendChild(heart);

        var removed = false;
        function removeHeart() {
            if (removed) return;
            removed = true;
            if (heart.parentNode) heart.parentNode.removeChild(heart);
        }

        heart.addEventListener("animationend", removeHeart, false);
        heart.addEventListener("webkitAnimationEnd", removeHeart, false);
        window.setTimeout(removeHeart, 900);
    }

    function haptic() {
        try {
            if (navigator.vibrate) navigator.vibrate(12);
        } catch (e) {
            // Getaran opsional.
        }
    }

    // =====================================================================
    // 7. UI: TOMBOL MUTE, SEARCH, INDIKATOR PULL
    // =====================================================================
    function showElement(el, show) {
        if (!el) return;
        var next = show ? "inline-flex" : "none";
        if (el.style.display !== next) el.style.display = next;
    }

    function stopEvent(ev) {
        ev.stopPropagation();
    }

    function ensureMuteButton(show) {
        if (!document.body) return;
        var btn = document.getElementById(MUTE_BTN_ID);

        if (!btn) {
            btn = document.createElement("button");
            btn.id = MUTE_BTN_ID;
            btn.type = "button";
            btn.setAttribute("aria-label", "Matikan suara");
            // Wajib: fixed + pointer-events walau CSS belum termuat.
            btn.style.position = "fixed";
            btn.style.pointerEvents = "auto";
            btn.innerHTML = MUTE_ICON;

            btn.addEventListener("click", function (ev) {
                ev.preventDefault();
                ev.stopPropagation();
                toggleMute();
            }, false);
            btn.addEventListener("touchstart", stopEvent, false);
            btn.addEventListener("touchend", stopEvent, false);

            document.body.appendChild(btn);
        }

        showElement(btn, show);
        updateMuteButton();
    }

    function ensureSearchButton(show) {
        if (!document.body) return;
        var btn = document.getElementById(SEARCH_BTN_ID);

        if (!btn) {
            btn = document.createElement("button");
            btn.id = SEARCH_BTN_ID;
            btn.type = "button";
            btn.setAttribute("aria-label", "Cari");
            btn.style.position = "fixed";
            btn.style.pointerEvents = "auto";
            btn.innerHTML = SEARCH_ICON;

            btn.addEventListener("click", function (ev) {
                ev.preventDefault();
                ev.stopPropagation();
                try {
                    // Prioritaskan dialog input native lewat bridge Android.
                    // Tanpa query, /search hanya menampilkan "No results found".
                    if (window.TikTokPCBridge && typeof window.TikTokPCBridge.onSearchRequested === "function") {
                        window.TikTokPCBridge.onSearchRequested();
                        return;
                    }
                    // Fallback bila bridge tidak tersedia (mis. halaman non-TikTok).
                    var keyword = window.prompt("Cari di TikTok", "") || "";
                    keyword = keyword.trim();
                    if (keyword) {
                        window.location.href = "/search?q=" + encodeURIComponent(keyword) +
                            "&is_from_webapp=1&sender_device=pc";
                    }
                } catch (e) {
                    // Abaikan.
                }
            }, false);
            btn.addEventListener("touchstart", stopEvent, false);
            btn.addEventListener("touchend", stopEvent, false);

            document.body.appendChild(btn);
        }

        showElement(btn, show);
    }

    // Tombol pengaturan (kualitas video). Hanya tampil bila bridge Android ada.
    function ensureSettingsButton(show) {
        if (!document.body) return;
        var hasBridge = window.TikTokPCBridge &&
            typeof window.TikTokPCBridge.onSettingsRequested === "function";
        var btn = document.getElementById(SETTINGS_BTN_ID);

        if (!btn) {
            if (!hasBridge) return;
            btn = document.createElement("button");
            btn.id = SETTINGS_BTN_ID;
            btn.type = "button";
            btn.setAttribute("aria-label", "Kualitas video");
            btn.style.position = "fixed";
            btn.style.pointerEvents = "auto";
            btn.innerHTML = SETTINGS_ICON;

            btn.addEventListener("click", function (ev) {
                ev.preventDefault();
                ev.stopPropagation();
                try {
                    window.TikTokPCBridge.onSettingsRequested();
                } catch (e) {
                    // Abaikan.
                }
            }, false);
            btn.addEventListener("touchstart", stopEvent, false);
            btn.addEventListener("touchend", stopEvent, false);

            document.body.appendChild(btn);
        }

        showElement(btn, show && hasBridge);
    }

    function ensurePullIndicator(show) {
        if (!document.body) return null;
        var ind = document.getElementById(PULL_ID);

        if (!ind && show) {
            ind = document.createElement("div");
            ind.id = PULL_ID;
            ind.setAttribute("aria-hidden", "true");
            ind.style.position = "fixed";
            ind.style.pointerEvents = "none";
            ind.innerHTML = PULL_ICON;
            document.body.appendChild(ind);
        }
        if (!ind) return null;

        var next = show ? "flex" : "none";
        if (ind.style.display !== next) ind.style.display = next;
        if (!show) resetPullVisual();
        return ind;
    }

    function showPull(dist) {
        var ind = ensurePullIndicator(true);
        if (!ind) return;

        var capped = clamp(dist, 0, PULL_MAX_PX);
        if (!ind.classList.contains("tiktok-pc-ux-ptr-active")) {
            ind.classList.add("tiktok-pc-ux-ptr-active");
        }
        ind.style.opacity = String(Math.min(capped / 80, 1));
        ind.style.transform = "translate(-50%, " + Math.round(capped * 0.35 - 18) + "px)";

        var arrow = ind.querySelector(".tiktok-pc-ux-ptr-arrow");
        if (arrow) arrow.style.transform = "rotate(" + Math.round(capped * 2.2) + "deg)";

        if (capped >= PULL_TRIGGER_PX) {
            if (!ind.classList.contains("tiktok-pc-ux-ptr-ready")) {
                ind.classList.add("tiktok-pc-ux-ptr-ready");
            }
        } else if (ind.classList.contains("tiktok-pc-ux-ptr-ready")) {
            ind.classList.remove("tiktok-pc-ux-ptr-ready");
        }
    }

    function setPullReady() {
        var ind = document.getElementById(PULL_ID);
        if (!ind) return;

        if (ind.classList.contains("tiktok-pc-ux-ptr-active")) {
            ind.classList.remove("tiktok-pc-ux-ptr-active");
        }
        if (!ind.classList.contains("tiktok-pc-ux-ptr-ready")) {
            ind.classList.add("tiktok-pc-ux-ptr-ready");
        }
        ind.style.opacity = "1";
        ind.style.transform = "translate(-50%, " + Math.round(PULL_MAX_PX * 0.35 - 18) + "px)";

        var arrow = ind.querySelector(".tiktok-pc-ux-ptr-arrow");
        if (arrow) arrow.style.transform = "rotate(180deg)";
    }

    function resetPullVisual() {
        var ind = document.getElementById(PULL_ID);
        if (!ind) return;

        if (ind.classList.contains("tiktok-pc-ux-ptr-active")) {
            ind.classList.remove("tiktok-pc-ux-ptr-active");
        }
        if (ind.classList.contains("tiktok-pc-ux-ptr-ready")) {
            ind.classList.remove("tiktok-pc-ux-ptr-ready");
        }
        ind.style.opacity = "0";
        ind.style.transform = "translate(-50%, -18px)";

        var arrow = ind.querySelector(".tiktok-pc-ux-ptr-arrow");
        if (arrow) arrow.style.transform = "rotate(0deg)";
    }

    function triggerReload() {
        if (reloadPending) return;
        reloadPending = true;

        window.setTimeout(function () {
            try {
                window.location.reload();
            } catch (e) {
                reloadPending = false;
                resetPullVisual();
            }
        }, 180);
    }

    // =====================================================================
    // 7b. TUTUP MODAL ONBOARDING / "What would you like to watch"
    // =====================================================================
    var ONBOARDING_ID = "tiktok-pc-ux-onboard-closed";

    function dismissOnboarding() {
        try {
            // Modal TikTok untuk user baru (belum login) menghalangi interaksi.
            // Tutup hanya jika user belum pernah menutupnya di sesi ini.
            if (window.sessionStorage && sessionStorage.getItem(ONBOARDING_ID)) return;
            if (!document.body) return;

            // Cek murah dulu. Fungsi ini jalan tiap 1,5 detik selama modal belum
            // pernah muncul (mis. user sudah login). Membaca textContent seluruh
            // body menyalin ratusan KB teks (termasuk JSON data TikTok) setiap
            // kali dan membebani GC di HP kelas bawah. Modal onboarding selalu
            // berupa dialog/modal, jadi cukup periksa kandidat itu saja.
            var modalFound = false;
            var modalQueries = ['[role="dialog"],[aria-modal="true"]', '[class*="Modal"],[class*="modal"]'];
            for (var q = 0; q < modalQueries.length && !modalFound; q++) {
                var modals = document.querySelectorAll(modalQueries[q]);
                for (var m = 0; m < modals.length && m < 12; m++) {
                    if (/What would you like to watch on TikTok/i.test(modals[m].textContent || "")) {
                        modalFound = true;
                        break;
                    }
                }
            }
            if (!modalFound) return;

            // Cari elemen teks PALING KECIL yang mengandung headline.
            // Jangan ambil container besar (biasanya yang pertama cocok).
            var nodes = document.querySelectorAll("div,span,h1,h2,p");
            var headline = null;
            var bestArea = 1e9;
            for (var i = 0; i < nodes.length; i++) {
                // Hanya elemen daun: cek children dulu sebelum membaca textContent.
                if (nodes[i].children.length > 0) continue;
                var t = (nodes[i].textContent || "").trim();
                if (!/What would you like to watch on TikTok/i.test(t)) continue;
                var r = nodes[i].getBoundingClientRect();
                var area = r.width * r.height;
                if (r.width > 0 && area < bestArea) {
                    bestArea = area;
                    headline = nodes[i];
                }
            }
            if (!headline) return;

            var hr = headline.getBoundingClientRect();
            if (hr.width < 10 || hr.height < 10) return;

            // Tombol X ada di kanan atas headline. Cari elemen kecil yang
            // bisa diklik di sekitar sana, di seluruh dokumen.
            var all = document.querySelectorAll("button,[role=button],svg,[class*=Close],[class*=close],i");
            var best = null;
            var bestDist = 1e9;
            for (var j = 0; j < all.length; j++) {
                var c = all[j];
                var rect = c.getBoundingClientRect();
                if (rect.width < 8 || rect.height < 8 || rect.width > 70 || rect.height > 70) continue;
                var cx = rect.left + rect.width / 2;
                var cy = rect.top + rect.height / 2;
                if (cx < hr.right || cx > hr.right + 220) continue;
                if (cy < hr.top - 110 || cy > hr.top + 110) continue;
                var dist = (cx - hr.right) + Math.abs(cy - hr.top);
                if (dist < bestDist) { bestDist = dist; best = c; }
            }

            if (best) {
                best.click();
            } else {
                try {
                    document.dispatchEvent(new KeyboardEvent("keydown", {
                        key: "Escape", code: "Escape", keyCode: 27, which: 27, bubbles: true
                    }));
                } catch (e) {}
            }
            if (window.sessionStorage) sessionStorage.setItem(ONBOARDING_ID, "1");
        } catch (e) {}
    }

    // Pasang observer global: modal bisa muncul kapan saja (termasuk saat pindah halaman)
    // sehingga refreshUi saja tidak cukup.
    if (!window.__tiktokPcOnboardWatcherInstalled) {
        window.__tiktokPcOnboardWatcherInstalled = true;
        window.setInterval(dismissOnboarding, 1500);
    }

    // =====================================================================
    // 8. REFRESH UI (SPA)
    // =====================================================================
    function refreshUi() {
        if (!document.body) return;
        if (document.hidden) return;

        dismissOnboarding();

        var onVideo = isVideoDetailPage();
        var onFeed = isFeedPage();

        syncMutePreference();
        if (mutePrefSaved) applyMuteToVideos();

        // Mute berguna di halaman video maupun feed (feed desktop juga memutar video).
        ensureMuteButton(onVideo || onFeed);
        ensureSearchButton(onFeed);
        ensureSettingsButton(onVideo || onFeed);
        ensurePullIndicator(onFeed);
        updateMuteButton();
        // Jangan cabut listener di tengah gesture tarik.
        if (!pulling) updateBlockingTouchMove(onFeed && isFeedAtTop(document.body));
    }

    function scheduleRefresh(delay) {
        if (refreshTimer) return;
        refreshTimer = window.setTimeout(function () {
            refreshTimer = 0;
            try {
                refreshUi();
            } catch (e) {
                // Jangan sampai satu error mematikan loop refresh.
            }
        }, typeof delay === "number" ? delay : 180);
    }

    function startObserver() {
        if (observer || !document.body) return;

        var Ctor = window.MutationObserver || window.WebKitMutationObserver;
        if (!Ctor) return;

        observer = new Ctor(function () {
            // 400 ms cukup responsif untuk tombol UI, tetapi tidak menjalankan
            // refreshUi (yang memicu layout) berkali-kali per detik saat video diputar.
            scheduleRefresh(400);
        });
        observer.observe(document.body, { childList: true, subtree: true });
    }

    // =====================================================================
    // 9. GESTURE SENTUH
    // =====================================================================
    function clearLongTimer() {
        if (longTimer) {
            window.clearTimeout(longTimer);
            longTimer = 0;
        }
    }

    function cancelGesture() {
        clearLongTimer();
        gesture = null;
        if (pulling) {
            pulling = false;
            pullDist = 0;
            resetPullVisual();
        }
    }

    function handleTap(x, y) {
        var now = Date.now();

        if (lastTapAt && now - lastTapAt <= DOUBLE_TAP_MS &&
            Math.abs(x - lastTapX) <= 48 && Math.abs(y - lastTapY) <= 48) {
            lastTapAt = 0;
            likeCurrentVideo(x, y);
            return true;
        }

        lastTapAt = now;
        lastTapX = x;
        lastTapY = y;
        return false;
    }

    function preventDefaultSafe(ev) {
        if (!ev.cancelable) return;
        try {
            ev.preventDefault();
        } catch (e) {
            // Listener passive; abaikan.
        }
    }

    function onTouchStart(ev) {
        if (!ev.touches || ev.touches.length !== 1) {
            cancelGesture();
            return;
        }

        var touch = ev.touches[0];
        var target = ev.target || touch.target;
        if (!target) return;

        // Bersihkan sisa gesture lama sebelum memutuskan gesture baru.
        cancelGesture();

        if (isOurUi(target) || isEditable(target) || isPlayerControl(target)) return;

        var onVideo = isVideoDetailPage();
        var onFeed = isFeedPage();
        if (!onVideo && !onFeed) return;

        // Di feed gesture hanya di area video; di halaman detail seluruh layar
        // adalah video, jadi tidak perlu cek titik.
        if (!onVideo && !pointInVideoArea(touch.clientX, touch.clientY)) return;

        gesture = {
            x: touch.clientX,
            y: touch.clientY,
            at: Date.now(),
            moved: false,
            longFired: false,
            onVideo: onVideo,
            onFeed: onFeed,
            atTop: onFeed ? isFeedAtTop(target) : false
        };

        // Long-press 500 ms => pause/play.
        longTimer = window.setTimeout(function () {
            longTimer = 0;
            if (!gesture || gesture.moved || gesture.longFired) return;
            gesture.longFired = true;
            lastTapAt = 0;
            haptic();
            togglePlayPause();
        }, LONG_PRESS_MS);
    }

    function onTouchMove(ev) {
        if (!gesture) return;

        if (!ev.touches || ev.touches.length !== 1) {
            cancelGesture();
            return;
        }

        var touch = ev.touches[0];
        var dx = touch.clientX - gesture.x;
        var dy = touch.clientY - gesture.y;
        var absX = dx < 0 ? -dx : dx;
        var absY = dy < 0 ? -dy : dy;

        if (!gesture.moved && (absX > MOVE_CANCEL_PX || absY > MOVE_CANCEL_PX)) {
            gesture.moved = true;
            clearLongTimer();
        }

        if (!gesture.onFeed || !gesture.atTop) return;

        if (pulling) {
            pullDist = clamp(dy - 8, 0, PULL_MAX_PX);
            showPull(pullDist);
            return;
        }

        // Tarik ke bawah dari posisi paling atas.
        if (dy > 10 && absY > absX) {
            pulling = true;
            gesture.moved = true;
            clearLongTimer();
            pullDist = clamp(dy - 8, 0, PULL_MAX_PX);

            showPull(pullDist);
        }
    }

    // Listener touchmove NON-passive terpisah yang hanya memanggil preventDefault
    // saat pull-to-refresh berjalan. Listener ini hanya dipasang selama feed
    // berada di paling atas; di luar itu semua touchmove bersifat passive
    // sehingga scroll/swipe tidak perlu menunggu main thread TikTok yang sibuk.
    var blockingMoveInstalled = false;

    function onTouchMoveBlocking(ev) {
        if (pulling && ev.cancelable) {
            try {
                ev.preventDefault();
            } catch (e) {
                // Abaikan.
            }
        }
    }

    function updateBlockingTouchMove(needed) {
        if (needed === blockingMoveInstalled) return;
        blockingMoveInstalled = needed;
        if (needed) {
            addTouchListener("touchmove", onTouchMoveBlocking, { passive: false, capture: true });
        } else {
            try {
                document.removeEventListener("touchmove", onTouchMoveBlocking, { capture: true });
            } catch (e) {
                document.removeEventListener("touchmove", onTouchMoveBlocking, true);
            }
        }
    }

    // Scroll tidak selalu memicu MutationObserver, jadi cek ulang posisi
    // "paling atas" setelah scroll berhenti (debounce, passive).
    var atTopCheckTimer = 0;

    function onScrollForPull() {
        if (atTopCheckTimer) window.clearTimeout(atTopCheckTimer);
        atTopCheckTimer = window.setTimeout(function () {
            atTopCheckTimer = 0;
            if (pulling) return;
            updateBlockingTouchMove(isFeedPage() && isFeedAtTop(document.body));
        }, 150);
    }

    function onTouchEnd(ev) {
        clearLongTimer();

        var g = gesture;
        gesture = null;

        if (!g) {
            if (pulling) {
                pulling = false;
                pullDist = 0;
                resetPullVisual();
            }
            return;
        }

        var touch = ev.changedTouches && ev.changedTouches[0] ? ev.changedTouches[0] : null;
        var endX = touch ? touch.clientX : g.x;
        var endY = touch ? touch.clientY : g.y;
        var dx = endX - g.x;
        var dy = endY - g.y;
        var absX = dx < 0 ? -dx : dx;
        var absY = dy < 0 ? -dy : dy;
        var duration = Date.now() - g.at;

        // Long-press sudah menangani aksinya; jangan picu swipe/tap.
        if (g.longFired) {
            preventDefaultSafe(ev);
            return;
        }

        if (pulling) {
            var dist = pullDist;
            pulling = false;
            pullDist = 0;

            if (dist >= PULL_TRIGGER_PX) {
                setPullReady();
                triggerReload();
            } else {
                resetPullVisual();
            }
            preventDefaultSafe(ev);
            return;
        }

        // Swipe vertikal => video berikutnya (atas) / sebelumnya (bawah).
        // Berlaku di feed maupun halaman detail video.
        var canSwitch = g.onVideo || g.onFeed;
        if (canSwitch && absY >= SWIPE_MIN_PX && absY > absX * 1.15 &&
            duration <= SWIPE_MAX_MS) {
            lastTapAt = 0;
            preventDefaultSafe(ev);
            switchVideo(dy < 0 ? 1 : -1);
            return;
        }

        // Tap / double-tap. Klik sintetis setelah double-tap dicegah agar
        // TikTok tidak ikut pause/play karena tap kedua.
        if (!g.moved && absX < MOVE_CANCEL_PX && absY < MOVE_CANCEL_PX && duration < 350) {
            if (handleTap(endX, endY)) preventDefaultSafe(ev);
        }
    }

    function onTouchCancel() {
        clearLongTimer();
        gesture = null;

        if (pulling) {
            pulling = false;
            pullDist = 0;
            resetPullVisual();
        }
    }

    function addTouchListener(type, fn, options) {
        try {
            document.addEventListener(type, fn, options);
        } catch (e) {
            document.addEventListener(type, fn, false);
        }
    }

    function installGestureListeners() {
        // Capture: tetap menerima event walau TikTok memanggil stopPropagation.
        addTouchListener("touchstart", onTouchStart, { passive: true, capture: true });
        addTouchListener("touchmove", onTouchMove, { passive: true, capture: true });
        addTouchListener("touchend", onTouchEnd, { passive: false, capture: true });
        addTouchListener("touchcancel", onTouchCancel, { passive: true, capture: true });
        addTouchListener("scroll", onScrollForPull, { passive: true, capture: true });
    }

    // =====================================================================
    // 10. BOOT & API PUBLIK
    // =====================================================================
    function installUi() {
        if (uiInstalled) return;
        if (!document.body) return;

        uiInstalled = true;

        installGestureListeners();
        startObserver();

        // Jaring pengaman untuk SPA yang jarang memutasi DOM.
        window.setInterval(function () {
            refreshUi();
        }, 3000);

        window.addEventListener("popstate", function () {
            scheduleRefresh(0);
        }, false);

        // Media event tidak bubbling; capture agar tetap tertangkap.
        document.addEventListener("play", onMediaPlay, true);
    }

    function boot() {
        if (!document.body) {
            if (bootAttempts < 40) {
                bootAttempts++;
                window.setTimeout(boot, 200);
            }
            return;
        }

        installUi();
        refreshUi();
    }

    window.__tiktokPcUxInit = boot;

    if (document.readyState === "loading") {
        document.addEventListener("DOMContentLoaded", boot, false);
    } else {
        boot();
    }
})();
