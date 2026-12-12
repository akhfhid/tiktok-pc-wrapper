/**
 * TikTok PC View — Codec Guard (ES5, dijalankan di AWAL dokumen)
 *
 * Masalah:
 * Dengan User-Agent Chrome Windows, player web desktop TikTok memilih varian
 * video dari daftar `bitrateInfo`. Daftar itu berisi H.264 dan juga H.265
 * (`bytevc1` / `hvc1` / `hev1`, sebagian video-only) serta `bytevc2`.
 * Player memilih H.265 bila browser melaporkan dukungan lewat
 * `canPlayType` / `MediaSource.isTypeSupported` / `mediaCapabilities`.
 * Android WebView melaporkan "didukung" di banyak HP karena ada decoder
 * hardware HEVC, padahal decoder tersebut sering tidak sanggup dengan stream
 * TikTok desktop: beberapa frame pertama tampil, lalu decoder berhenti
 * mengeluarkan frame sementara track audio (AAC) tetap berjalan sampai habis.
 *
 * Solusi:
 * Laporkan H.265/H.266 sebagai TIDAK didukung sehingga player TikTok memakai
 * varian H.264 (avc1) yang didekode stabil di semua perangkat Android.
 * H.264, VP9, AV1, dan audio tidak disentuh.
 *
 * Bagian 5 membatasi varian resolusi stream (bitrateInfo) agar tidak melebihi
 * resolusi layar fisik (minimal 720p), supaya SoC kelas bawah tidak mendekode
 * 1080p yang tidak terlihat bedanya di layar 720 px.
 *
 * Skrip ini harus berjalan SEBELUM skrip TikTok (WebViewCompat
 * .addDocumentStartJavaScript); bila fitur itu tidak ada, Kotlin menyuntiknya
 * sedini mungkin sebagai fallback. Aman dijalankan berulang kali.
 */
(function () {
    "use strict";

    if (window.__tiktokPcCodecGuard) return;
    window.__tiktokPcCodecGuard = true;

    // hvc1/hev1 = HEVC (H.265), bytevc1 = nama HEVC internal ByteDance,
    // bytevc2/vvc1/vvi1 = VVC (H.266).
    var BLOCKED_CODEC = /(^|[^a-z0-9])(hvc1|hev1|hevc|h265|h\.265|bytevc1|bytevc2|vvc1|vvi1)/i;

    function isBlocked(type) {
        return typeof type === "string" && BLOCKED_CODEC.test(type);
    }

    // Wrapper tetap terlihat "native" bila halaman memeriksa toString().
    function disguise(wrapper, original) {
        try {
            Object.defineProperty(wrapper, "toString", {
                value: function () { return Function.prototype.toString.call(original); },
                configurable: true,
                writable: true
            });
        } catch (e) {
            // Abaikan.
        }
        return wrapper;
    }

    function resolved(value) {
        if (typeof Promise === "function") return Promise.resolve(value);
        return value;
    }

    // 1. <video>.canPlayType("video/mp4; codecs=hvc1...") -> ""
    try {
        var mediaProto = window.HTMLMediaElement && window.HTMLMediaElement.prototype;
        if (mediaProto && typeof mediaProto.canPlayType === "function") {
            var origCanPlayType = mediaProto.canPlayType;
            mediaProto.canPlayType = disguise(function (type) {
                if (isBlocked(type)) return "";
                return origCanPlayType.apply(this, arguments);
            }, origCanPlayType);
        }
    } catch (e) {
        // Abaikan.
    }

    // 2. MediaSource.isTypeSupported(...) -> false (termasuk ManagedMediaSource)
    function patchIsTypeSupported(Ctor) {
        try {
            if (!Ctor || typeof Ctor.isTypeSupported !== "function") return;
            var orig = Ctor.isTypeSupported;
            Ctor.isTypeSupported = disguise(function (type) {
                if (isBlocked(type)) return false;
                return orig.apply(this, arguments);
            }, orig);
        } catch (e) {
            // Abaikan.
        }
    }
    patchIsTypeSupported(window.MediaSource);
    patchIsTypeSupported(window.ManagedMediaSource);
    patchIsTypeSupported(window.WebKitMediaSource);

    // 3. navigator.mediaCapabilities.decodingInfo({video: {contentType}})
    try {
        var caps = navigator.mediaCapabilities;
        if (caps && typeof caps.decodingInfo === "function") {
            var origDecodingInfo = caps.decodingInfo;
            var patchedDecodingInfo = disguise(function (config) {
                var video = config && config.video;
                if (video && isBlocked(video.contentType)) {
                    return resolved({
                        supported: false,
                        smooth: false,
                        powerEfficient: false,
                        configuration: config
                    });
                }
                return origDecodingInfo.apply(this, arguments);
            }, origDecodingInfo);
            var capsProto = Object.getPrototypeOf(caps);
            if (capsProto && capsProto.decodingInfo === origDecodingInfo) {
                capsProto.decodingInfo = patchedDecodingInfo;
            } else {
                caps.decodingInfo = patchedDecodingInfo;
            }
        }
    } catch (e) {
        // Abaikan.
    }

    // 4. WebCodecs: VideoDecoder.isConfigSupported({codec: "hvc1..."})
    try {
        var VD = window.VideoDecoder;
        if (VD && typeof VD.isConfigSupported === "function") {
            var origIsConfigSupported = VD.isConfigSupported;
            VD.isConfigSupported = disguise(function (config) {
                if (config && isBlocked(config.codec)) {
                    return resolved({ supported: false, config: config });
                }
                return origIsConfigSupported.apply(this, arguments);
            }, origIsConfigSupported);
        }
    } catch (e) {
        // Abaikan.
    }

    // =====================================================================
    // 5. BATASI RESOLUSI STREAM KE RESOLUSI LAYAR FISIK
    // ---------------------------------------------------------------------
    // Data item TikTok web menyimpan daftar varian stream di
    // `video.bitrateInfo` (GearName mis. "normal_720_0", "adapt_lowest_1080_1",
    // UrlKey mis. "..._h264_720p_..."). Player desktop bebas memilih 1080p
    // walau layar HP hanya 720 px. Di SoC kelas bawah (mis. Helio G85 +
    // Mali-G52 MC2) 1080p H.264 bitrate tinggi membuat video patah-patah.
    // Varian di atas resolusi layar fisik dibuang SELAMA masih ada varian
    // yang lebih kecil; bila bentuk data tidak dikenali, data dibiarkan apa adanya.
    // =====================================================================
    var MIN_CAP = 720;

    function physicalShortSide() {
        try {
            var w = (window.screen && window.screen.width) || 0;
            var h = (window.screen && window.screen.height) || 0;
            var dpr = window.devicePixelRatio || 1;
            var css = Math.min(w || h, h || w);
            return css ? Math.round(css * dpr) : 0;
        } catch (e) {
            return 0;
        }
    }

    // Pengaturan "Kualitas video" dari aplikasi (VideoQualityPrefs):
    //   > 0 : batas tetap (mis. 540 untuk "Hemat"), 0 : tanpa batas,
    //   lainnya / tidak ada : otomatis sesuai layar fisik (minimal 720p).
    var configuredCap = window.__tiktokPcQualityCap;
    var RES_CAP;
    if (typeof configuredCap === "number" && configuredCap > 0) {
        RES_CAP = configuredCap;
    } else if (configuredCap === 0) {
        RES_CAP = 0;
    } else {
        RES_CAP = Math.max(MIN_CAP, physicalShortSide());
    }
    window.__tiktokPcResolutionCap = RES_CAP;

    function gearResolution(entry) {
        if (!entry || typeof entry !== "object") return 0;
        var addr = entry.PlayAddr || entry.playAddr;
        if (addr && typeof addr === "object") {
            var aw = Number(addr.Width || addr.width) || 0;
            var ah = Number(addr.Height || addr.height) || 0;
            if (aw && ah) return Math.min(aw, ah);
            var key = String(addr.UrlKey || addr.urlKey || "");
            var mk = /_(\d{3,4})p_/.exec(key);
            if (mk) return Number(mk[1]);
        }
        var name = String(entry.GearName || entry.gearName || "");
        var mg = /(?:^|_)(\d{3,4})(?:_|$)/.exec(name);
        if (mg) return Number(mg[1]);
        return 0;
    }

    function capBitrateList(list) {
        var keep = [];
        var knownKept = 0;
        var dropped = 0;
        var smallest = 0;
        for (var i = 0; i < list.length; i++) {
            var res = gearResolution(list[i]);
            if (res && (!smallest || res < smallest)) smallest = res;
            if (res && res > RES_CAP) {
                dropped++;
                continue;
            }
            if (res) knownKept++;
            keep.push(list[i]);
        }
        if (!dropped) return list;
        if (!knownKept) {
            // Semua varian yang dikenal di atas batas (mis. batas 540 tetapi hanya
            // ada 720/1080): pakai varian terkecil yang tersedia, jangan kosongkan.
            keep = [];
            for (var j = 0; j < list.length; j++) {
                var r = gearResolution(list[j]);
                if (!r || r === smallest) keep.push(list[j]);
            }
        }
        return keep.length ? keep : list;
    }

    function capTree(root, maxNodes) {
        var stack = [root];
        var depth = [0];
        var visited = 0;
        while (stack.length) {
            var node = stack.pop();
            var d = depth.pop();
            if (!node || typeof node !== "object" || d > 16) continue;
            if (++visited > maxNodes) return;
            if (Array.isArray(node)) {
                for (var i = 0; i < node.length; i++) {
                    if (node[i] && typeof node[i] === "object") {
                        stack.push(node[i]);
                        depth.push(d + 1);
                    }
                }
                continue;
            }
            if (Array.isArray(node.bitrateInfo) && node.bitrateInfo.length > 1) {
                node.bitrateInfo = capBitrateList(node.bitrateInfo);
            }
            for (var k in node) {
                if (!Object.prototype.hasOwnProperty.call(node, k)) continue;
                var child = node[k];
                if (child && typeof child === "object") {
                    stack.push(child);
                    depth.push(d + 1);
                }
            }
        }
    }

    // Data awal (rehydration) & respons XHR/axios di-parse lewat JSON.parse.
    // Kualitas "Tinggi" (batas 0): jangan pasang hook sama sekali.
    if (RES_CAP > 0) try {
        var origParse = JSON.parse;
        JSON.parse = disguise(function (text) {
            var result = origParse.apply(this, arguments);
            if (typeof text === "string" && text.length > 200 &&
                text.indexOf("bitrateInfo") !== -1) {
                try { capTree(result, 400000); } catch (e) { /* abaikan */ }
            }
            return result;
        }, origParse);
    } catch (e) {
        // Abaikan.
    }

    // Respons fetch() API TikTok (feed / item detail).
    if (RES_CAP > 0) try {
        var RespProto = window.Response && window.Response.prototype;
        if (RespProto && typeof RespProto.json === "function") {
            var origJson = RespProto.json;
            RespProto.json = disguise(function () {
                var url = String(this.url || "");
                var promise = origJson.apply(this, arguments);
                if (url.indexOf("/api/") === -1 || !promise || typeof promise.then !== "function") {
                    return promise;
                }
                return promise.then(function (data) {
                    try { capTree(data, 400000); } catch (e) { /* abaikan */ }
                    return data;
                });
            }, origJson);
        }
    } catch (e) {
        // Abaikan.
    }
})();
