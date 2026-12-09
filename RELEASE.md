# Release v2.0.0 — TikTok PC Wrapper

**Tanggal:** 9 Desember 2026
**Tipe:** Major release
**APK:** `tiktok-pc-wrapper-v2.0.0-debug.apk`

> **IF U KNOW, U KNOW.** 👀

---

## Ringkasan

Versi ini mengubah arah project dari sekadar "restyle seluruh situs TikTok" menjadi
**wrapper TikTok PC yang benar-benar terkontrol**: konten yang kamu lihat adalah
feed **desktop (PC)**, tetapi tampilannya dibentuk menyerupai aplikasi TikTok
mobile — video vertikal penuh layar, action rail di kanan, caption di kiri bawah,
dan bottom navigation.

---

## Yang Baru

### Navigasi mobile yang utuh
Bottom navigation (Home / Discover / Upload / Inbox / Profile) sekarang disuntikkan
ke dalam halaman. Sidebar desktop disembunyikan, jadi navigasi tetap tersedia di
semua halaman — bukan hanya di feed.

### Tiga mode tampilan yang terpisah
| Class | Aktif di | Efek |
|---|---|---|
| `tiktok-pc-mobile-mode` | Semua halaman (kecuali login) | Sembunyikan sidebar & header desktop, lebar penuh |
| `tiktok-pc-feed-mode` | `/`, `/foryou`, `/following` | Item feed `100dvh`, video `cover` |
| `tiktok-pc-video-mode` | `/@user/video/<id>` | Video fullscreen, panel komentar disembunyikan |

Pemisahan ini mencegah aturan "video penuh layar" merusak grid di Discover/Profile.

### Parameter URL desktop
URL utama dan URL detail video sekarang menyertakan:

```
?is_from_webapp=1&sender_device=pc
```

- `is_from_webapp=1` → menandai request berasal dari web app (bukan aplikasi native).
- `sender_device=pc` → memberi tahu TikTok bahwa pengirimnya PC/desktop.

Kombinasi ini bersama User-Agent desktop membuat sinyal "sesi PC" konsisten.

### Halaman awal
Aplikasi sekarang membuka **`/foryou`** (feed vertikal) alih-alih `/explore` (grid),
sesuai pengalaman menonton yang diharapkan.

---

## Perbaikan Penting

### 🐛 Video freeze — audio jalan, frame diam
**Akar masalah:** pemaksaan `transform: none !important` pada rantai parent `<video>`
mematikan compositing layer GPU yang dipakai TikTok.

**Perbaikan:** properti tersebut dihapus seluruhnya. Video kini berjalan normal —
diverifikasi lewat `logcat`: `currentTime` bertambah, `paused=false`, `readyState=4`.

### 🐛 Video terdorong ke luar layar
**Akar masalah:** `height: 100dvh` dipaksa ke delapan level parent sehingga tinggi
menumpuk dan video bergeser ke bawah viewport.

**Perbaikan:** maksimal dua level parent yang dilonggarkan.

### 🐛 Sidebar muncul lagi saat pindah menu
**Akar masalah:** restyle sebelumnya kondisional — hanya aktif di feed dan halaman
video. Begitu pindah ke Discover/Profile, class restyle dilepas.

**Perbaikan:** chrome desktop kini disembunyikan di semua halaman.

### 🐛 Lain-lain
- Tombol refresh mengambang yang menutupi layar — dihapus.
- `gradlew.bat` yang hilang pada repo hasil generate AI Studio — ditambahkan.
- Tombol Ikuti desktop (pill besar) — diubah jadi badge kecil gaya mobile.
- Banner CapCut, promo musik, dan tautan "Lihat terjemahan" — disembunyikan.

---

## Cara Install

1. Unduh `tiktok-pc-wrapper-v2.0.0-debug.apk` dari bagian **Assets** di bawah.
2. Di HP: **Settings → Apps → Special access → Install unknown apps** → izinkan
   untuk file manager atau browser yang kamu pakai.
3. Buka file APK → **Install**.
4. Jalankan **TikTok PC Wrapper**.

### Build sendiri

```bash
git clone https://github.com/akhfhid/tiktok-pc-wrapper.git
cd tiktok-pc-wrapper
./gradlew assembleDebug        # Linux/macOS
gradlew.bat assembleDebug      # Windows
```

APK: `app/build/outputs/apk/debug/app-debug.apk`

---

## Kompatibilitas

| Item | Nilai |
|---|---|
| minSdk | 24 (Android 7.0) |
| targetSdk | 34 |
| compileSdk | 36 |
| Arsitektur | Universal (tanpa native lib) |
| Ukuran APK | ± 4–6 MB |

---

## Catatan

- APK ini **debug-signed**, cocok untuk pemakaian pribadi.
- Login TikTok berjalan di dalam aplikasi; cookie disimpan agar tidak perlu login ulang.
- Halaman login/captcha sengaja **tidak** direstyle agar verifikasi tetap aman.
- Perubahan struktur DOM TikTok dapat memengaruhi tampilan; perbaikan umumnya cukup
  di `assets/tiktok-mobile.css`.
- Video landscape akan tampil dengan ruang hitam atas-bawah — itu perilaku normal.

---

## Disclaimer

Bukan aplikasi resmi TikTok. Tidak berafiliasi dengan TikTok, ByteDance, atau Google.
Dibuat untuk pemakaian pribadi dan tujuan edukasi. Gunakan dengan mematuhi Terms of
Service TikTok yang berlaku.

---

**Lisensi:** [MIT](LICENSE)
**Changelog lengkap:** [CHANGELOG.md](CHANGELOG.md)
