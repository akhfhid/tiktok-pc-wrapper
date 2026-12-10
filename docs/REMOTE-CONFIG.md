# Konfigurasi Selektor Remote

Dokumen ini menjelaskan `selectors.json`, cara memperbaruinya, dan mekanisme cache/fallback
pada `RemoteSelectorConfig`.

## 1. Kenapa selektor perlu remote config

Restyle TikTok PC bergantung pada selektor DOM, misalnya
`[class*="DivSideNavContainer"]` atau `[data-e2e="feed-video"]`. TikTok dapat mengubah
struktur HTML, mengganti nama class obfuscated, atau menghapus atribut `data-e2e` kapan saja.
Tanpa remote config, setiap perubahan seperti itu memaksa rebuild APK lalu distribusi ulang.

Dengan `selectors.json` yang diambil dari repository, perbaikan selektor cukup berupa commit
ke branch `main`. Aplikasi memakai konfigurasi baru pada peluncuran berikutnya tanpa rebuild.

## 2. Berkas terkait

| Berkas | Peran |
| --- | --- |
| `app/src/main/assets/selectors.json` | Konfigurasi default yang dibundel di APK |
| `app/src/main/java/com/example/RemoteSelectorConfig.kt` | Loader, validator, cache, dan serializer |
| `docs/REMOTE-CONFIG.md` | Dokumentasi ini |

URL default:

```
https://raw.githubusercontent.com/akhfhid/tiktok-pc-wrapper/main/app/src/main/assets/selectors.json
```

## 3. Skema `selectors.json`

```json
{
  "version": 1,
  "updatedAt": "2026-12-10",
  "selectors": {
    "sidebar": ["[class*=\"DivSideNavContainer\"]", "[class*=\"DivFixedContentContainer\"]"],
    "header": ["#header", "[class*=\"DivHeaderContainer\"]"]
  }
}
```

| Field | Tipe | Wajib | Keterangan |
| --- | --- | --- | --- |
| `version` | integer > 0 | Ya | Versi konfigurasi; naikkan setiap kali isi diubah |
| `updatedAt` | string | Tidak | Tanggal pembaruan, format `YYYY-MM-DD` |
| `selectors` | object | Ya | Pemetaan nama kelompok ke array selektor CSS |

Aturan validasi yang diterapkan aplikasi:

- `version` harus ada dan bernilai lebih besar dari 0.
- `selectors` harus object dan minimal satu kelompok memiliki selektor.
- Setiap kelompok harus berupa array string; string tunggal juga diterima.
- String kosong dibuang, duplikat dihapus.
- Bila semua kelompok kosong, konfigurasi ditolak dan cache lama dipertahankan.

Kelompok selektor yang dipakai saat ini:

| Key | Sasaran |
| --- | --- |
| `sidebar` | Sidebar navigasi kiri desktop |
| `header` | Header atas, termasuk tab For You/Following |
| `feedItem` | Satu kartu feed vertikal |
| `feedVideoWrapper` | Wrapper video di dalam feed |
| `videoWrapper` | Wrapper player video |
| `actionRail` | Kolom tombol aksi kanan (like, komentar, share) |
| `caption` | Area caption dan info author |
| `commentPanel` | Panel komentar |
| `followButton` | Tombol follow |
| `likeButton` | Tombol like |

Urutan di dalam array adalah urutan percobaan: selektor pertama yang cocok dipakai, sisanya
menjadi cadangan. Karena itu, menambahkan fallback baru ke kelompok yang sudah ada adalah
perbaikan yang aman dan langsung berlaku tanpa menyentuh kode aplikasi.

## 4. Cara update

1. Edit `app/src/main/assets/selectors.json` di repository.
2. Pastikan JSON valid dan naikkan `version`, lalu perbarui `updatedAt`.
3. Commit dan push ke branch `main` (lewat pull request atau langsung).
4. Saat aplikasi dibuka, `RemoteSelectorConfig.refresh()` mengambil URL di atas, memvalidasi
   isi, lalu menyimpannya ke cache.

Tidak ada rebuild APK, tidak ada perubahan versi aplikasi, dan tidak perlu menunggu review
Play Store. Perubahan biasanya terlihat pada peluncuran aplikasi berikutnya. CDN GitHub dapat
menyajikan berkas lama beberapa menit setelah push; header `Cache-Control: no-cache` dikirim
untuk mengurangi risiko ini. Bila perubahan belum terlihat, tutup lalu buka kembali aplikasi
setelah beberapa menit.

Untuk rollback, revert commit `selectors.json` di `main`; aplikasi akan mengikuti versi lama
pada peluncuran berikutnya. Aplikasi tidak membandingkan nomor versi, jadi `version` hanya
penanda manusia dan alat bantu saat menelusuri riwayat.

## 5. Cache dan fallback

Cache disimpan di SharedPreferences:

- Nama berkas: `tiktok_pc_remote_config`
- Key: `selectors_json`
- Isi: JSON kanonik hasil validasi, bukan respons mentah

Alur pembacaan `current(context)`:

1. Baca `selectors_json` dari SharedPreferences.
2. Parse dan validasi. Bila valid, pakai hasil cache.
3. Bila kosong atau tidak valid, panggil `defaults(context)`.
4. `defaults()` membaca `assets/selectors.json`. Bila asset tidak terbaca atau rusak, dipakai
   fallback minimal yang tertanam di `RemoteSelectorConfig`.

Alur pengambilan `refresh(context)`:

1. Request HTTP ke `DEFAULT_URL` (bisa dioverride lewat parameter `url`).
2. Tolak bila status bukan 2xx, body lebih dari 64 KB, atau JSON tidak valid.
3. Bila valid, tulis bentuk kanonik ke cache lalu kembalikan `Result.success`.
4. Bila gagal, cache lama tidak diubah dan dikembalikan `Result.failure`. Aplikasi tetap
   berjalan dengan konfigurasi yang sudah ada.

Kegagalan jaringan atau parsing dikembalikan sebagai `Result.failure`, bukan dilempar ke
pemanggil. Pembatalan coroutine tetap diteruskan agar coroutine dapat berhenti dengan benar.
`refresh()` adalah fungsi `suspend` dan menjalankan IO di `Dispatchers.IO`, jadi tidak boleh
dipanggil dari main thread tanpa coroutine.

## 6. Titik integrasi

Ambil konfigurasi saat aplikasi dibuka, lalu suntikkan ke halaman:

```kotlin
// Saat aplikasi dibuka: perbarui cache di latar belakang.
lifecycleScope.launch {
    // Kegagalan diabaikan; cache lama atau default tetap dipakai.
    RemoteSelectorConfig.refresh(applicationContext)
}

// Saat halaman selesai dimuat: suntikkan konfigurasi yang tersedia.
val configJson = RemoteSelectorConfig.toJsJson(RemoteSelectorConfig.current(this))
webView.evaluateJavascript("window.__tiktokPcSelectors = $configJson;", null)
```

`refresh()` berjalan asinkron. Pada peluncuran pertama setelah push, halaman bisa masih
memakai cache lama karena refresh berjalan paralel; konfigurasi baru dipakai pada injeksi
berikutnya atau pada peluncuran aplikasi selanjutnya.

`toJsJson()` menghasilkan JSON satu baris, sehingga aman dipakai langsung di
`evaluateJavascript` tanpa escaping tambahan. Halaman dapat membacanya lewat
`window.__tiktokPcSelectors.selectors`.

## 7. Contoh menambah selektor

### 7a. Menambah fallback pada kelompok yang sudah ada

Cukup tambahkan string baru di akhir array. Tidak perlu mengubah kode aplikasi.

```json
"header": ["#header", "[class*=\"DivHeaderContainer\"]", "[class*=\"HeaderWrapper\"]"]
```

### 7b. Menambah kelompok baru

Tambahkan key baru beserta array selektornya, lalu naikkan `version`:

```json
{
  "version": 2,
  "updatedAt": "2026-12-11",
  "selectors": {
    "sidebar": ["[class*=\"DivSideNavContainer\"]"],
    "header": ["#header"],
    "shareButton": ["[data-e2e=\"browse-share\"]", "[class*=\"DivShareContainer\"]"]
  }
}
```

Aplikasi akan meneruskan key baru apa adanya ke halaman. Agar benar-benar dipakai, skrip
halaman harus membaca key tersebut secara generik, misalnya:

```javascript
var config = window.__tiktokPcSelectors || {};
var selectors = config.selectors || {};
var nodes = (selectors.shareButton || []).flatMap(function (pattern) {
    return Array.prototype.slice.call(document.querySelectorAll(pattern));
});
```

Catatan: menambah kelompok yang sama sekali baru hanya berguna bila skrip halaman sudah
membacanya. Untuk memperbaiki selektor yang sudah dipakai, cukup menambah atau mengganti
entri pada key yang sudah ada; ini tidak memerlukan rebuild dan tidak memerlukan perubahan
JavaScript.

## 8. Batasan

- Konfigurasi hanya mengatur selektor, bukan aturan CSS atau logika JavaScript.
- Perubahan pada nama key yang sudah dipakai skrip halaman memerlukan penyesuaian skrip.
- Aplikasi tidak memakai cache HTTP OkHttp, sehingga setiap `refresh()` melakukan request
  jaringan baru.
- URL harus HTTPS dan mengarah ke repository yang dikendalikan pemilik aplikasi. Jangan
  mengarahkan `DEFAULT_URL` ke sumber pihak ketiga.
