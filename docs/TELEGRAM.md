# Menyambungkan Telegram ke Drive Gabungan

Aplikasi bisa membaca, memutar, mengunduh, dan **mengunggah** file di Telegram Cloud (Saved Messages atau chat/channel pilihan Anda), berdampingan dengan akun Google Drive. Tiap chat yang dipilih tampil sebagai folder di tab **File**. File terbaru di Saved Messages tampil di tab **Beranda**.

## Baca ini dulu (risiko)

- Sesi Telegram memberi akses ke **seluruh akun**: membaca semua pesan dan mengirim pesan. Itu jauh lebih luas daripada Google Drive yang hanya-baca. Aplikasi ini hanya membaca daftar file dan mengunggah file yang Anda pilih, tetapi sesinya tetap berkuasa penuh.
- **Saran kuat:** pakai akun Telegram khusus (nomor kedua) yang isinya hanya file, bukan akun utama.
- Sesi dan `api_hash` disimpan **terenkripsi** dengan sandi aplikasi di perangkat ini. Saat aplikasi dikunci, koneksi diputus dan sesi dibuang dari memori.
- Cabut kapan saja: di aplikasi Telegram buka **Pengaturan > Perangkat** lalu akhiri sesi "Drive Gabungan", atau tekan **Keluar dari Telegram** di aplikasi (sesi dicabut di sisi Telegram).
- Ini memakai API Telegram dengan `api_id` milik Anda sendiri (klien tidak resmi). Permintaan berlebihan bisa membuat Telegram membatasi akun sementara (FLOOD_WAIT). Jangan mengunggah ribuan file sekaligus sebagai "penyimpanan gratis tanpa batas".

## 1. Membuat api_id dan api_hash

1. Buka https://my.telegram.org dan masuk dengan nomor HP Anda (kode dikirim ke aplikasi Telegram).
2. Pilih **API development tools**.
3. Isi **App title** (mis. `Drive Gabungan`) dan **Short name** (mis. `drivegabungan`), platform **Web**, lalu **Create application**.
4. Salin **api_id** (angka) dan **api_hash** (32 karakter). Simpan, jangan dibagikan.

Jika muncul "ERROR" saat membuat, coba lagi dari Wi-Fi tanpa VPN, atau tunggu beberapa jam.

## 2. Masuk di aplikasi

1. Buka 👤 lalu **✈️ Telegram**.
2. Isi `api_id`, `api_hash`, dan nomor HP (format `+62812...`), lalu **Kirim kode**.
3. Masukkan kode dari Telegram (kode **jangan pernah** dikirim ke orang lain atau ke chat). Jika akun memakai verifikasi dua langkah, isi sandinya.
4. Setelah tersambung, tekan **Pilih chat…** dan centang chat/channel yang ingin tampil sebagai folder. *Saved Messages* selalu ada.

## 3. Memakai

- **Tab File:** folder = chat terpilih. Ketuk untuk melihat file (video, audio, foto, dokumen). Pesan teks tidak ditampilkan.
- **Memutar video/audio:** streaming per potongan 2 MB lewat jembatan service worker, mendukung geser/seek, kecepatan, subtitle (`.srt`/`.vtt` di chat yang sama), cache sementara, sematkan offline, favorit, riwayat, dan posisi putar.
- **Unduh:** tombol ⬇ di pemutar atau Pilih banyak file. Unduhan dialirkan (tanpa batas 300 MB).
- **Unggah:** di dalam folder chat tekan **⬆ Unggah**, atau di panel ✈️ Telegram pilih tujuan lalu **Pilih file untuk diunggah…**. Batas Telegram: **2 GB** per file (**4 GB** untuk Premium). File dikirim sebagai dokumen (kualitas asli), dipotong 512 KB tanpa memuat seluruh file ke memori, dan bisa dibatalkan.
- Telegram **tidak** ikut tab Berbintang dan Dibagikan, dan tidak ikut pemindaian Penyimpanan/duplikat.

## Batasan yang perlu diketahui

- Aplikasi harus **terbuka** saat memutar/mengunduh/menyematkan file Telegram, karena potongan diambil oleh halaman aplikasi (bukan server). File yang sudah disematkan offline bisa diputar tanpa koneksi.
- Pustaka Telegram (GramJS) ±950 KB baru dimuat saat Anda membuka fitur ini.
- Kecepatan unduh/unggah tergantung server Telegram dan jaringan Anda; kadang lebih lambat dari Drive.
- Foto yang dikirim sebagai "foto" (bukan dokumen) sudah dikompres Telegram; unggahan dari aplikasi selalu sebagai dokumen asli.

## Pemecahan masalah

| Gejala | Penyebab dan solusi |
|---|---|
| `api_id atau api_hash salah` | Salin ulang dari my.telegram.org. api_hash harus 32 karakter. |
| `Nomor HP tidak valid` | Pakai format internasional `+62...`. |
| `Kode salah` / `Kode kedaluwarsa` | Kirim ulang kode dan isi dengan cepat. |
| `Sandi dua langkah salah` | Itu sandi verifikasi dua langkah Telegram (bukan kode SMS). |
| `Terlalu banyak percobaan` / FLOOD_WAIT | Tunggu sesuai waktu yang diminta Telegram. |
| `Pustaka Telegram gagal dimuat` | Periksa koneksi; berkas `vendor/gramjs.js` harus ada di situs. |
| `Telegram gagal tersambung` | Jaringan memblokir WebSocket ke Telegram; coba jaringan lain. |
| `Sesi Telegram berakhir` | Sesi dicabut di Telegram; masuk lagi. |
| Video Telegram tersendat | Lihat panel ⓘ (kecepatan unduh vs bitrate). Pertimbangkan 📌 sematkan offline dulu. |
| `File melebihi batas 2.0 GB` | Batas Telegram untuk akun non-Premium. |
| `Pesan tidak ditemukan` | Pesan dihapus, atau Anda keluar dari chat/channel itu. |

## Membangun ulang pustaka (opsional)

`vendor/gramjs.js` dibuat dari library `telegram` 2.26.22 (GramJS, MIT) dengan esbuild. Lihat `tools/gramjs/README.md`.
