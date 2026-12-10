package com.example

import android.content.Context
import android.content.SharedPreferences
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import okhttp3.OkHttpClient
import okhttp3.Request
import org.json.JSONArray
import org.json.JSONObject
import java.io.IOException
import java.util.concurrent.TimeUnit

/**
 * Konfigurasi selektor DOM TikTok yang bisa diperbarui tanpa rebuild APK.
 *
 * Sumber data berurutan:
 * 1. Cache SharedPreferences hasil fetch remote.
 * 2. assets/selectors.json yang dibundel di APK.
 * 3. Fallback minimal di dalam kode (hanya bila asset tidak terbaca).
 *
 * Perbaikan selektor cukup dengan mengubah selectors.json di repo lalu push ke
 * branch main; aplikasi mengambilnya saat dibuka.
 */
object RemoteSelectorConfig {

    data class SelectorSet(
        val version: Int,
        val updatedAt: String,
        val selectors: Map<String, List<String>>
    )

    const val DEFAULT_URL =
        "https://raw.githubusercontent.com/akhfhid/tiktok-pc-wrapper/main/app/src/main/assets/selectors.json"

    private const val PREFS_NAME = "tiktok_pc_remote_config"
    private const val KEY_SELECTORS_JSON = "selectors_json"
    private const val ASSET_NAME = "selectors.json"
    private const val MAX_BODY_CHARS = 64 * 1024

    /** Cadangan terakhir bila assets/selectors.json tidak ada atau rusak. */
    private const val BUILT_IN_FALLBACK_JSON: String =
        """{"version":1,"updatedAt":"builtin","selectors":{"sidebar":["[class*=\"DivSideNavContainer\"]"],"header":["#header","[class*=\"DivHeaderContainer\"]"],"feedItem":["[data-e2e=\"recommend-list-item-container\"]"],"feedVideoWrapper":["[data-e2e=\"feed-video\"]"],"videoWrapper":["[class*=\"DivBasicPlayerWrapper\"]"],"actionRail":["[class*=\"DivActionItemContainer\"]"],"caption":["[class*=\"DivContentInfo\"]"],"commentPanel":["[data-e2e=\"comment-list\"]"],"followButton":["[data-e2e=\"browse-follow\"]"],"likeButton":["[data-e2e=\"like-icon\"]"]}}"""

    private val okHttpClient: OkHttpClient by lazy {
        OkHttpClient.Builder()
            .connectTimeout(15, TimeUnit.SECONDS)
            .readTimeout(20, TimeUnit.SECONDS)
            .followRedirects(true)
            .followSslRedirects(true)
            .build()
    }

    private val builtInFallback: SelectorSet by lazy {
        parse(BUILT_IN_FALLBACK_JSON) ?: SelectorSet(1, "builtin", emptyMap())
    }

    /** Nilai default dari assets/selectors.json bila remote gagal. */
    fun defaults(context: Context): SelectorSet {
        val raw = try {
            context.assets.open(ASSET_NAME).bufferedReader().use { it.readText() }
        } catch (_: Exception) {
            null
        }
        return parse(raw) ?: builtInFallback
    }

    /** Ambil dari cache SharedPreferences (atau default). */
    fun current(context: Context): SelectorSet {
        val cached = try {
            preferences(context).getString(KEY_SELECTORS_JSON, null)
        } catch (_: Exception) {
            null
        }
        return parse(cached) ?: defaults(context)
    }

    /** Ambil dari network, simpan ke cache bila valid. Panggil dari coroutine. */
    suspend fun refresh(context: Context, url: String = DEFAULT_URL): Result<SelectorSet> =
        withContext(Dispatchers.IO) {
            try {
                val request = Request.Builder()
                    .url(url)
                    .header("Accept", "application/json")
                    // Hindari cache perantara agar perubahan cepat terlihat
                    .header("Cache-Control", "no-cache")
                    .get()
                    .build()

                okHttpClient.newCall(request).execute().use { response ->
                    if (!response.isSuccessful) {
                        throw IOException("HTTP ${response.code}")
                    }

                    val body = response.body?.string().orEmpty()
                    if (body.length > MAX_BODY_CHARS) {
                        throw IOException("Konfigurasi selektor terlalu besar")
                    }

                    val parsed = parse(body)
                        ?: throw IOException("Konfigurasi selektor tidak valid")

                    // Simpan bentuk kanonik: hanya field yang dikenal dan list yang bersih.
                    preferences(context).edit()
                        .putString(KEY_SELECTORS_JSON, toJsJson(parsed))
                        .apply()

                    Result.success(parsed)
                }
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                Result.failure(e)
            }
        }

    /** Serialisasi ke JSON string untuk disuntikkan ke halaman. */
    fun toJsJson(set: SelectorSet): String {
        return try {
            val selectorObject = JSONObject()
            set.selectors.forEach { (name, patterns) ->
                val array = JSONArray()
                patterns.forEach { pattern -> array.put(pattern) }
                selectorObject.put(name, array)
            }

            JSONObject()
                .put("version", set.version)
                .put("updatedAt", set.updatedAt)
                .put("selectors", selectorObject)
                .toString()
        } catch (_: Exception) {
            // Serialisasi hanya memakai tipe dasar, tetapi tetap jaga agar tidak crash.
            BUILT_IN_FALLBACK_JSON
        }
    }

    private fun preferences(context: Context): SharedPreferences =
        (context.applicationContext ?: context)
            .getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)

    /**
     * Parse sekaligus validasi. Mengembalikan null bila version tidak ada/tidak
     * valid, selectors bukan object, atau semua list selektor kosong.
     */
    private fun parse(raw: String?): SelectorSet? {
        if (raw.isNullOrBlank()) return null

        return try {
            val root = JSONObject(raw)
            if (!root.has("version")) return null

            val version = root.optInt("version", -1)
            if (version <= 0) return null

            val selectorObject = root.optJSONObject("selectors") ?: return null
            val selectors = LinkedHashMap<String, List<String>>()

            val keys = selectorObject.keys()
            while (keys.hasNext()) {
                val name = keys.next()
                if (name.isBlank()) continue

                val patterns = readSelectorList(selectorObject.opt(name)) ?: continue
                if (patterns.isNotEmpty()) {
                    selectors[name] = patterns
                }
            }

            // Semua list kosong berarti konfigurasi tidak berguna.
            if (selectors.isEmpty()) return null

            SelectorSet(
                version = version,
                updatedAt = root.optString("updatedAt", ""),
                selectors = selectors
            )
        } catch (_: Exception) {
            null
        }
    }

    /** Terima array string (format resmi) atau string tunggal, buang yang kosong. */
    private fun readSelectorList(value: Any?): List<String>? {
        val items: List<Any?> = when (value) {
            is JSONArray -> (0 until value.length()).map { index -> value.opt(index) }
            is String -> listOf(value)
            else -> return null
        }

        return items
            .mapNotNull { it as? String }
            .map { it.trim() }
            .filter { it.isNotEmpty() }
            .distinct()
    }
}
