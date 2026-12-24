# xDrive Native Android (Pure APK)

Proyek Android murni native (Kotlin + Jetpack Compose + Media3/ExoPlayer) tanpa WebView/TWA.

- **Package ID:** `io.github.xdrive` (sama dengan versi TWA sebelumnya agar APK baru bisa langsung menimpa APK lama)
- **Min SDK:** 24 (Android 7.0) • **Target/Compile SDK:** 35 (Android 15)
- **Fitur Native:**
  - Vault enkripsi PBKDF2-HMAC-SHA256 + AES-256-GCM (sandi aplikasi & sandi file terpisah)
  - Buka cepat sidik jari/kunci layar dengan Android Keystore (`BiometricPrompt`)
  - Perlindungan tangkapan layar & recents (`FLAG_SECURE`)
  - Pemutar video/audio **Media3/ExoPlayer** (hardware decoding, streaming + header OAuth, cache LRU sementara, putar offline tanpa internet)
  - Picture-in-Picture (PiP) native mengikuti rasio video
  - Gestur sentuh (double-tap seek ±10s, geser vertikal kecerahan/volume, pinch-to-zoom)
  - Subtitle `.srt`/`.vtt` (deteksi otomatis di folder Drive + muat lokal, atur geser waktu & ukuran)
  - Sinkronisasi Akun Cloud (Supabase): riwayat, posisi putar, favorit, pengaturan
  - Unduhan streaming via Android `DownloadManager` (`Downloads/xDrive/`)
  - Pemindai penyimpanan: file terbesar & deteksi duplikat (MD5)
  - Pemeriksa rilis APK terbaru di GitHub Releases

## Setup Google OAuth untuk APK Native

Karena Google memblokir OAuth di dalam WebView, login Google di APK native memakai **Chrome Custom Tabs**.

### Opsi 1: Pakai Web Application OAuth Client ID yang sudah ada (disarankan)
1. Buka **Google Cloud Console → APIs & Services → Credentials → OAuth client Anda**.
2. Di **Authorized redirect URIs**, tambahkan:
   `https://rf-family.github.io/drive-gabungan/oauth-callback.html`
3. Jika memakai **Akun Cloud (Supabase)**, perbarui dan *deploy* ulang Edge Function `supabase/functions/google-auth/index.ts` (sekarang menerima parameter opsional `redirect_uri`, tetap default `'postmessage'` untuk versi web).

### Opsi 2: Pakai OAuth Client Android/Desktop
1. Buat/gunakan OAuth Client dengan redirect `io.github.xdrive://oauth`.
2. Di aplikasi: **Pengaturan → aktifkan "Gunakan redirect io.github.xdrive://oauth" → Simpan koneksi**.

## Build lokal

```bash
cd android
gradle assembleRelease
```

APK berada di `android/app/build/outputs/apk/release/app-release.apk`.

Untuk build bertanda tangan release, set environment variable:
`KEYSTORE_PATH`, `KEYSTORE_PASSWORD`, `KEY_ALIAS`, `KEY_PASSWORD`.
