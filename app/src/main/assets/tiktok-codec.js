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
})();
