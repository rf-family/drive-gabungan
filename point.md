# Catatan Diskusi (point.md)

Tanggal: 20 Des 2026

## Permintaan
- Membuat aplikasi yang menggabungkan beberapa Google Drive dari akun berbeda.

## Hasil sejauh ini
- File `drive-gabungan.html`: aplikasi satu file (HTML + JS), tanpa server.
- Fitur: tambah banyak akun Google, daftar file gabungan, cari nama, filter akun/tipe, kuota penyimpanan per akun + total.
- Akses hanya baca (scope drive.readonly); file tidak dipindah atau diubah.

## Cara pakai
1. Google Cloud Console: buat project, aktifkan Google Drive API.
2. Buat OAuth Client ID tipe Web application.
3. Authorized JavaScript origins: isi `http://localhost:8000` (atau domain sendiri).
4. Jalankan: `python3 -m http.server 8000` di folder file, buka `http://localhost:8000/drive-gabungan.html`.
5. Tempel Client ID, klik "Tambah akun" untuk tiap akun.
6. Jika consent screen mode Testing, tambahkan semua email akun sebagai Test users.

## Keterbatasan
- Tidak bisa jalan di pratinjau Claude (script Google diblokir); harus dihosting sendiri.
- Token berlaku ~1 jam; setelah itu tambah akun lagi.
- Maks. 100 file per akun per pencarian.

## Ide lanjutan
- Salin/pindahkan file antar akun (butuh scope drive penuh).
- Deteksi file duplikat antar akun.
- Pagination dan penjelajahan folder.

## Cara menjalankan server lokal (`python3 -m http.server 8000`)
1. Pastikan Python 3 terpasang. Cek di terminal/CMD: `python3 --version` (di Windows coba `python --version`).
2. Taruh `drive-gabungan.html` di satu folder, misalnya `Downloads`.
3. Buka terminal di folder itu:
   - Windows: buka folder, klik kolom alamat, ketik `cmd`, Enter.
   - Mac/Linux: `cd ~/Downloads`
4. Jalankan `python3 -m http.server 8000` (Windows: `python -m http.server 8000`).
5. Buka browser ke `http://localhost:8000/drive-gabungan.html`.
6. Hentikan server dengan Ctrl+C.
- Server harus tetap berjalan selama aplikasi dipakai.
- Hanya bisa di komputer; tidak cocok di HP.
- Alternatif tanpa Python: hosting statis gratis (GitHub Pages, Netlify), lalu daftarkan domainnya di Authorized JavaScript origins.

## Update: pengguna memakai HP (tanpa komputer)
- Opsi A (disarankan, Android/iPhone): hosting gratis GitHub Pages.
  1. Buat akun di github.com, lalu buat repo publik baru (misal `drive-gabungan`).
  2. Add file > Upload files > pilih `drive-gabungan.html`, ganti namanya jadi `index.html`, lalu Commit.
  3. Settings > Pages > Source: Deploy from a branch > `main` / root > Save.
  4. Tunggu 1-2 menit; alamat: `https://USERNAME.github.io/drive-gabungan/`.
  5. Di Google Cloud Console (buka mode "Desktop site"), isi Authorized JavaScript origins dengan `https://USERNAME.github.io` (tanpa path dan tanpa garis miring di akhir).
  6. Buka alamat tadi di browser HP, tempel Client ID, tambah akun.
- Opsi B (Android saja): Termux, lalu `pkg install python`, `python -m http.server 8000`, origin `http://localhost:8000`.
- Catatan: repo publik tidak berisi data pribadi; Client ID tidak rahasia, tapi jangan unggah Client Secret.

## Troubleshooting GitHub Pages (situs belum muncul)
- Pengaturan Pages sudah benar (main, /root, repo `rf-family/drive-gabungan`); alamat situs: `https://rf-family.github.io/drive-gabungan/`.
- Banner "Your site is live at ..." muncul setelah deploy selesai (bisa 1-10 menit). Cek status di tab Actions (pages build and deployment): kuning = proses, hijau = selesai, merah = gagal.
- Jika muncul 404: pastikan file bernama persis `index.html` (huruf kecil) di root repo, bukan di dalam folder.
- Pastikan alamat diakhiri `/drive-gabungan/` (bukan hanya `rf-family.github.io`).
- Origin untuk Google OAuth: `https://rf-family.github.io` (tanpa path).

## Error 403 access_denied (akun belum jadi Test user)
- Situs GitHub Pages sudah aktif dan login Google sudah terbuka; error muncul karena consent screen masih mode Testing dan akun belum didaftarkan.
- Solusi: Google Cloud Console > Google Auth Platform (atau APIs & Services > OAuth consent screen) > Audience > Test users > Add users > masukkan email setiap akun Drive yang mau digabung > Save.
- Ulangi untuk semua akun (maks. 100 test user).
- Setelah itu coba "Tambah akun" lagi. Jika muncul peringatan "Google hasn't verified this app": Advanced > Go to ... (unsafe) > centang izin lihat file Drive > Continue. Aman karena aplikasinya buatan sendiri.
- Tidak perlu mengajukan verifikasi Google selama hanya dipakai pribadi.

## Error "Gagal membaca akun: 403" (login berhasil, baca Drive gagal)
- Login Google sudah lolos; 403 datang dari Drive API saat membaca info akun.
- Penyebab 1 (paling umum): Google Drive API belum diaktifkan di project. Solusi: Cloud Console > APIs & Services > Library > cari "Google Drive API" > Enable. Pastikan project yang dipilih sama dengan project Client ID. Tunggu 1-2 menit.
- Penyebab 2: izin Drive tidak dicentang di layar persetujuan. Solusi: tambah akun lagi, centang semua izin (lihat file Drive), lalu Continue.
- Penyebab 3: scope Drive belum terdaftar di consent screen (Data Access) - tidak wajib, tapi bisa ditambahkan: drive.readonly.
- Setelah diperbaiki: refresh halaman, tekan "Tambah akun" lagi.

## Data access (scope) di Google Auth Platform
- Hasil cek layar Data access: scope Drive belum terdaftar. Yang ada hanya scope lain (cloud-platform, BigQuery, Dataplex, Cloud Storage) yang tidak dipakai aplikasi ini.
- Menambah scope: Data access > Add or remove scopes > kotak "Manually add scopes" > tempel `https://www.googleapis.com/auth/drive.readonly` > Add to table > Update > Save.
- Opsional: tambahkan juga `https://www.googleapis.com/auth/userinfo.email`.
- drive.readonly termasuk "restricted scope"; untuk pemakaian pribadi mode Testing tidak perlu verifikasi.
- Tetap pastikan Google Drive API berstatus Enabled (APIs & Services > Enabled APIs & services).
- Scope lain yang tidak terpakai boleh dihapus (ikon tong sampah), tapi tidak wajib.

## Status terakhir (20 Des 2026, ~08:54)
- Scope terdaftar di Data access: userinfo.email dan drive.readonly (sudah benar).
- Error 403 "Gagal membaca akun" masih muncul; screenshot error diambil sebelum scope disimpan, jadi perlu dites ulang.
- Langkah berikut: aktifkan Google Drive API lewat https://console.cloud.google.com/apis/library/drive.googleapis.com (pastikan project `drive-gabungan` terpilih) > Enable.
- Lalu refresh aplikasi, "Tambah akun", centang semua izin Drive.
- Jika masih 403: ubah aplikasi agar menampilkan pesan error lengkap dari Google.

## Update: pemutar video (index.html)
- Status: aplikasi sudah berhasil terhubung ke akun Drive (error 403 teratasi).
- Fitur baru: file video diberi tanda ▶; klik untuk memutar di dalam aplikasi (layar penuh bisa lewat kontrol video).
- Cara kerja: video diunduh dulu ke memori dengan token akun terkait, lalu diputar. Batas 200 MB agar HP tidak kehabisan memori.
- File lebih besar, atau tombol "Pratinjau Drive": memakai pemutar bawaan Drive (butuh akun itu login di browser; parameter authuser dipakai untuk memilih akun).
- Filter tipe baru: "Video".
- Keterbatasan: format seperti MKV/AVI mungkin tidak didukung browser HP; gunakan Pratinjau Drive. Token 1 jam, jika gagal 401 tambah akun lagi.
- Cara pasang: di repo GitHub, buka `index.html` > ikon pensil/Upload files > ganti dengan `index.html` baru > Commit; tunggu deploy 1-2 menit lalu refresh (jika masih tampilan lama, hard refresh).
- Ide lanjutan: streaming sungguhan dengan Service Worker (tanpa unduh penuh), antrean putar, putar audio.

## Update: video streaming langsung + pratinjau dalam aplikasi
- Pertanyaan: kenapa video diunduh? Jawaban: versi sebelumnya memakai fetch + header Authorization karena tag video tidak bisa mengirim header. Ada cara lebih baik: token dikirim lewat parameter `access_token` di URL, sehingga video bisa streaming langsung (seek, tanpa unduh penuh, tanpa batas 200 MB).
- Pertanyaan: kenapa klik file membuka aplikasi Google Drive? Jawaban: tautan drive.google.com di Android ditangkap aplikasi Drive (app link).
- Perbaikan di index.html: klik nama file sekarang membuka pemutar/pratinjau di dalam aplikasi. Video: streaming langsung. File lain: pratinjau Drive (iframe, tidak membuka aplikasi). Ikon ↗ tetap membuka Drive; folder tetap membuka Drive.
- Alternatif Android: Pengaturan > Aplikasi > Drive > Buka tautan yang didukung > matikan, agar tautan Drive terbuka di browser.
- Catatan: token ada di URL video selama 1 jam (hanya di browser sendiri); jika gagal, tambah akun lagi.
- Pratinjau Drive (iframe) butuh akun pemilik file login di browser yang sama.

## Update: video gagal diputar (streaming via access_token)
- Gejala: pemutar terbuka, tapi muncul "Gagal memutar: format tidak didukung atau token kedaluwarsa" dan layar video kosong (file Screenrecorder .mp4).
- Penyebab belum pasti: error video di browser itu generik (bisa karena Drive menolak parameter access_token, codec, atau token).
- Perbaikan di index.html: saat video gagal, aplikasi otomatis menjalankan diagnosa dan menampilkan kode HTTP dan alasan dari Google.
- Tombol baru "Putar via unduh": memutar dengan cara lama (unduh ke memori dengan header Authorization), maksimal 300 MB.
- Tombol "Pratinjau Drive" tetap ada sebagai cadangan.
- Jika streaming memang ditolak: solusi permanen memakai Service Worker (file sw.js tambahan) yang menambahkan header Authorization dan meneruskan permintaan Range, sehingga bisa streaming file besar.

## Update: akun tidak perlu login ulang setelah refresh
- Pertanyaan: kenapa refresh minta masuk akun Google lagi? Jawaban: aplikasi ini murni di browser (tanpa server), token akses Google hanya disimpan di memori halaman dan hilang saat refresh. Token juga hanya berlaku sekitar 1 jam dan tidak ada refresh token tanpa server.
- Perbaikan di index.html: daftar akun, token, dan waktu kedaluwarsa disimpan di localStorage browser. Setelah refresh, akun yang tokennya masih berlaku langsung muncul dan file dimuat otomatis.
- Setelah token habis (~1 jam), akun tampil "(perlu sambung ulang)" dengan tombol "Sambung ulang" (1 ketukan, memakai login_hint sehingga tidak perlu memilih akun lagi; popup Google bisa muncul sebentar).
- Tombol "Lepas" menghapus akun dan tokennya dari browser.
- Catatan keamanan: token (read-only Drive) tersimpan di browser HP ini selama maks. 1 jam; jangan dipakai di perangkat bersama.
- Pilihan lain untuk login permanen: backend kecil (Cloudflare Worker/Vercel) untuk menyimpan refresh token.

## Update: hasil diagnosa video + streaming via Service Worker
- Hasil diagnosa: HTTP 200, tipe video/mp4 saat memakai header Authorization. Berarti file, akun, dan izin sudah benar; yang gagal adalah streaming lewat parameter access_token di URL (kemungkinan ditolak Drive), bukan token atau file.
- Solusi: Service Worker (`sw.js`) yang menerima permintaan video ke `_stream/ID`, menambahkan header Authorization, meneruskan permintaan Range ke Drive API, lalu mengembalikan potongan video (maks. 16 MB per permintaan). Hasilnya streaming asli: langsung putar, bisa digeser, tanpa batas ukuran.
- File yang harus ada di root repo GitHub: `index.html` dan `sw.js` (keduanya diunggah).
- Pemakaian pertama: setelah mengunggah, buka halaman, refresh sekali agar Service Worker aktif (halaman "dikontrol" SW), baru buka video.
- Cadangan: "Putar via unduh" (maks. 300 MB) dan "Pratinjau Drive".
- Catatan: token dikirim di URL internal ke domain sendiri (github.io), lalu diteruskan SW ke Google lewat header.

## Update: tampilan modern, sandi, dan paket TWA/PWA (20 Des 2026)
### Yang berubah di index.html (ditulis ulang)
- Tampilan modern: tema gelap/terang otomatis, kartu ringkasan total penyimpanan, kartu akun (ketuk untuk memfilter per akun), chip filter (Semua/Video/Gambar/PDF/Dokumen/Folder), daftar file dengan ikon, tombol "Muat lebih banyak" (50 file per halaman per akun).
- Layar kunci: saat pertama kali membuat sandi aplikasi (min. 4 karakter), opsional sandi file yang berbeda. Berikutnya diminta sandi setiap membuka aplikasi.
- Sandi aplikasi juga mengenkripsi data akun/token di penyimpanan browser (AES-GCM, kunci dari PBKDF2 250.000 iterasi). Tanpa sandi, token tidak terbaca.
- Sandi file: diminta sebelum memutar/membuka file apa pun (termasuk tombol ↗ dan folder); berlaku 5 menit lalu diminta lagi.
- Kunci otomatis setelah 1 menit di latar belakang; tombol 🔒 untuk mengunci manual. Saat terkunci, daftar akun dan file dihapus dari memori halaman.
- Salah sandi: jeda makin lama (maks. 6 detik) per percobaan.
- "Lupa sandi" = hapus semua data (akun harus disambungkan lagi). Sandi tidak bisa dipulihkan.
- Uji logika otomatis (simulasi di Node): buat sandi, validasi, enkripsi data, kunci/buka, sandi salah, sandi file terpisah, escape nama file: semuanya lulus.
### Keterbatasan sandi (jujur)
- Sandi bekerja di sisi browser: melindungi dari orang yang membuka aplikasi/HP Anda, bukan dari orang yang ahli dan punya akses penuh ke perangkat yang sudah terbuka.
- Akses ke Drive sendiri tetap dilindungi Google. Pratinjau Drive (iframe) dan tombol ↗ membuka Drive yang tidak memakai sandi aplikasi bila langsung dibuka dari luar.
### Berkas yang harus diunggah ke repo drive-gabungan (halaman utama repo)
- index.html, sw.js, manifest.webmanifest, icon-192.png, icon-512.png, icon-maskable-512.png
### Membuat TWA (APK) dengan PWABuilder (bisa dari HP)
1. Pastikan semua berkas di atas sudah live di https://rf-family.github.io/drive-gabungan/ (refresh sekali agar Service Worker aktif).
2. Buka pwabuilder.com, tempel URL di atas, tekan Start, lalu Package for stores > Android.
3. Package ID: io.github.rffamily.drivegabungan. Nama: Drive Gabungan. Signing key: Create new. Generate lalu unduh ZIP.
4. ZIP berisi APK bertanda tangan, berkas keystore beserta sandinya (SIMPAN BAIK-BAIK, dibutuhkan untuk update), dan assetlinks.json.
5. Pasang APK (izinkan "pasang aplikasi dari sumber ini").
6. Agar bilah alamat Chrome hilang (full TWA): buat repo publik baru bernama persis `rf-family.github.io`, aktifkan Pages (main, root), buat berkas `.nojekyll` (kosong), dan `.well-known/assetlinks.json` berisi isi dari ZIP (template ada di folder twa-root-repo; ganti sidik jari SHA-256). Cek https://rf-family.github.io/.well-known/assetlinks.json terbuka, lalu pasang ulang/buka ulang aplikasi.
- Tanpa langkah 6 aplikasi tetap jalan, hanya tampil dengan bilah alamat.
- Alternatif tanpa APK: Chrome > menu ⋮ > Instal aplikasi / Tambahkan ke layar utama.
### Risiko yang belum terbukti
- APK tidak bisa dibuat di sini (tidak ada Android SDK/jaringan); belum diuji di HP.
- Login Google memakai jendela popup; di dalam TWA ini belum teruji. Jika gagal, pakai versi PWA dari Chrome (kode sama) dan laporkan pesannya.
- Streaming video lewat Service Worker belum terkonfirmasi berhasil di HP.

## Sesi baru: kerja bareng repo & PR (20 Des 2026)
- Permintaan: kerjakan repo https://github.com/rf-family/drive-gabungan bersama, dan Claude harus bisa membuat pull request.
- Hasil cek: repo bisa di-clone (baca) dari lingkungan Claude, tetapi push ditolak (tidak ada kredensial/token GitHub). PR langsung dari Claude belum bisa; Claude menyiapkan branch, commit, dan berkas patch untuk Anda terapkan.
- Isi repo terbaca: .github/workflows/jekyll-docker.yml (CI build Jekyll, bukan build APK; jalan tiap push/PR ke main), .well-known/assetlinks.json dan assetlinks.json (package io.github.xdrive, sidik jari terisi), .nojekyll, index.html, sw.js, manifest.webmanifest, ikon, point.md.
- Catatan: assetlinks hanya dipakai Android bila terlayani di https://rf-family.github.io/.well-known/assetlinks.json (repo `rf-family.github.io`). Di repo proyek ini ia terlayani di /drive-gabungan/..., jadi tidak dipakai untuk verifikasi TWA.
- Workflow Jekyll kemungkinan tidak perlu (situs statis murni); kandidat PR: hapus atau ganti.
- Opsi agar Claude bisa membuat PR sendiri: beri akses tulis (misal fine-grained token terbatas ke repo ini) di lingkungan yang mengizinkan, atau pakai Claude Code/GitHub app. Jangan tempel token di chat biasa.

## Update: pilihan tampilan & pengurutan (20 Des 2026)
- Permintaan: beberapa pilihan tampilan file (kisi/daftar/dll) tanpa menampilkan isi file, plus urutan nama/waktu/ukuran dll yang bisa dibalik.
- Tampilan (4 tombol di atas daftar): Daftar (☰), Ringkas (≡), Kisi (▦), Detail (▤, header kolom bisa diketuk untuk mengurutkan). Semua hanya memakai ikon emoji, tanpa gambar kecil/pratinjau isi file.
- Urutan: Diubah, Dibuat, Nama, Ukuran, Tipe, Akun. Tombol arah membalik: Terbaru/Terlama, Terbesar/Terkecil, A→Z/Z→A. Opsi "Folder dulu".
- Pengurutan Diubah/Dibuat/Nama/Ukuran dilakukan di server Drive (orderBy), jadi benar-benar urut di semua halaman. Tipe dan Akun diurutkan hanya di antara file yang sudah dimuat.
- Pilihan tampilan/urutan diingat di browser (localStorage `dg_pref`).
- Diuji dengan simulasi (jsdom): semua kombinasi urutan, 4 tampilan, escape nama file. Belum diuji di HP.
- PR: branch `tampilan-dan-urutan`.

## Perbaikan build APK #1 (20 Des 2026)
- Log run pertama: gagal di langkah `android-actions/setup-android@v3` ("Failed to find package 'tools'" saat `sdkmanager tools`); Bubblewrap belum sempat jalan. Langkah setelahnya belum teruji.
- Perbaikan: langkah itu dihapus; pakai Android SDK bawaan runner (ANDROID_HOME), terima lisensi, pasang platform android-35/36 dan build-tools 35.0.0/36.0.0 lewat sdkmanager. `yes | bubblewrap update` diganti `< <(yes)` agar tidak gagal karena SIGPIPE/pipefail.
- Cara lihat log: Actions > run yang gagal > ikon ⚙ > Download log archive.

## Perbaikan build APK #2 (20 Des 2026)
- Log run kedua: langkah SDK dan `bubblewrap update` berhasil; gagal di `bubblewrap build` dengan "The provided androidSdk isn't correct."
- Penyebab (dibaca dari kode @bubblewrap/core 1.28.1): Bubblewrap hanya menerima folder SDK yang punya `tools/` atau `bin/` langsung di dalamnya, dan mewajibkan build-tools 36.1.0. SDK bawaan runner menaruh sdkmanager di `cmdline-tools/<versi>/bin`.
- Perbaikan: pasang `platforms;android-36` dan `build-tools;36.1.0`, buat symlink `$ANDROID_HOME/bin` ke folder bin cmdline-tools, pin `@bubblewrap/cli@1.28.1`, minSdkVersion di twa-manifest dinaikkan 21 → 24 (batas minimal Bubblewrap).
- Belum teruji: langkah build/tanda tangan, unggah artefak, dan rilis.

## Update: APK sukses; responsif, anti blok teks, kunci keyboard video (20 Des 2026)
- Build APK berhasil (setelah PR #5 dan #6). APK diunduh dari Releases (xdrive.apk).
- Permintaan: lebih responsif; di TWA jangan ada blok teks; saat memutar video jangan ada akses keyboard.
- Responsif: kolom daftar 2-3 di layar lebar, akun jadi grid, lebar maks. 980/1180px, kisi menyesuaikan, area aman (notch) kiri/kanan, 100dvh, target sentuh 40px di layar sentuh, input 16px (cegah zoom iOS), pemutar landscape ringkas, rotasi layar diizinkan (manifest orientation any; twa-manifest default).
- Mode aplikasi (`<html class="app">`) terdeteksi dari display-mode standalone/fullscreen, referrer android-app://, atau penanda sesi. Di mode ini: user-select none, tanpa menu tekan-lama, tanpa seleksi/drag; kolom input (cari, sandi) tetap bisa diketik/ditempel. Di browser biasa tidak berubah.
- Pemutar: saat terbuka, semua tombol keyboard (keydown/keyup/keypress, termasuk spasi, panah, F, Esc, Tab) diblok; fokus dilepas dari input sehingga keyboard layar tertutup; #app diberi `inert`; video tabindex=-1. Dilepas saat pemutar ditutup/aplikasi terkunci. Penutupan lewat tombol "Tutup".
- Keterbatasan: pratinjau Drive (iframe lintas-domain) tidak bisa dikontrol keyboard-nya dari halaman; video streaming/unduh sepenuhnya terkunci. Perubahan rotasi layar butuh APK baru (jalankan ulang Build APK); sisanya aktif setelah deploy + refresh.
- Diuji jsdom (mode app, seleksi, kunci keyboard, regresi tampilan/urutan); belum diuji di HP.

## Update: rilis APK otomatis (20 Des 2026)
- Permintaan: setelah ini APK dirilis otomatis.
- Workflow `Build APK (TWA)` kini juga jalan otomatis di setiap push ke `main` (termasuk saat PR di-merge), kecuali perubahan hanya pada berkas .md/.gitignore. Tetap bisa manual dan lewat tag v*.
- Saat jalan karena push: menunggu GitHub Pages selesai deploy commit itu (maks. 6 menit) supaya ikon/manifest terbaru terbaca, lalu build, tanda tangan, dan buat Release `build-N` (ditandai latest) dengan catatan berisi pesan commit.
- Satu build pada satu waktu (concurrency). versionCode = 100 + nomor run, jadi tiap APK bisa memperbarui yang terpasang.
- Catatan: perubahan web saja (index.html) sebenarnya tidak butuh APK baru karena TWA memuat situs; rilis tetap dibuat agar sederhana. Bisa dipersempit ke `paths: twa/**, manifest, ikon` bila terlalu ramai.

## Update: UI ala Google Drive + Supabase (20 Des 2026)
- Permintaan: tampilan folder dulu (bukan langsung file), tampilan grid, hapus semua akses ke aplikasi Google Drive, samakan tab dengan aplikasi Drive, akun untuk menyimpan data login via Supabase (+ ajarkan detail).
- UI: tab bawah Beranda / Berbintang / Dibagikan / File. Tab File = "Drive Saya": mulai dari folder akar semua akun, ketuk folder untuk masuk, breadcrumb, tombol Kembali Android naik satu folder. Beranda = file terbaru (tanpa folder), Berbintang = starred, Dibagikan = sharedWithMe. Kisi ala Drive (kartu dengan ikon folder besar) jadi tampilan awal; ada 4 tampilan. Urutan per tab (File: Nama A-Z, lainnya: Terbaru). Folder selalu di atas.
- Akun & total penyimpanan dipindah ke sheet 👤 (kanan atas). Filter akun jadi chip.
- Semua akses ke Drive dihapus: tombol ↗, Pratinjau Drive (iframe), webViewLink. File dibuka di dalam aplikasi: video/audio via streaming, gambar langsung, lainnya tombol Unduh (Google Docs diekspor PDF). Pemutar ikut riwayat (Kembali menutup pemutar). "Komputer" tidak dibuat: API Drive tidak menyediakannya.
- Supabase (opsional, aktif bila URL + Publishable key diisi di ⚙️): sheet ☁️ Akun Cloud (daftar/masuk email+sandi). Akun Google ditambah lewat alur kode; refresh token disimpan terenkripsi (AES-GCM) di tabel `google_accounts` lewat Edge Function `google-auth`; token Google disegarkan otomatis, akun muncul di perangkat lain setelah masuk. Aplikasi menolak secret/service_role key.
- Berkas baru: supabase/schema.sql, supabase/functions/google-auth/index.ts, docs/SUPABASE.md (panduan langkah demi langkah). Secrets Edge Function: GOOGLE_CLIENT_ID, GOOGLE_CLIENT_SECRET, TOKEN_ENC_KEY.
- Diuji (jsdom + mock): navigasi folder, tab, riwayat, tampilan, pemutar, alur cloud, logika Edge Function. Belum diuji dengan Supabase/Google sungguhan atau di HP.
- Catatan: tanpa refresh token, token Google habis ±1 jam; itu alasan memakai Supabase. Bila Google tidak mengirim refresh token, cabut akses aplikasi di akun Google lalu tambah akun lagi.

## Update: riwayat, ganti sandi, unduh, gestur pemutar, zoom, mengambang (20 Des 2026)
- Permintaan: riwayat terakhir dibuka; pengaturan ganti password; aktifkan download; ketuk kanan/kiri geser 10 detik; zoom in/out saat video; putar video di atas aplikasi lain.
- Riwayat: 30 file terakhir dibuka, tampil di tab Beranda ("Terakhir dibuka", 8 teratas, tombol Hapus). Tersimpan terenkripsi (kunci sandi aplikasi), bisa dihapus dari Pengaturan, ikut terhapus saat atur ulang. Dibuka dari riwayat tetap minta sandi file.
- Ganti sandi (Pengaturan > Ganti sandi): sandi aplikasi (verifikasi sandi lama, lalu data akun, sesi cloud, dan riwayat dienkripsi ulang dengan kunci baru) dan sandi file (terpisah, verifikasi sandi file lama).
- Unduh: tombol ⬇ Unduh di pemutar untuk semua file; lewat service worker `_dl/` (streaming, tanpa batas 300 MB, progres di notifikasi unduhan; Google Docs diekspor PDF). Saklar "Izinkan unduh file" di Pengaturan (default aktif). Cadangan: blob bila SW belum aktif.
- Pemutar baru dengan kontrol sendiri: ketuk 2x kiri/kanan = ∓10 detik (ketuk lagi menambah), tombol ⏪10 ⏯ 10⏩, slider, ketuk 1x tampil/sembunyi kontrol, ketuk 2x tengah = zoom 2,5x, cubit dua jari zoom 1-6x, geser saat zoom, tombol ＋/－, layar penuh (kunci landscape untuk video lebar), mode mengambang (PiP). Gambar juga bisa di-zoom.
- Mengambang di atas aplikasi lain memakai Picture-in-Picture Chrome. Tidak perlu ubah APK (TWA dijalankan oleh Chrome); ketersediaan tergantung versi Android/Chrome. Tombol ⧉ hanya tampil bila didukung. Saat PiP aktif aplikasi tidak terkunci otomatis. Belum diuji di HP.
- Keyboard tetap terkunci saat pemutar terbuka.
- Diuji (jsdom/mock): riwayat, enkripsi ulang saat ganti sandi, unduh, gestur, zoom, PiP, SW _dl. Belum di HP.

## Update: cache video sementara di perangkat (20 Des 2026)
- Pertanyaan: bisakah cache video yang diputar tersimpan sementara di perangkat? Jawaban: bisa, sudah dibuat.
- Cara kerja: service worker menyimpan video yang diputar per potongan 2 MB di Cache Storage (`dg-media`). Putar ulang dan geser mundur tidak mengunduh lagi; potongan yang ada di cache bisa diputar tanpa koneksi. Potongan yang belum ada diambil dari Drive.
- Pengaturan (⚙️): ukuran cache Mati / 256 MB / 512 MB / 1 GB (default) / 2 GB; info pemakaian; tombol Hapus cache video; opsi "Hapus cache saat aplikasi dikunci" (default mati). Menurunkan batas di bawah pemakaian atau memilih Mati menghapus cache.
- "Sementara": bila penuh, potongan yang paling lama tidak dipakai dibuang (LRU); yang tidak dipakai 7 hari dibuang (saat ada pemutaran baru dan saat aplikasi dibuka); semua dihapus oleh Atur ulang data. Browser/Android juga boleh menghapus cache saat penyimpanan penuh.
- Catatan privasi: isi cache tersimpan tidak terenkripsi di penyimpanan aplikasi/Chrome pada perangkat ini (hanya bisa dibaca aplikasi ini). Untuk perangkat bersama, aktifkan "Hapus cache saat dikunci" atau pilih Mati.
- Unduhan (_dl) dan "Putar via unduh" tidak memakai cache ini. Diuji dengan Cache API/Drive tiruan; belum di HP.

## Tanya jawab: kenapa video sering buffering (20 Des 2026)
- Dari kode: setelah cache video (PR #11) aktif, streaming mengambil potongan 2 MB satu per satu, menunggu potongan penuh dulu, tanpa mengambil yang berikutnya lebih awal. Tiap potongan = satu permintaan baru ke Drive (latensi 0,2-0,6 dtk di seluler), jadi video bitrate tinggi (rekaman layar 1+ GB) mudah tersendat.
- Perbaikan: prefetch paralel 3 potongan ke depan (cache >= 256 MB; cache kecil 1 potongan), dimulai bersamaan dengan potongan pertama; video preload=auto; service worker mengukur kecepatan unduh. Di pengujian tiruan 4 potongan terbaca 84 ms vs 240 ms berurutan.
- Pemutar kini menampilkan saat buffering: kecepatan unduh vs bitrate video (mis. "unduhan 400 KB/dtk, video butuh ±1,0 MB/dtk. Koneksi lebih lambat dari bitrate video").
- Penyebab lain di luar aplikasi: sinyal/Wi-Fi lambat, bitrate file tinggi, MP4 tanpa "faststart" (metadata di akhir file, awal putar lama), pembatasan kuota/unduhan Drive per file. Bila pesan menunjukkan unduhan jauh di bawah bitrate, penyebabnya jaringan atau pembatasan Drive, bukan aplikasi.

## Update: geser untuk file berikutnya/sebelumnya (20 Des 2026)
- Permintaan: geser ke kanan = file berikutnya, ke kiri = file sebelumnya (sesuai permintaan; arah ini kebalikan dari kebiasaan galeri, bisa dibalik dengan satu baris `navFile(dx>0?1:-1)`).
- Berlaku di pemutar (video, audio, gambar, dan file lain). Urutan mengikuti daftar yang sedang tampil (folder atau hasil pencarian); folder dilewati; judul menampilkan posisi "(3/15)", tanda "+" bila masih ada halaman berikutnya (dimuat otomatis saat sampai ujung).
- Syarat geser: >70 px, dominan horizontal, <0,9 dtk, tidak sedang diperbesar (saat zoom, geser = menggeser gambar). Tombol ‹ › di bilah atas dan tombol Next/Previous di notifikasi media sebagai alternatif.
- Di ujung daftar muncul "Ini file terakhir/pertama". Bila sandi file sudah kedaluwarsa, pemutar ditutup lalu diminta sandi file. Pindah file tidak menambah entri tombol Kembali. File dari riwayat (di luar daftar) tidak bisa digeser.
- File non-media kini tampil dengan ikon di area pemutar supaya tetap bisa digeser.

## Tanya jawab: video masih patah-patah (20 Des 2026)
- "Patah-patah" bisa dua hal: (a) jaringan lambat, video berhenti menunggu data (buffering); (b) perangkat kesulitan memproses/menampilkan video, frame terlewat. Dari sisi pengembang tidak bisa dibedakan, jadi ditambah panel info.
- Panel info pemutaran (tombol ⓘ di kontrol pemutar): resolusi, frame total/dibuang (getVideoPlaybackQuality), frame per detik, buffer di depan, kecepatan unduh vs kebutuhan video, jenis jaringan, status, ukuran cache, plus kesimpulan otomatis: banyak frame dibuang (>10% dan >=10 frame/dtk) = perangkat; buffer < 2 dtk = jaringan.
- Optimasi kecil: will-change:transform hanya saat zoom (sebelumnya selalu aktif, bisa memaksa komposisi GPU saat tanpa zoom), pembaruan DOM progres hanya saat kontrol terlihat.
- Langkah uji mandiri: (1) buka ⓘ saat patah-patah dan lihat kesimpulan; (2) coba cache video "Mati" di Pengaturan (menguji pengaruh cache/prefetch); (3) coba "Putar via unduh" (file penuh di perangkat): mulus = penyebab jaringan; tetap patah = penyebab pemrosesan video di perangkat (resolusi/codec/fps tinggi, hemat daya).
- Dugaan kuat untuk file rekaman layar (Screenrecorder, 400 MB-1,3 GB): bitrate tinggi dan frame rate variabel; beberapa HP kesulitan di WebView/Chrome meski mulus di pemutar bawaan.

## Update: arah geser dibalik (20 Des 2026)
- Permintaan: balik bagian geser. Sekarang: geser ke KIRI = file berikutnya, geser ke KANAN = file sebelumnya (kebiasaan galeri HP). Sebelumnya kebalikannya.
- Perubahan satu baris di pemutar (`navFile(dx<0?1:-1)`); aturan lain tetap (>70 px, dominan horizontal, tidak saat zoom, folder dilewati). Tombol ‹ › tidak berubah. Tes diperbarui dan lulus.

## Update: lanjut posisi terakhir + kecepatan/timer/otomatis/ulang (20 Des 2026)
- Permintaan: kerjakan saran 1 dan 2.
- Lanjut dari posisi terakhir: posisi tiap video/audio disimpan (per akun+file) tiap 5 dtk, saat jeda, pindah file, tutup, dan sebelum dikunci. Disimpan terenkripsi (kunci sandi aplikasi), ikut dienkripsi ulang saat ganti sandi, dihapus oleh "Hapus riwayat dan posisi putar" / Atur ulang / dibuang dari memori saat dikunci. Maks. 300 entri. Tidak disimpan bila <10 dtk atau <15 dtk dari akhir (dianggap selesai). Saat dibuka lagi: mulai 3 dtk sebelum posisi, muncul "Dilanjutkan dari 2:05" + tombol "Dari awal". Opsi bisa dimatikan di menu ⋯. Riwayat di Beranda menampilkan persen ditonton.
- Kecepatan putar 0,5/0,75/1/1,25/1,5/2x: tombol cepat "1×" (berputar) + menu ⋯; tersimpan dan diterapkan ke file berikutnya.
- Menu ⋯ di pemutar: kecepatan, timer tidur (15/30/60 mnt atau jeda di akhir file; tetap berjalan saat lanjut ke file lain, batal saat pemutar ditutup; ikon ⏲ di tombol), putar otomatis video/audio berikutnya (tersimpan, default mati; melewati gambar/PDF/folder; tidak meminta sandi file saat otomatis; berhenti di akhir daftar), ulangi file ini (sesi saja), lanjutkan dari posisi terakhir.
- Diuji (jsdom): 44+ skenario baru. Belum di HP.

## Update: saran 3, 4, 5 (20 Des 2026)
### 3. Kecerahan dan volume (gestur)
- Geser vertikal di pemutar: separuh kiri = kecerahan, separuh kanan = volume (atas = naik). Indikator ☀/🔊 dengan persen. Zona mati 14 px, lalu seluruh gerakan dihitung.
- Kecerahan = peredupan perangkat lunak (lapisan hitam, 15%-100%); aplikasi web tidak bisa mengatur lampu layar. Direset saat pemutar ditutup. Volume = V.volume (relatif terhadap volume sistem), tersimpan di preferensi.
- Gambar: hanya kecerahan. Saat diperbesar, geser vertikal menggeser gambar. Tidak mengganggu geser horizontal (pindah file), ketuk 2x, cubit.
### 4. Layar Penyimpanan (👤 > 📊 Penyimpanan)
- Memindai file milik akun (q: 'me' in owners, bukan folder, tidak di sampah) urut quotaBytesUsed menurun, berhenti saat di bawah ambang (≥1 / ≥10 / ≥100 MB, bawaan 10 MB), maks. 40 halaman x 1000 per akun. Hanya baca.
- Tab Terbesar (100 teratas, total) dan Duplikat (checksum MD5 + ukuran sama, lintas akun; urut hemat terbesar, total ±hemat). File tanpa MD5 tidak dikelompokkan. Ketuk baris untuk memutar/membuka. Ada tombol Batal, filter akun, dan pesan galat per akun.
### 5. Kunci otomatis + buka dengan sidik jari / kunci layar
- Pengaturan: kunci otomatis setelah di latar belakang 30 dtk / 1 mnt (bawaan) / 5 mnt / 15 mnt / 1 jam.
- Buka cepat memakai WebAuthn (passkey platform, userVerification wajib, rp.id = domain). Kunci aplikasi (AES) dibungkus kunci AES yang tidak bisa diekspor di IndexedDB; dibuka hanya setelah verifikasi perangkat berhasil. Sandi tetap bisa dipakai. Layar kunci: tombol 👆, dan otomatis menawarkan saat terkunci ssendiri (bukan saat tombol 🔒 ditekan).
- Dibungkus ulang otomatis saat ganti sandi; dihapus saat dimatikan atau Atur ulang data. kdf kini menghasilkan kunci yang bisa diekspor (hanya di memori JS) agar bisa dibungkus.
- Catatan keamanan: ini gerbang perangkat lunak berbasis kunci layar Android (bukan pengikatan perangkat keras/PRF). Saat aktif, kunci aplikasi tersimpan di perangkat dalam bentuk terbungkus. Passkey bisa tersimpan di pengelola sandi Google; bila perangkat tanpa sidik jari, bisa meminta PIN/pola. Belum diuji di HP; bila tidak didukung, tombol memberi pesan dan sandi tetap bekerja.
- Diuji (jsdom + WebAuthn/IndexedDB tiruan): semua gestur, pemindaian, alur biometrik.

## Update: fitur yang menyusul (20 Des 2026)
1. Sematkan untuk offline: tombol 📌 di pemutar (video/audio). Service worker menyimpan semua potongan 2 MB di cache `dg-pin` (tidak dibuang otomatis), progres NDJSON, bisa dijeda/dilanjutkan, antrean berurutan, cek ruang (storage.estimate) + minta penyimpanan persisten. Putar offline tanpa token valid dan tanpa cache sementara. Bagian "Disematkan (offline)" di Beranda (✕ hapus satu, Hapus semua; juga di Pengaturan). Catatan: file tersemat tersimpan tidak terenkripsi di penyimpanan aplikasi.
2. Pilih banyak file: tombol ☑ Pilih di bilah alat; kotak centang; bilah aksi: Semua, ⬇ Unduh (berurutan lewat _dl, jeda 1,5 dtk; Google Docs jadi PDF; Chrome bisa meminta izin unduhan berganda), 📌 Offline, ⭐ Favorit, Selesai. Folder tetap bisa dibuka (mengakhiri mode pilih).
3. Favorit di aplikasi: tombol ☆/★ di pemutar dan aksi massal; bagian "Favorit di aplikasi" di tab Berbintang (folder favorit membuka folder). Terenkripsi, maks. 500, tombstone untuk sinkron.
4. Sinkron Supabase (riwayat, posisi putar, favorit, pengaturan): tabel `user_sync` + RLS (jalankan schema.sql terbaru), lewat PostgREST dengan JWT pengguna. Gabung per entri, yang terbaru menang (posisi selesai = tombstone); otomatis saat buka, ±8 dtk setelah perubahan, tiap 5 mnt; tombol manual di ☁️ Akun Cloud. Tidak memuat token. Isi tersimpan sebagai JSON biasa di proyek Supabase pengguna.
5. Subtitle: mencari .srt/.vtt bernama sama di daftar/folder (atau lewat API bila perlu), memuat otomatis, tampil sebagai lapisan sendiri (tidak ikut zoom), menu ⋯: pilih track/Mati, geser waktu ±0,5 dtk, ukuran A−/A+, muat dari perangkat. Deteksi UTF-8 atau windows-1252.
6. Pemberitahuan APK baru: workflow kini membuat startUrl `/drive-gabungan/?apk=<nomor build>`; aplikasi membaca nomor itu, membandingkan dengan rilis terbaru di GitHub (build-N), menampilkan banner dengan tautan unduh xdrive.apk; periksa otomatis maks. tiap 6 jam, bisa dimatikan, tombol Periksa sekarang. APK lama (tanpa nomor) ditandai "tidak diketahui".
- Diuji (jsdom + tiruan): SW sematan, putar offline, antrean, pilih banyak, favorit, parser subtitle, penggabungan sinkron, pemeriksaan versi. Belum di HP.

## Update: email tersembunyi, tirai privasi, PiP mengikuti orientasi (20 Des 2026)
### Nama email Drive disembunyikan
- Di seluruh tampilan, email akun diganti label "Akun 1", "Akun 2", dst. (kartu akun, baris file, chip filter, riwayat, sematan, favorit, Penyimpanan, pesan peringatan, info akun cloud jadi "akun cloud"). Avatar menampilkan nomor akun. Email juga dibersihkan dari atribut HTML (onclick memakai indeks).
- Nomor akun (`n`) tersimpan terenkripsi bersama data akun, tetap saat dibuka kembali; akun baru mendapat nomor berikutnya, nomor lama tidak berubah. Sinkron cloud memproses akun berurutan menurut email agar penomoran awal deterministik. Nomor bersifat per perangkat.
- Pengaturan: "Sembunyikan nama email akun Google" (bawaan aktif). Bila dimatikan tampil nama sebelum @ seperti semula. Jendela login Google tentu tetap menampilkan email (di luar kendali aplikasi).
### Tirai privasi (konten tidak tampil saat kembali dari layar utama)
- Begitu aplikasi ke latar belakang (visibilitychange/pagehide), layar langsung ditutup tirai gelap "Ketuk untuk melanjutkan". Saat dibuka kembali konten tetap tertutup sampai diketuk; jika batas kunci terlewati, aplikasi terkunci dan tirai disingkirkan. Tidak dipasang saat PiP aktif. Bisa dimatikan ("Tutup layar saat keluar ke layar utama").
- Opsi kunci otomatis baru: "Segera saat kembali" (selain 30 dtk ... 1 jam). Masa tenggang 2 menit (login Google/Sambung), 1 menit (pilih subtitle dari perangkat), 30 dtk (tautan unduh APK) agar jendela tersebut tidak memicu kunci/tirai.
- Batasan: web/TWA tidak bisa memaksa FLAG_SECURE, jadi gambar pratinjau di daftar aplikasi terbaru (recents) Android tidak dijamin kosong; tirai bekerja untuk tampilan saat kembali ke aplikasi.
### PiP mengikuti isi
- Sebelum masuk PiP: tunggu metadata video, reset zoom, masuk layar penuh (jika belum), kunci orientasi sesuai video (lebar/persegi = landscape, tegak = portrait), lalu requestPictureInPicture. Keluar PiP: orientasi dilepas, layar penuh ditutup (hanya bila kita yang membukanya). Gagal kunci orientasi/layar penuh tidak menggagalkan PiP. Opsi "PiP mengikuti orientasi video" (bawaan aktif).
- Catatan: ukuran dan bentuk jendela akhir ditentukan Chrome/Android dari rasio video; aplikasi hanya menyelaraskan orientasi. Belum diuji di HP; bila hasilnya masih tidak sesuai, kirim contoh (resolusi video + hasil PiP).
- Diuji (jsdom): 40+ skenario baru; seluruh rangkaian lama tetap lulus.

## Update: integrasi Telegram baca + unggah (20 Des 2026)
- Permintaan: gabungkan "Clode Telegram" (Telegram Cloud). Dipilih cakupan: baca + unggah.
- Cara: login akun Telegram sendiri lewat MTProto memakai library GramJS 2.26.22 (dibundel esbuild jadi `vendor/gramjs.js`, ±950 KB, dimuat hanya saat dipakai; skrip build di `tools/gramjs`). Butuh api_id/api_hash dari my.telegram.org. Bot API tidak dipakai (batas 20/50 MB). Panduan: docs/TELEGRAM.md.
- Risiko dijelaskan: sesi = akses penuh akun Telegram (jauh lebih luas dari Drive baca-saja); saran akun khusus. Sesi + api_hash tersimpan terenkripsi (kunci sandi aplikasi), diputus dan dibuang dari memori saat dikunci, ikut dienkripsi ulang saat ganti sandi, dihapus oleh Atur ulang data. Keluar = auth.LogOut.
- Model: Telegram menjadi pseudo-akun `kind:'tg'` (label "Telegram"), tidak ikut persist akun Google, tidak ikut Berbintang/Dibagikan/Penyimpanan. Chat terpilih = folder di tab File (Saved Messages selalu ada); Beranda = media terbaru Saved Messages; pencarian di dalam chat memakai search Telegram; paginasi per 100 pesan. ID file `tg_<chat>_<pesan>`.
- Streaming: SW → halaman lewat MessageChannel (`{dg:'tg',id,off,len}`); halaman mengambil dengan iterDownload (4 x 512 KB, offset bigInt) → potongan 2 MB dipakai ulang oleh cache sementara, sematan offline, dan unduhan `_dl` (tanpa batas ukuran). Gambar/subtitle lewat downloadMedia. Aplikasi harus terbuka saat streaming.
- Unggah: potongan 512 KB (SaveFilePart ≤10 MB, SaveBigFilePart di atasnya), 3 paralel, tanpa memuat seluruh file ke memori, SendMedia dokumen (forceFile), batas 2 GB (4 GB Premium), antrean berurutan, bisa dibatalkan, progres. Tombol ⬆ Unggah muncul di dalam folder chat Telegram.
- Perbaikan bundel: polyfill dimuat paling awal; `crypto` diarahkan ke implementasi crypto GramJS (bukan stub kosong); Buffer diekspor lewat GramJS.Buffer.
- Diuji (jsdom + GramJS tiruan + SW tiruan): bundel termuat dan objek API unggah bisa dibuat/serialisasi; login, 2FA, sesi terenkripsi; daftar/paginasi/pencarian; jembatan potongan; unggah kecil/besar/batal/gagal/batas ukuran; keluar/kunci. TIDAK diuji terhadap server Telegram sungguhan (jaringan sandbox terbatas), jadi kemungkinan perlu beberapa iterasi bersama pengguna.

## Tanya jawab: unggah ke Telegram Cloud masuk ke mana, foto gagal (20 Des 2026)
- Tujuan unggahan = chat yang dipilih di panel ✈️ Telegram (menu "Unggah ke Telegram"; bawaan Saved Messages / "Pesan Tersimpan"), atau chat tempat Anda berada saat menekan ⬆ Unggah. Di aplikasi Telegram: Pesan Tersimpan atau chat itu. Di aplikasi ini: tab File > folder chat; tab Beranda menampilkan media terbaru Saved Messages. File dikirim sebagai DOKUMEN (kualitas asli, tanpa pratinjau foto di Telegram).
- Dugaan kuat penyebab gagal: pemilih file sistem membuat halaman "tersembunyi". Dengan kunci otomatis "Segera saat kembali" (opsi baru) aplikasi langsung terkunci setelah memilih foto, lalu `lock()` memutus Telegram dan membatalkan antrean unggahan. Perbaikan: masa tenggang 2 menit (graceLock) saat membuka pemilih file Telegram (tombol Pilih file dan ⬆ Unggah).
- Perbaikan lain: sambung ulang otomatis bila koneksi Telegram terputus (tgEnsure sebelum unggah/unduh/daftar), pesan jelas bila gagal menyambung, tujuan tampil di baris unggahan ("→ Film Keluarga"), pesan sukses menyebut tujuan dan bahwa file muncul sebagai berkas, layar dijaga menyala selama unggahan (Wake Lock; dilepas saat selesai/kunci), galat Telegram ditampilkan apa adanya di baris unggahan.
- Catatan: selama mengunggah, biarkan aplikasi terbuka (Android dapat membekukan halaman di latar belakang). Diuji dengan tiruan; belum dengan server Telegram.
