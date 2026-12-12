package com.example

import android.app.ActivityManager
import android.content.Context

/**
 * Pengaturan kualitas video yang dipilih user (disimpan di SharedPreferences).
 *
 * Nilainya diteruskan ke assets/tiktok-codec.js sebagai
 * `window.__tiktokPcQualityCap`:
 * - angka > 0 : batas resolusi (sisi pendek, mis. 540) untuk varian `bitrateInfo`
 * - 0         : tanpa batas (player TikTok bebas memilih)
 * - -1        : batas otomatis sesuai resolusi layar fisik (minimal 720p)
 */
enum class VideoQuality(val prefValue: String) {
    /** Otomatis: 540p di HP RAM kecil, selain itu sesuai resolusi layar. */
    AUTO("auto"),

    /** Hemat data & ringan: maksimal 540p. */
    SAVER("saver"),

    /** Tinggi: tanpa batas resolusi. */
    HIGH("high");

    companion object {
        fun fromPref(value: String?): VideoQuality =
            entries.firstOrNull { it.prefValue == value } ?: AUTO
    }
}

object VideoQualityPrefs {

    private const val PREFS_NAME = "tiktok_pc_settings"
    private const val KEY_VIDEO_QUALITY = "video_quality"

    const val SAVER_CAP = 540
    const val NO_CAP = 0
    const val SCREEN_CAP = -1

    /** Batas RAM untuk dianggap "HP RAM kecil" (HP 4 GB melaporkan ~3,6–3,8 GiB). */
    private const val LOW_RAM_THRESHOLD_BYTES = 4_608L * 1024L * 1024L // 4,5 GiB

    fun get(context: Context): VideoQuality {
        val prefs = context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
        return VideoQuality.fromPref(prefs.getString(KEY_VIDEO_QUALITY, null))
    }

    fun set(context: Context, quality: VideoQuality) {
        context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
            .edit()
            .putString(KEY_VIDEO_QUALITY, quality.prefValue)
            .apply()
    }

    /** true untuk perangkat low-RAM atau RAM total ≤ 4,5 GiB. */
    fun isLowMemoryDevice(context: Context): Boolean {
        val am = context.getSystemService(Context.ACTIVITY_SERVICE) as? ActivityManager
            ?: return false
        if (am.isLowRamDevice) return true
        val info = ActivityManager.MemoryInfo()
        am.getMemoryInfo(info)
        return info.totalMem in 1..LOW_RAM_THRESHOLD_BYTES
    }

    /** Nilai `window.__tiktokPcQualityCap` untuk pengaturan saat ini. */
    fun resolveCap(context: Context): Int = when (get(context)) {
        VideoQuality.SAVER -> SAVER_CAP
        VideoQuality.HIGH -> NO_CAP
        VideoQuality.AUTO -> if (isLowMemoryDevice(context)) SAVER_CAP else SCREEN_CAP
    }
}
