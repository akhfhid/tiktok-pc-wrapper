# Changelog

Semua perubahan penting pada project ini didokumentasikan di file ini.

Format mengikuti [Keep a Changelog](https://keepachangelog.com/id-ID/1.1.0/),
dan project ini memakai [Semantic Versioning](https://semver.org/lang/id/).

---

## [2.1.4] — 2026-12-12

### Added

- **Pengaturan kualitas video.** Tombol baru (ikon slider, di bawah tombol mute)
  membuka dialog **Kualitas video**: *Otomatis* (disarankan), *Hemat data
  (540p)*, atau *Tinggi* (tanpa batas). Pilihan disimpan dan langsung berlaku
  setelah halaman dimuat ulang. *Otomatis* memakai batas 540p di HP RAM kecil
  (`isLowRamDevice` atau RAM ≤ 4,5 GiB, mis. Redmi 13C 4 GB), selain itu sesuai
  resolusi layar (minimal 720p). Bila batas lebih kecil dari semua varian yang
  tersedia, varian terkecil yang dipakai.

### Changed

- **Telemetri diblokir secara sempit** (`RequestBlocklist.kt`): batch monitoring
  `mon*.tiktokv.com/monitor_browser/collect/…`, batch analitik `mcs*.tiktokv.com
  …/list`, serta Google Analytics / Tag Manager / DoubleClick dijawab lokal
  (`200`, isi kosong) tanpa ke jaringan, menghemat CPU, memori, dan kuota.
  Feed, `/api/`, video, login, captcha, komentar, bundle JS, dan SDK keamanan
  (`mssdk`, `xlog`) sengaja tidak disentuh.
- **Scroll tidak menunggu main thread.** Listener `touchmove` kini passive; listener
  non-passive untuk pull-to-refresh hanya dipasang saat feed berada di paling
  atas.
- **Memori menipis** (`onTrimMemory`): video di luar layar langsung di-pause, dan
  pada level kritis cache memori WebView dibuang (cache disk tidak disentuh).

### Fixed

- **Video patah-patah (fps rendah) di HP kelas bawah** walau scroll & UI mulus
  (dilaporkan di Redmi 13C: Helio G85, Mali-G52 MC2, layar 720×1600). Penyebab
  dan perbaikannya:
  - **Video di luar layar tetap diputar.** Feed desktop TikTok menyiapkan
    beberapa `<video>`; yang tetap berjalan di luar layar ikut memakai decoder
    hardware yang jumlah instance-nya terbatas, sehingga video yang ditonton bisa
    jatuh ke decoder software. Kini video yang sepenuhnya di luar viewport
    di-pause setelah 700 ms (`IntersectionObserver`) dan diputar lagi saat
    kembali terlihat — hanya video yang di-pause oleh aplikasi.
  - **Resolusi stream melebihi layar.** Player desktop bebas memilih varian
    1080p padahal layar hanya 720 px. `assets/tiktok-codec.js` kini membuang
    varian `bitrateInfo` di atas resolusi layar fisik (minimal 720p) selama masih
    ada varian yang lebih kecil, baik dari data awal halaman (`JSON.parse`)
    maupun respons API (`Response.json`). Bila format data tidak dikenali, data
    dibiarkan apa adanya.
  - **Beban main thread dari skrip injeksi.** DOM pass `tiktok-mobile.js`
    dibatasi paling sering tiap 300 ms (sebelumnya tiap frame selama ada mutasi
    DOM), refresh UI `tiktok-ux.js` di-debounce 400 ms, dan pemeriksaan modal
    onboarding hanya membaca teks dialog/modal, bukan seluruh body (yang berisi
    ratusan KB JSON data TikTok).

### Catatan

- Video TikTok tidak berada di dalam `iframe`: player desktop TikTok memakai
  elemen `<video>` langsung di halaman, dan aplikasi tidak membuat iframe.
- Viewport tidak di-render selebar desktop: `useWideViewPort = false` dan
  `loadWithOverviewMode = false` membuat halaman di-layout selebar layar HP.
- Pemblokiran H.265 dari v2.1.3 tetap dipertahankan karena memperbaiki video
  yang membeku.

---

## [2.1.3] — 2026-12-12

### Fixed

- **Video membeku setelah beberapa frame pertama, audio tetap jalan sampai habis.**
  Perbaikan v2.0.0 (menghapus `transform: none`) hanya diverifikasi lewat
  `currentTime`, padahal `currentTime` tetap bertambah karena dijalankan oleh
  track audio. Akar masalah yang ditemukan dan diperbaiki:
  - **Codec H.265/HEVC dari player desktop.** Data video web TikTok
    (`bitrateInfo`) berisi varian H.264 dan H.265 (`bytevc1`/`hvc1`); dengan UA
    Chrome Windows, player desktop dapat memilih H.265 bila browser melaporkan
    dukungan. Android WebView melaporkan "didukung" karena ada decoder hardware,
    tetapi di banyak HP decoder tersebut hanya mengeluarkan beberapa frame lalu
    macet. `assets/tiktok-codec.js` kini dijalankan di awal dokumen
    (`WebViewCompat.addDocumentStartJavaScript`) dan melaporkan H.265/H.266
    sebagai tidak didukung pada `canPlayType`, `MediaSource.isTypeSupported`,
    `mediaCapabilities.decodingInfo`, dan `VideoDecoder.isConfigSupported`,
    sehingga TikTok memutar varian H.264.
  - **`backdrop-filter` di atas `<video>`.** Tombol mute/search, indikator
    pull-to-refresh, tombol download, dan tombol action rail memakai blur latar
    yang memaksa readback frame video setiap frame. Blur dihapus dan diganti
    latar semi-transparan; indikator pull-to-refresh disembunyikan penuh
    (`visibility: hidden`) saat tidak dipakai.
  - **Stylesheet remote ditulis ulang di setiap mutasi DOM** (± 20 kali/detik
    saat video diputar), memicu hitung ulang style & layout seluruh halaman.
    Kini hanya ditulis bila isinya berubah; style inline `<video>` juga hanya
    diset bila nilainya berbeda.
- Request stream video tidak lagi diproksikan lewat OkHttp; Chromium
  menanganinya langsung.
- Saat preferensi suara "unmute" tersimpan, hanya video yang sedang tampil di
  layar yang dibunyikan. Sebelumnya semua `<video>` (termasuk video tetangga
  yang disiapkan TikTok) ikut di-unmute sehingga audio bisa terdengar dari video
  yang gambarnya tidak tampil.
- Pemindaian modal onboarding tiap 1,5 detik kini memakai pengecekan teks murah
  lebih dulu dan hanya memeriksa elemen daun.

### Added

- Dependensi `androidx.webkit:webkit` 1.12.1 untuk document-start script.

---

## [2.1.2] — 2026-12-10

### Fixed

- Modal onboarding TikTok ("What would you like to watch on TikTok?") kini
  ditutup otomatis agar tidak menghalangi interaksi.
- Swipe vertikal untuk pindah video sekarang berlaku juga di feed For You,
  bukan hanya di halaman detail video.
- Fallback perpindahan video kini menyusuri container scroll internal TikTok
  (`DivScrollContainer`, `DivBodyContainer`, `DivFeedContainer`, `main`).

### Changed

- APK release sekarang ditandatangani dengan keystore pribadi `release.keystore`
  (bukan debug), dan bisa dioverride lewat env var `KEYSTORE_PATH`,
  `STORE_PASSWORD`, `KEY_ALIAS`, `KEY_PASSWORD`.
- Keystore release tidak di-commit ke repository.

---

## [2.1.1] — 2026-12-10

### Fixed

- **Fitur pencarian menampilkan "No results found".** Tombol search sebelumnya
  membuka `/search` tanpa parameter `q`, sehingga TikTok menampilkan halaman kosong.
  Sekarang tombol memanggil dialog input native (`TikTokPCBridge.onSearchRequested`)
  lalu membuka `/search?q=<kata kunci>`.
- Label tombol dialog pencarian memakai string yang benar (`Batal` / `Cari`),
  bukan lagi `Tetap di Aplikasi`.

### Added

- String resources: `action_cancel`, `action_search`, `search_dialog_title`,
  `search_dialog_hint`.
- Fallback `window.prompt` pada `tiktok-ux.js` bila bridge Android tidak tersedia.

---

## [2.1.0] — 2026-12-10

### Added

- **Interaksi ala aplikasi mobile** (`tiktok-ux.js` / `tiktok-ux.css`):
  - Swipe atas/bawah untuk pindah video.
  - Double-tap pada video untuk like, lengkap dengan animasi hati.
  - Tekan lama untuk pause/play.
  - Tombol mute mengambang dengan state tersimpan di `localStorage`.
  - Pull-to-refresh pada feed.
  - Tombol pencarian cepat.
- **Remote selector config**: `assets/selectors.json`,
  `RemoteSelectorConfig.kt`, dan `docs/REMOTE-CONFIG.md`. Selektor DOM dapat
  diperbarui lewat repo tanpa rebuild APK; aplikasi membangun stylesheet tambahan
  dari konfigurasi tersebut.
- **Helper halaman & sesi**: `TikTokPages.kt`, `assets/tiktok-features.js`, dan
  `docs/FEATURES.md` untuk Search, Upload, Inbox, Profile, cek login, dan logout.
- Bridge `TikTokPCBridge.logout()` dan `isLoggedIn()` agar logout berjalan dari JS.
- Refresh konfigurasi selektor otomatis saat aplikasi dibuka.

### Changed

- `MobileStyleInjector` kini memuat empat aset berurutan: selektor remote, skrip
  inti, CSS inti, lalu lapisan UX dan helper fitur.
- Tombol mute tetap tersedia di feed, bukan hanya di halaman detail video.

### Fixed

- `NAV_ID is not defined` yang membuat bottom navigation hilang setelah injeksi
  konfigurasi selektor remote ditambahkan.

---

## [2.0.1] — 2026-12-10

### Added

- Workflow GitHub Actions (`.github/workflows/build-apk.yml`) yang otomatis
  mem-build APK debug pada setiap push tag `v*`, mengunggahnya sebagai artifact,
  dan melampirkannya ke Release.
- Bagian **Continuous Integration** pada README.

### Changed

- Action CI diperbarui ke versi mayor terkini (`checkout@v5`, `setup-java@v5`,
  `upload-artifact@v5`).
- Workflow memakai Android SDK bawaan runner, bukan `android-actions/setup-android`,
  karena action tersebut menjalankan `sdkmanager tools` yang sudah tidak tersedia.

### Removed

- Seluruh emoji pada `README.md` dan `RELEASE.md` agar konsisten dan mudah dibaca
  di terminal.

---

## [2.0.0] — 2026-12-09

Rilis besar: perpindahan fokus dari "restyle seluruh situs" menjadi
**wrapper TikTok PC dengan tampilan mobile yang terkontrol**.

### Added

- **Bottom navigation ala TikTok mobile** yang disuntikkan langsung ke halaman:
  Home, Discover, Upload, Inbox, Profile. Menggantikan sidebar desktop yang
  disembunyikan, sehingga navigasi tetap tersedia di semua halaman.
- **Arsitektur class tiga lapis** pada `tiktok-mobile.js`:
  - `tiktok-pc-mobile-mode` → dipasang di **semua** halaman (kecuali login):
    menyembunyikan sidebar dan header desktop, memaksa lebar `100vw`.
  - `tiktok-pc-feed-mode` → hanya halaman feed (`/`, `/foryou`, `/following`):
    setiap item menjadi `100dvh`, video `object-fit: cover`.
  - `tiktok-pc-video-mode` → hanya halaman detail video: video fullscreen,
    panel komentar/related kanan disembunyikan.
- **Parameter URL desktop**: `?is_from_webapp=1&sender_device=pc` disertakan pada
  URL utama dan URL detail video untuk memperkuat sinyal "sesi PC/web app".
- **`ensureVideoFullscreen()`** — penyesuaian ukuran video berbasis JavaScript yang
  hanya melonggarkan maksimal dua level parent, sehingga video mengisi layar tanpa
  menggeser posisinya keluar viewport.
- **Penyembunyian elemen promosi**: banner CapCut, promo musik, dan tautan
  "Lihat terjemahan" tidak lagi mengganggu tampilan.
- **Tombol Ikuti versi mobile**: dari pill besar desktop menjadi badge kecil
  `26px` dengan teks pendek.
- Dokumentasi lengkap: `README.md`, `CHANGELOG.md`, `LICENSE`, `RELEASE.md`.

### Changed

- Halaman awal sekarang **`/foryou`** (feed vertikal), bukan `/explore` (grid).
- Viewport WebView diubah ke `useWideViewPort = false` dan
  `loadWithOverviewMode = false`, sehingga layout mengikuti lebar layar HP
  alih-alih 980px desktop.
- Bottom navigation navigasi memakai reload penuh (`location.href`) supaya tidak
  bergantung pada router internal TikTok yang tidak stabil.
- Pemisahan tanggung jawab CSS: aturan fullscreen feed tidak lagi bocor ke grid
  Discover/Profile.
- Header desktop disembunyikan **hanya** di halaman video; di feed header tetap ada
  agar tab Following/For You dan pencarian berfungsi.

### Fixed

- **Video freeze (audio jalan, frame diam).** Penyebab: pemaksaan
  `transform: none !important` pada rantai parent `<video>` mematikan compositing
  layer GPU milik TikTok. Properti tersebut dihapus.
- **Video terdorong keluar layar.** Penyebab: `height: 100dvh` dipaksa ke delapan
  level parent sehingga tinggi menumpuk. Sekarang maksimal dua level.
- **Sidebar desktop muncul kembali saat pindah menu.** Penyebab: restyle bersifat
  kondisional dan hanya aktif di feed/video. Sekarang chrome desktop disembunyikan
  di semua halaman.
- **Tombol refresh mengambang menutupi layar** — dihapus.
- **`gradlew.bat` tidak ada** pada repo hasil generate AI Studio; ditambahkan agar
  bisa di-build di Windows.
- **Selector `DivBrowserModeContainer` tidak cocok** dengan DOM TikTok saat ini;
  diganti dengan selector yang menargetkan elemen video/container secara langsung.
- **`beyondBoundsPageCount` tidak tersedia** pada Compose 1.7 (BOM 2024.09.00);
  diganti `beyondViewportPageCount`.

### Removed

- Mode toggle "Desktop View / Mobile View" beserta tombol mengambangnya.
- Kode arsitektur eksperimen (feed harvester, ViewModel, player native Media3)
  yang tidak dipakai pada rilis ini.
- Dependensi sementara: `androidx.media3`, `androidx.webkit`, `coil-compose`.

### Verified

- Video benar-benar berjalan diuji lewat Android `logcat`:
  `currentTime` bertambah (0.13 → 9.49 s), `paused=false`, `readyState=4`,
  elemen video berukuran penuh (`411 × 914` dp pada emulator).
- Navigasi Home → Discover → Profile: sidebar desktop tidak muncul lagi dan
  bottom navigation tetap tampil.

---

## [1.5.0] — 2026-12-09

### Added

- **Injeksi CSS/JS mobile restyle** (`tiktok-mobile.css`, `tiktok-mobile.js`):
  menyembunyikan header & sidebar, membuat video penuh layar, memindahkan action
  rail ke kanan, menempatkan caption di kiri bawah.
- **`MutationObserver`** untuk menangani SPA TikTok yang merender DOM secara dinamis.
- **Deteksi halaman video** (`/@user/video/<id>`) dan tombol unduh mengambang.
- **Pengambilan URL video** dari DOM `<video>` dan `PerformanceResourceTiming`.
- **Safe-area inset** dari `WindowInsets` Android (notch & gesture bar) yang
  diteruskan ke CSS sebagai `--safe-top` / `--safe-bottom`.
- **Splash screen, progress bar, dan overlay offline** dengan tombol retry.

### Changed

- Viewport desktop penuh (`useWideViewPort = true`) sebagai basis layout.

---

## [1.0.0] — 2026-12-09

Rilis awal (scaffold dari template AI Studio).

### Added

- Project Android Kotlin + Jetpack Compose, `minSdk 24`, `targetSdk 34`.
- `MainActivity` dengan WebView fullscreen.
- **User-Agent desktop** (`Chrome/120.0.0.0` di Windows 10) beserta override
  header pada sub-request lewat OkHttp.
- **Persistensi cookie** (`CookiePersistence`) agar sesi login bertahan.
- **Blokir deep-link aplikasi native TikTok**: `intent://`, `snssdk1233://`,
  `tiktok://`, halaman `/download` dan Play Store TikTok.
- **Intent filter** untuk seluruh host TikTok: `tiktok.com`, `www.tiktok.com`,
  `vm.tiktok.com`, `m.tiktok.com`, `vt.tiktok.com`.
- **Fullscreen video HTML5** dan penanganan izin WebRTC (kamera/mikrofon) untuk
  siaran langsung.
- **Download video** via `DownloadManager` ke `Movies/TikTokPC`, dengan fallback
  menyalin tautan ke clipboard.
- **Anti-deteksi dasar**: `navigator.webdriver`, `navigator.platform`,
  `window.chrome`.
- **Auto-redirect ke feed** setelah login berhasil.
- Tema gelap TikTok (Compose Material 3).
