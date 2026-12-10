# Fitur Halaman

Dokumen ini menjelaskan helper navigasi halaman yang tersedia di:

- `app/src/main/java/com/example/TikTokPages.kt` (sisi Kotlin)
- `app/src/main/assets/tiktok-features.js` (sisi JavaScript / halaman web)

Keduanya hanya menyediakan URL dan fungsi navigasi. Tidak ada elemen UI baru:
tampilan tetap memakai halaman web desktop TikTok yang sudah direstyle oleh
`tiktok-mobile.css` dan `tiktok-mobile.js`.

## 1. Halaman yang didukung

| Halaman | URL dasar | Fungsi Kotlin | Fungsi JavaScript |
|---|---|---|---|
| Home (For You) | `https://www.tiktok.com/foryou` | `TikTokPages.HOME` | - |
| Discover | `https://www.tiktok.com/explore` | `TikTokPages.DISCOVER` | - |
| Pencarian | `https://www.tiktok.com/search?q=<query>` | `TikTokPages.search(query)` | `openSearch(query)` |
| Inbox / pesan | `https://www.tiktok.com/messages` | `TikTokPages.INBOX` | `openInbox()` |
| Profil | `https://www.tiktok.com/@<uniqueId>` | `TikTokPages.profileOf(uniqueId)` | `openProfile(uniqueId)` |
| Detail video | `https://www.tiktok.com/@<uniqueId>/video/<videoId>` | `TikTokPages.video(uniqueId, videoId)` | - |
| Upload | `https://www.tiktok.com/upload` | `TikTokPages.UPLOAD` | `openUpload()` |

Catatan pemakaian:

- Konstanta `HOME`, `DISCOVER`, `UPLOAD`, `INBOX`, dan `PROFILE` masih berupa URL
  polos karena harus berupa `const val`. Sebelum dimuat, bungkus dengan
  `TikTokPages.desktop(url)` atau `DesktopModeHelper.withDesktopQuery(url)`.
- Fungsi `search()`, `profileOf()`, dan `video()` sudah otomatis menambahkan
  penanda sesi desktop, jadi hasilnya bisa langsung dipakai `webView.loadUrl()`.
- `profileOf()` menerima `uniqueId` dengan atau tanpa awalan `@`, dan hanya
  mempertahankan karakter huruf, angka, titik, serta garis bawah.
- `video()` memakai rute pendek `https://www.tiktok.com/video/<videoId>` bila
  `uniqueId` null atau kosong; TikTok mengalihkannya ke URL kanonik selama item
  masih tersedia.
- `search()` meng-encode query dengan `java.net.URLEncoder` (UTF-8) dan mengganti
  spasi menjadi `%20`, sehingga karakter seperti `&`, `#`, dan `?` aman.
- Query kosong pada `search()` diarahkan ke `https://www.tiktok.com/search`.

### Penanda sesi desktop

Semua URL yang dihasilkan helper selalu diakhiri (atau ditambahi)
`is_from_webapp=1&sender_device=pc`, sama seperti
`DesktopModeHelper.DESKTOP_QUERY`. Penanda ini membuat TikTok menyajikan varian
web-desktop, bukan halaman mobile `pages.foryou`. Helper bersifat idempoten:
URL yang sudah memiliki kedua parameter tidak ditambahi lagi.

## 2. Login dan logout

### Login

Login dilakukan di dalam WebView, bukan lewat form native:

1. Buka `https://www.tiktok.com/login?is_from_webapp=1&sender_device=pc`.
2. Pilih metode login (email/username, Google, Apple, Facebook, dan lainnya).
3. Setelah berhasil, TikTok mengarahkan kembali ke beranda; cookie sesi
   (`sessionid` dan kawan-kawan) disimpan oleh `CookiePersistence` sehingga tetap
   ada setelah aplikasi ditutup.

`TikTokWebViewClient` sudah menangani redirect setelah alur login dan memuat
ulang halaman `/foryou` dengan penanda desktop.

### Cek status login

Kotlin:

```kotlin
val sudahLogin: Boolean = TikTokPages.isLoggedIn()
```

JavaScript (di dalam halaman):

```js
window.__tiktokPcFeatures.isLoggedIn(); // true / false
```

Keduanya hanya memeriksa keberadaan cookie `sessionid`. Cookie itu berisi token,
bukan username. Perlu diingat `sessionid` biasanya bersifat HttpOnly, sehingga
tidak terlihat oleh `document.cookie`: cek dari Kotlin (`TikTokPages.isLoggedIn()`)
lebih akurat daripada cek dari JavaScript. Karena itu `TikTokPages.currentUserName()`
masih berupa placeholder: hasilnya `null` bila belum login, dan penanda netral
bila sesi ada.

Nama tampilan sebenarnya harus dibaca dari DOM (sidebar atau halaman profil)
lewat `evaluateJavascript`, misalnya dengan menyeleksi elemen username di header.

### Logout

Dari Kotlin:

```kotlin
TikTokPages.logout()
webView.loadUrl(
    TikTokPages.desktop(TikTokPages.HOME),
    DesktopModeHelper.buildDesktopHeaders()
)
```

`TikTokPages.logout()` mengedaluwarsakan cookie TikTok satu per satu
(`Max-Age=0`) untuk varian host-only maupun `Domain=.tiktok.com`, lalu memanggil
`CookieManager.flush()`. CookieManager tidak punya API hapus per-domain; bila
daftar nama cookie tidak terbaca sama sekali, seluruh cookie WebView dihapus
sebagai upaya terakhir (aplikasi ini hanya memakai TikTok).

Dari JavaScript:

```js
window.__tiktokPcFeatures.logout();
```

Fungsi ini memanggil `window.TikTokPcBridge.logout()` bila bridge Android
menyediakan metode tersebut, lalu menjalankan `location.reload()`. Bridge
`TikTokPCBridge` saat ini belum mengekspos metode `logout`, sehingga pemanggilan
dari JS akan tetap reload tetapi cookie belum tentu terhapus. Untuk logout yang
pasti, panggil `TikTokPages.logout()` dari sisi Kotlin.

## 3. Upload

Upload memakai halaman web desktop TikTok (`https://www.tiktok.com/upload`),
bukan pemilih berkas atau editor native. Alurnya sama seperti membuka TikTok di
browser PC: pilih berkas, isi caption, atur sampul, lalu publikasikan.

Batasan teknis: `TikTokWebChromeClient` belum mengimplementasikan
`onShowFileChooser`, sedangkan halaman upload memakai `<input type="file">`.
Artinya dialog pemilih berkas dari perangkat belum dijamin muncul. Bila tombol
pilih berkas tidak bereaksi, fitur ini perlu dukungan `onShowFileChooser` di
WebChromeClient terlebih dahulu.

## 4. Batasan

- Download tanpa watermark tidak didukung. `VideoDownloadHelper` mengunduh
  stream video apa adanya dari CDN, dan watermark TikTok sudah menempel di
  stream tersebut. Tidak ada endpoint resmi pihak ketiga yang dipakai.
- Komentar masih memakai panel komentar desktop. Panel itu tampil di dalam
  halaman dan belum diganti komponen native.
- Upload berjalan lewat web desktop, bukan native (lihat bagian 3).
- Login, captcha, dan OAuth tetap berjalan di WebView; aplikasi tidak menyimpan
  password pengguna.
- Helper JavaScript tidak membuat tombol atau menu apa pun. Pemanggilannya
  sepenuhnya dari kode aplikasi atau console halaman.

## 5. Memanggil `window.__tiktokPcFeatures` dari Kotlin

### Memuat berkas helper

`tiktok-features.js` adalah aset statis dan belum disuntikkan otomatis oleh
`MobileStyleInjector`. Muat sekali setelah halaman selesai dimuat, misalnya di
callback `onPageFinished`:

```kotlin
val script = assets.open("tiktok-features.js").bufferedReader().use { it.readText() }
webView.evaluateJavascript(script, null)
```

Pemasangan berulang aman karena berkas memakai guard
`window.__tiktokPcFeaturesInstalled`.

### Memanggil fungsi

```kotlin
// Navigasi ke hasil pencarian
val query = org.json.JSONObject.quote("kucing lucu")
webView.evaluateJavascript(
    "window.__tiktokPcFeatures && window.__tiktokPcFeatures.openSearch($query);",
    null
)

// Navigasi ke profil
val uniqueId = org.json.JSONObject.quote("tiktok")
webView.evaluateJavascript(
    "window.__tiktokPcFeatures && window.__tiktokPcFeatures.openProfile($uniqueId);",
    null
)

// Halaman lain tanpa argumen
webView.evaluateJavascript(
    "window.__tiktokPcFeatures && window.__tiktokPcFeatures.openUpload();",
    null
)
webView.evaluateJavascript(
    "window.__tiktokPcFeatures && window.__tiktokPcFeatures.openInbox();",
    null
)
```

Selalu bungkus argumen string dengan `JSONObject.quote()` agar tanda kutip,
backslash, dan karakter non-ASCII tidak merusak skrip. Untuk memanggil fungsi
yang mengembalikan nilai:

```kotlin
webView.evaluateJavascript(
    "window.__tiktokPcFeatures && window.__tiktokPcFeatures.isLoggedIn();"
) { hasil ->
    // hasil berupa string JSON: "true" atau "false"
    val sudahLogin = hasil == "true"
}
```

### Ringkasan API JavaScript

| Fungsi | Argumen | Efek |
|---|---|---|
| `openSearch(query)` | string | Navigasi ke `/search?q=<query>` |
| `openUpload()` | - | Navigasi ke `/upload` |
| `openInbox()` | - | Navigasi ke `/messages` |
| `openProfile(uniqueId)` | string, boleh dengan `@` | Navigasi ke `/@<uniqueId>`, atau `/profile` bila kosong |
| `logout()` | - | Panggil bridge Android bila ada, lalu reload |
| `isLoggedIn()` | - | `true` bila `document.cookie` memuat `sessionid` (best-effort, lihat catatan HttpOnly) |

Semua navigasi menambahkan `is_from_webapp=1&sender_device=pc` secara otomatis,
memakai `?` bila URL belum punya query dan `&` bila sudah.
