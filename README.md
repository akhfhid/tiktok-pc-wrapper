# TikTok PC Wrapper (Android)

> **IF U KNOW, U KNOW.**
>
> Kamu tahu bedanya FYP TikTok di HP dan di PC. Kamu tahu kenapa konten yang muncul
> di beranda *selalu* terasa beda pas pindah perangkat. Dan kamu tahu kenapa
> aplikasi ini ada.

Aplikasi Android ringan yang membungkus **TikTok versi desktop (PC)** di dalam
WebView — bukan versi mobile. User-Agent dipaksa jadi Chrome di Windows 10, jadi
TikTok mengira perangkatnya PC dan mengirim **feed FYP desktop**, bukan feed mobile.

Lalu, supaya tetap nyaman dipakai di layar HP, tampilan desktop itu disulap lewat
CSS/JS injection menjadi layout vertikal ala TikTok mobile: video penuh layar,
tombol like/komentar di kanan, caption di kiri bawah, dan bottom navigation.

---

## Daftar Isi

- [Kenapa Aplikasi Ini Ada](#kenapa-aplikasi-ini-ada)
- [Cara Kerja](#cara-kerja)
- [Parameter URL `is_from_webapp` & `sender_device`](#parameter-url-is_from_webapp--sender_device)
- [Fitur](#fitur)
- [Arsitektur](#arsitektur)
- [Build dari Source](#build-dari-source)
- [Konfigurasi Selektor Remote](#konfigurasi-selektor-remote)
- [Continuous Integration](#continuous-integration)
- [Packages & Release APK](#packages--release-apk)
- [Struktur Project](#struktur-project)
- [Batasan & Catatan](#batasan--catatan)
- [Disclaimer](#disclaimer)
- [Lisensi](#lisensi)

---

## Kenapa Aplikasi Ini Ada

TikTok menentukan pengalaman mana yang dikirim ke kamu (layout, kualitas video,
bahkan rekomendasi) berdasarkan **User-Agent** dan sinyal perangkat lain. Di web,
perbedaan itu nyata dan terukur:

| Sinyal | Desktop (PC) | Mobile |
|---|---|---|
| Bundle JS | `explore.*`, `foryou.*`, `immersive-player.*`, `feed-navigation-buttons.*` | `pages.foryou.*` (satu bundle) |
| Scope internal | `webapp.*` | `mobile.smartui.uiStrategy.v2` |
| Ukuran HTML awal | ~450 KB | ~207 KB |
| Sample item ID | `7717204643562292788`, `7717204571302790162`, … | `7717204636177155605`, … |

Artinya: **feed yang kamu lihat di HP memang bukan feed yang sama dengan di PC.**
Aplikasi ini dibuat supaya kamu bisa menikmati feed desktop — dari HP.

---

## Cara Kerja

```
┌──────────────────────────────────────────────────────────────┐
│  Android WebView                                             │
│                                                              │
│  1. User-Agent  ──►  "Mozilla/5.0 (Windows NT 10.0; Win64;    │
│                       x64) … Chrome/120.0.0.0 Safari/537.36"  │
│                                                              │
│  2. URL         ──►  https://www.tiktok.com/foryou           │
│                      ?is_from_webapp=1&sender_device=pc      │
│                                                              │
│  3. TikTok mengira perangkat = PC  ──►  kirim FYP desktop    │
│                                                              │
│  4. CSS/JS injection  ──►  ubah layout desktop jadi vertikal  │
│                            ala TikTok mobile                  │
└──────────────────────────────────────────────────────────────┘
```

Tiga lapisan yang dipakai:

1. **User-Agent spoofing** (`DesktopModeHelper.kt`)
   UA Chrome Windows 10 dikunci permanen, termasuk override header pada
   sub-request agar konsisten.

2. **Viewport sempit** (`useWideViewPort = false`, `loadWithOverviewMode = false`)
   Layout didorong mengikuti lebar layar HP, bukan 980px desktop.

3. **CSS/JS injection** (`assets/tiktok-mobile.css`, `assets/tiktok-mobile.js`)
   - `tiktok-pc-mobile-mode` — dipasang di **semua halaman**: sembunyikan sidebar &
     header desktop.
   - `tiktok-pc-feed-mode` — hanya halaman feed: item jadi `100dvh`, video `cover`.
   - `tiktok-pc-video-mode` — hanya halaman detail video: video fullscreen, panel
     komentar kanan disembunyikan.

---

## Parameter URL `is_from_webapp` & `sender_device`

TikTok web memakai beberapa query parameter untuk menandai **asal sesi** dan
**jenis perangkat pengirim**. Dua yang paling relevan:

| Parameter | Nilai | Arti |
|---|---|---|
| `is_from_webapp` | `1` | Menandai request berasal dari **web app** (browser), bukan aplikasi native. |
| `sender_device` | `pc` | Memberi tahu TikTok bahwa **pengirimnya PC/desktop**. |

Contoh URL lengkap:

```
https://www.tiktok.com/@username/video/7717204643562292788?is_from_webapp=1&sender_device=pc
https://www.tiktok.com/foryou?is_from_webapp=1&sender_device=pc
https://www.tiktok.com/explore?is_from_webapp=1&sender_device=pc
```

Kenapa dipakai di wrapper ini:

- **`sender_device=pc`** memperkuat klaim "ini sesi desktop". UA desktop saja
  biasanya cukup, tetapi parameter ini membuat sinyalnya konsisten dan membantu
  TikTok menyajikan halaman varian web-desktop, bukan varian mobile.
- **`is_from_webapp=1`** memastikan TikTok tidak menawarkan deep-link ke aplikasi
  native, karena konteksnya memang web app.

### Bukti: ini benar-benar TikTok PC, bukan TikTok mobile

Berikut hasil pengujian langsung ke `tiktok.com`, membandingkan **parameter yang
sama** (`is_from_webapp=1`) dengan nilai `sender_device` yang berbeda. Yang diubah
hanya nilai `sender_device` dan User-Agent pengirim:

| Yang dibandingkan | `sender_device=pc` | `sender_device=mobile` |
|---|---|---|
| User-Agent pengirim | Chrome / Windows 10 | Chrome / Android 14 |
| **Ukuran HTML awal** | **461 KB** | **202 KB** |
| **Bundle JS yang dimuat** | `explore.*`, `foryou.*`, `feed-navigation-buttons.*`, `following-immersive-feed-layout.*` | `pages.foryou.*` (satu bundle) |
| **Desktop bundle** (`webapp-desktop`) | Ya | — |
| **Mobile UI strategy** (`mobile.smartui.uiStrategy`) | — | Ya |
| **Immersive player** | Ya | Tidak ada |
| **Sample video ID** | `7717246775496967687`, `7717246712528700434`, … | `7717246770614683144`, … |

**Kesimpulan:** dengan parameter dan User-Agent yang dipakai aplikasi ini
(`sender_device=pc` + UA Windows), TikTok mengirim **halaman web versi desktop**
(bundle `explore`/`foryou`/`immersive-player`, 461 KB). Kalau parameternya diganti
ke `sender_device=mobile`, TikTok langsung mengirim **halaman versi mobile**
(`pages.foryou`, 202 KB) dengan strategi UI mobile.

Itulah dasar klaim bahwa wrapper ini menampilkan **feed TikTok PC**, bukan feed
mobile yang sekadar di-zoom.

#### Cara memverifikasi sendiri

Buka DevTools browser (F12) → tab **Network** → buka:

```
https://www.tiktok.com/foryou?is_from_webapp=1&sender_device=pc
```

Lalu bandingkan dengan:

```
https://www.tiktok.com/foryou?is_from_webapp=1&sender_device=mobile
```

Perhatikan daftar file `.js` yang dimuat dan ukuran dokumen HTML-nya — perbedaannya
persis seperti tabel di atas.

Di dalam kode, parameter ini dipasang otomatis pada URL utama maupun saat
navigasi ke halaman video (lihat `DesktopModeHelper.kt` → `buildDesktopHeaders()`
dan `MainActivity.kt` → pembentukan URL video).

---

## Fitur

### Sudah berjalan

- **FYP desktop** — User-Agent PC dikunci, konten yang tampil adalah feed PC.
- **Bottom navigation ala mobile** — Home, Discover, Upload, Inbox, Profile.
- **Video fullscreen vertikal** — crop `object-fit: cover`, bukan letterbox.
- **Action rail kanan** — like, komentar, simpan, share.
- **Caption kiri bawah** — username, hashtag berwarna, ticker musik.
- **Sidebar & header desktop disembunyikan** di semua halaman.
- **Login TikTok** — login berjalan di dalam WebView; cookie persisten.
- **Deep-link TikTok** — link `tiktok.com`, `vm.tiktok.com`, `vt.tiktok.com`
  dari aplikasi lain dibuka di dalam app ini.
- **Download video** — tombol unduh pada halaman video (`Movies/TikTokPC`),
  dengan fallback menyalin tautan.
- **Anti-deteksi dasar** — `navigator.webdriver`, `platform`, `window.chrome`.
- **Blokir pembukaan app TikTok native** — `intent://`, `tiktok://`, halaman APK.

### Interaksi dan kontrol

- **Swipe atas/bawah** untuk pindah video.
- **Double-tap** pada video untuk like.
- **Tekan lama** untuk pause/play.
- **Tombol mute** mengambang dengan state tersimpan.
- **Pull-to-refresh** pada feed.
- **Tombol pencarian** cepat menuju `/search`.

### Halaman dan sesi

- **Inbox, Profile, Upload, Search** memiliki URL builder khusus
  (`TikTokPages.kt`) yang selalu membawa penanda sesi desktop.
- **Logout** menghapus cookie sesi TikTok lalu memuat ulang feed.
- Deteksi status login dari cookie `sessionid`.

### Ketahanan terhadap perubahan TikTok

- **Remote selector config** — daftar selektor DOM dapat diperbarui lewat
  `selectors.json` di repo tanpa rebuild APK. Lihat
  [docs/REMOTE-CONFIG.md](docs/REMOTE-CONFIG.md).

### Diketahui belum sempurna

- Selektor CSS bergantung pada struktur DOM TikTok yang berubah sewaktu-waktu.
  Kalau layout tiba-tiba aneh, biasanya cukup memperbarui `tiktok-mobile.css`.
- Komentar masih ditampilkan sebagai panel desktop yang disembunyikan; belum ada
  bottom sheet komentar native.
- Halaman login/captcha sengaja **tidak** direstyle agar verifikasi tetap aman.

---

## Arsitektur

```
app/src/main/
├── assets/
│   ├── tiktok-codec.js       # Document-start: paksa H.264 & batasi resolusi stream
│   ├── tiktok-mobile.css     # Restyle layout desktop → mobile
│   └── tiktok-mobile.js      # Bottom nav, fullscreen video, deteksi halaman
├── java/com/example/
│   ├── MainActivity.kt            # Activity + overlay Compose + wiring
│   ├── DesktopModeHelper.kt       # UA desktop, header, viewport
│   ├── TikTokWebViewClient.kt     # Navigasi, blokir deep-link native, error
│   ├── TikTokWebChromeClient.kt   # Fullscreen video HTML5 & permission WebRTC
│   ├── MobileStyleInjector.kt     # Injeksi CSS/JS
│   ├── RequestBlocklist.kt        # Daftar blokir telemetri (sempit)
│   ├── VideoQualityPrefs.kt       # Pengaturan kualitas video
│   ├── CookiePersistence.kt       # Cookie & sesi login
│   ├── VideoDownloadHelper.kt     # DownloadManager + fallback
│   └── ui/theme/                  # Tema dark TikTok
└── res/
    ├── layout/activity_main.xml
    └── values/strings.xml
```

Alur singkat:

1. `MainActivity` membuat WebView, menerapkan `DesktopModeHelper.configureWebSettings()`.
2. `TikTokWebViewClient.onPageFinished()` memanggil `MobileStyleInjector`.
3. `tiktok-mobile.js` menentukan halaman (feed/video/lain) lalu memasang class yang
   sesuai dan menyuntik bottom navigation.
4. Aksi user tetap terjadi di halaman TikTok asli → sesi, cookie, dan signature
   request selalu valid.

---

## Build dari Source

### Prasyarat
- Android Studio (Ladybug atau lebih baru) **atau** JDK 17+ dan Android SDK
- `compileSdk 36`, `minSdk 24`, `targetSdk 34`

### Langkah

```bash
git clone https://github.com/akhfhid/tiktok-pc-wrapper.git
cd tiktok-pc-wrapper

# Linux/macOS
./gradlew assembleRelease

# Windows
gradlew.bat assembleRelease
```

APK release dihasilkan di:

```
app/build/outputs/apk/release/app-release.apk
```

Untuk build release diperlukan `release.keystore` di root project (tidak
di-commit). Password dapat dioverride lewat environment variable
`STORE_PASSWORD`, `KEY_PASSWORD`, `KEY_ALIAS`, dan `KEYSTORE_PATH`. Nilai bawaan
cocok untuk pemakaian pribadi.

Install ke perangkat:

```bash
adb install -r app/build/outputs/apk/release/app-release.apk
```

### Catatan signing

Repo ini memakai konfigurasi signing dari template AI Studio:

- **Debug** memakai `debug.keystore` di root project. File ini **tidak** di-commit;
  buat sendiri kalau belum ada:

  ```bash
  keytool -genkeypair -v -keystore debug.keystore \
    -storepass android -keypass android \
    -alias androiddebugkey -keyalg RSA -keysize 2048 -validity 10000 \
    -dname "CN=Android Debug,O=Android,C=US"
  ```

- **Release** membutuhkan `my-upload-key.jks` beserta environment variable
  `STORE_PASSWORD`, `KEY_PASSWORD`, dan `KEYSTORE_PATH`. Untuk pemakaian pribadi,
  build debug sudah cukup.

---

## Konfigurasi Selektor Remote

Struktur DOM TikTok berubah dari waktu ke waktu. Agar perbaikan tidak selalu
memerlukan rebuild APK, daftar selektor disimpan di:

```
app/src/main/assets/selectors.json
```

Saat aplikasi dibuka:

1. `RemoteSelectorConfig.refresh()` mengambil versi terbaru dari
   `raw.githubusercontent.com` (branch `main`).
2. Hasil yang valid disimpan ke `SharedPreferences`.
3. `MobileStyleInjector` menyuntikkan JSON tersebut sebagai
   `window.__tiktokPcSelectors`.
4. `tiktok-mobile.js` membangun stylesheet tambahan dari konfigurasi itu,
   sehingga perubahan selektor langsung berlaku pada pemuatan halaman berikutnya.

Bila jaringan gagal, aplikasi memakai cache, lalu jatuh ke `assets/selectors.json`,
lalu ke cadangan bawaan di kode. Detail skema dan contoh penambahan selektor ada di
[docs/REMOTE-CONFIG.md](docs/REMOTE-CONFIG.md).

---

## Continuous Integration
Setiap push tag `v*` (atau menjalankan workflow secara manual) akan otomatis:

1. Build debug APK pada runner Ubuntu (`ubuntu-latest`).
2. Mengunggah APK sebagai workflow artifact (retensi 30 hari).
3. Melampirkan APK ke GitHub Release yang sesuai tag.

Workflow: `.github/workflows/build-apk.yml`

```bash
# memicu rilis otomatis
git tag -a v2.0.2 -m "v2.0.2"
git push origin v2.0.2
```

Environment CI yang dipakai:

| Komponen | Versi |
|---|---|
| JDK | Temurin 21 |
| Platform SDK | `platforms;android-36.1` |
| Build tools | `build-tools;36.0.0` |
| Gradle | 9.3.1 (wrapper) |

`debug.keystore` dibuat otomatis di runner, jadi tidak perlu di-commit.

---

## Packages & Release APK

APK siap pakai dilampirkan pada halaman **Releases** repo ini:

```
https://github.com/akhfhid/tiktok-pc-wrapper/releases
```

Setiap release menyertakan:

| Aset | Keterangan |
|---|---|
| `tiktok-pc-wrapper-v<versi>-debug.apk` | APK siap install (debug-signed) |
| `CHANGELOG.md` | Riwayat perubahan versi tersebut |
| Source code (`zip`/`tar.gz`) | Otomatis dari GitHub |

> **Catatan soal GitHub Packages:** GitHub Packages lebih ditujukan untuk paket
> library (Maven, npm, container). Untuk aplikasi Android seperti ini, distribusi
> yang benar adalah **Release asset (APK)**, bukan registry package. Karena itu
> APK dilampirkan di Releases, bukan di-publish ke GitHub Packages.

Install manual di HP:

1. Unduh `.apk` dari halaman Releases.
2. Aktifkan **Install unknown apps** untuk file manager/browser yang dipakai.
3. Buka file APK → Install → buka aplikasi.

---

## Struktur Project

```
tiktok-pc-wrapper/
├── app/                        # Modul aplikasi
├── gradle/                     # Version catalog & wrapper
├── gradlew / gradlew.bat       # Gradle wrapper
├── build.gradle.kts
├── settings.gradle.kts
├── CHANGELOG.md
├── LICENSE
└── README.md
```

---

## Batasan & Catatan

- **Bukan aplikasi resmi TikTok.** Semua konten, logo, dan merek adalah milik
  TikTok / ByteDance.
- Perubahan DOM TikTok dapat merusak restyle. Perbaikan biasanya hanya di
  `assets/tiktok-mobile.css`.
- Jangan pernah memaksa `transform: none` pada parent `<video>` atau
  `position: fixed` pada `<video>` — ini mematikan compositing GPU dan membuat
  **audio jalan tetapi frame video membeku**.
- Jangan menaruh `backdrop-filter` pada elemen yang menumpuk di atas `<video>`,
  dan jangan menulis ulang `<style>` di setiap mutasi DOM. Keduanya ikut
  menyebabkan gambar video membeku (diperbaiki di v2.1.3).
- `assets/tiktok-codec.js` melaporkan H.265/HEVC sebagai tidak didukung agar
  player desktop TikTok memilih H.264. Decoder HEVC hardware di banyak HP hanya
  mengeluarkan beberapa frame pertama lalu macet, sementara audio tetap jalan.
  Saat memverifikasi pemutaran, jangan hanya mengandalkan `currentTime` (ikut
  bertambah karena audio); hitung frame yang benar-benar tampil, misalnya
  dengan `requestVideoFrameCallback`.
- Untuk HP kelas bawah (v2.1.4): varian stream di atas resolusi layar fisik
  (minimal 720p) dibuang dari `bitrateInfo`, video yang sepenuhnya di luar layar
  di-pause otomatis, dan skrip injeksi dibatasi frekuensinya. Video TikTok tidak
  berada di dalam iframe.
- Kualitas video bisa dipilih lewat tombol slider di halaman (Otomatis / Hemat
  data 540p / Tinggi). *Otomatis* memakai 540p di HP RAM ≤ 4,5 GiB.
- Request telemetri (monitoring/analitik TikTok, Google Analytics) diblokir lewat
  daftar sempit di `RequestBlocklist.kt`; feed, video, login, dan captcha tidak
  pernah diblokir.
- Halaman login & captcha sengaja dibiarkan layout desktop agar verifikasi tidak rusak.
- Beberapa video landscape akan tampil dengan ruang hitam atas-bawah; itu perilaku
  normal TikTok, bukan bug.

---

## Disclaimer

Project ini dibuat untuk **pemakaian pribadi dan keperluan edukasi** mengenai
bagaimana User-Agent memengaruhi konten yang disajikan sebuah layanan web.

- Tidak berafiliasi dengan TikTok, ByteDance, atau Google.
- Tidak boleh dijual atau didistribusikan sebagai produk komersial.
- Penggunaan sepenuhnya menjadi tanggung jawab pengguna. Patuhi Terms of Service
  TikTok yang berlaku.

---

## Lisensi

[MIT License](LICENSE) © 2026 akhfhid

---

<p align="center">
  <sub>IF U KNOW, U KNOW — dibuat karena FYP PC memang beda.</sub>
</p>
