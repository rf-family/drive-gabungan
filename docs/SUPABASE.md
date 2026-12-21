# Panduan menyambungkan Drive Gabungan ke Supabase

Dengan Akun Cloud, login Google Anda **tersimpan di server Supabase milik Anda sendiri**, sehingga:

- akun Google tetap tersambung (tidak perlu login Google tiap jam),
- cukup masuk akun cloud di HP/perangkat lain, semua akun Google langsung muncul,
- tidak ada pihak ketiga selain Google dan Supabase Anda.

> Yang disimpan adalah *refresh token* Google (izin baca Drive), **bukan sandi Google Anda**. Aplikasi tidak pernah mengetahui sandi Google.

## Cara kerja singkat

```
Aplikasi (HP) ──masuk──▶ Supabase Auth (email + sandi akun cloud)
     │
     └─ minta token ──▶ Edge Function "google-auth" ──▶ Google
                              │
                              └─ simpan refresh token (terenkripsi AES-GCM) di tabel google_accounts
```

Tabel `google_accounts` **tidak bisa dibaca aplikasi**; hanya Edge Function yang bisa. Refresh token juga dienkripsi dengan kunci rahasia (`TOKEN_ENC_KEY`) yang hanya ada di Edge Function.

## Yang perlu disiapkan

- Akun Supabase gratis: https://supabase.com
- OAuth Client ID Google yang sudah dipakai aplikasi (tipe Web application)
- Semua langkah bisa dilakukan dari browser HP

---

## Bagian A. Buat proyek Supabase

1. Buka https://supabase.com/dashboard, masuk, lalu **New project**.
2. Isi nama (mis. `drive-gabungan`), buat **Database password** (simpan), pilih region terdekat (mis. Singapore), lalu **Create new project**. Tunggu 1-2 menit.

## Bagian B. Ambil URL dan Publishable key

1. Di proyek, buka **Connect** (tombol di bagian atas) atau **Project Settings > API Keys**.
2. Salin dua nilai:
   - **Project URL**, bentuknya `https://xxxxxxxx.supabase.co`
   - **Publishable key**, bentuknya `sb_publishable_...` (kunci lama `anon` yang diawali `eyJ` juga bisa)
3. **Jangan** salin *Secret key* / `service_role`. Kunci itu hanya untuk server.

## Bagian C. Atur login email

1. Buka **Authentication > Providers > Email**.
2. Untuk pemakaian pribadi paling mudah: **matikan "Confirm email"**, lalu Save. (Kalau dibiarkan aktif, setelah Daftar Anda harus klik tautan konfirmasi di email dulu.)

## Bagian D. Buat tabel

1. Buka **SQL Editor > New query**.
2. Tempel seluruh isi berkas `supabase/schema.sql` dari repo ini, lalu **Run**. Harus muncul "Success".

## Bagian E. Pasang Edge Function

1. Buka **Edge Functions** di menu kiri.
2. Tekan **Deploy a new function** lalu pilih **Via Editor**.
3. Isi nama fungsi persis: `google-auth`.
4. Hapus kode contoh, tempel seluruh isi `supabase/functions/google-auth/index.ts`, lalu **Deploy**.
5. Biarkan pengaturan *Verify JWT* default (aktif). Kalau nanti muncul error `401 Invalid JWT` sebelum kode jalan, buka pengaturan fungsi `google-auth` dan matikan **Verify JWT with legacy secret**. Aman, karena fungsi memeriksa login pengguna sendiri.

## Bagian F. Isi Secrets untuk Edge Function

Buka **Edge Functions > Secrets**, tambahkan tiga secret:

| Nama | Isi |
|---|---|
| `GOOGLE_CLIENT_ID` | Client ID Google yang sama dengan di aplikasi |
| `GOOGLE_CLIENT_SECRET` | Client secret dari Google (lihat di bawah) |
| `TOKEN_ENC_KEY` | Teks acak panjang buatan Anda, minimal 16 karakter (mis. 40 huruf/angka acak). **Simpan di tempat aman**; kalau hilang/berubah, token tersimpan tidak bisa dibaca dan Anda harus menambah akun Google ulang. |

**Mengambil Client secret Google:** Google Cloud Console > APIs & Services > Credentials > klik OAuth client Anda. Salin **Client secret**. Bila tidak terlihat, tekan **Add secret** untuk membuat yang baru.
Di client yang sama, **Authorized JavaScript origins** harus berisi `https://rf-family.github.io` (sudah ada bila aplikasi sudah jalan). Alur ini tidak butuh redirect URI.

## Bagian G. Sambungkan aplikasi

1. Buka aplikasi (APK atau https://rf-family.github.io/drive-gabungan/), buka kunci.
2. Ketuk **⚙️ Pengaturan**. Isi **Supabase Project URL** dan **Publishable key** dari Bagian B (Client ID Google sudah terisi). Ketuk **Simpan**. Aplikasi menolak secret/service_role key.
3. Ketuk **👤** lalu **☁️ Akun Cloud**. Isi email dan sandi (minimal 8 karakter) untuk akun cloud Anda, tekan **Daftar**, lalu **Masuk**.
4. Ketuk **+ Tambah akun Google** dan izinkan akses. Akun langsung tersimpan di cloud.
5. Di HP lain: pasang aplikasi, isi pengaturan yang sama, **Masuk** akun cloud. Semua akun Google muncul otomatis.

> Sandi akun cloud berbeda dengan sandi aplikasi (kunci layar). Sandi aplikasi tetap melindungi data di perangkat.

## Bagian H (opsional). Sinkron riwayat, posisi putar, favorit

Fitur ini memakai tabel `user_sync` (ada di `supabase/schema.sql`). Jika Anda sudah menjalankan `schema.sql` sebelumnya, jalankan lagi seluruh isinya (aman diulang) atau hanya bagian `user_sync`.

- Setelah masuk akun cloud, aplikasi menyinkronkan otomatis (saat dibuka, sekitar 8 detik setelah ada perubahan, dan tiap 5 menit). Tombol manual: 👤 > ☁️ Akun Cloud > 🔁 Sinkronkan riwayat, posisi, favorit.
- Yang disinkronkan: riwayat terakhir dibuka, posisi putar, favorit, dan beberapa pengaturan (tampilan, kecepatan, putar otomatis, ukuran subtitle). Yang paling baru menang.
- Aturan keamanan (RLS): setiap pengguna hanya bisa membaca dan menulis barisnya sendiri.
- Privasi: isi disimpan sebagai JSON biasa (nama file dan posisi putar) di proyek Supabase Anda. Token Google tidak ikut. Tidak ada enkripsi tambahan di sisi server selain bawaan Supabase.

## Pemecahan masalah

| Pesan / gejala | Penyebab dan solusi |
|---|---|
| `Isi Supabase URL dan key...` | Bagian G langkah 2 belum disimpan. |
| `Invalid login credentials` | Email/sandi salah, atau belum Daftar. |
| Setelah Daftar tidak bisa Masuk | "Confirm email" masih aktif. Klik tautan di email, atau matikan (Bagian C). |
| `Belum masuk akun cloud.` / 401 | Masuk ulang di ☁️ Akun Cloud. Jika `Invalid JWT`, lihat Bagian E langkah 5. |
| `Secret belum lengkap...` | Salah satu dari tiga secret (Bagian F) belum diisi atau salah nama. Setelah menambah secret, tidak perlu deploy ulang. |
| `permission denied for table google_accounts` | `schema.sql` belum dijalankan penuh (baris `grant ... to service_role`). Jalankan lagi. |
| `Google tidak mengirim refresh token` | Akun pernah memberi izin sebelumnya. Cabut akses aplikasi di akun Google (Keamanan > Aplikasi pihak ketiga), lalu Tambah akun lagi. |
| `tabel user_sync belum ada` | Jalankan `supabase/schema.sql` terbaru di SQL Editor (Bagian H). |
| `Google: invalid_client` | Client ID/secret di Bagian F salah atau tidak berpasangan. |
| `(perlu login Google lagi)` | Izin dicabut atau kedaluwarsa. Tekan Tambah akun Google lagi. |
| Proyek tidak merespons | Proyek gratis Supabase di-*pause* bila tidak dipakai lama. Buka dashboard dan tekan Restore. |

## Keamanan

- Aplikasi hanya memakai **Publishable key** (aman dilihat publik). Secret key tidak pernah dipakai di aplikasi.
- Tabel `google_accounts` memakai RLS tanpa policy: aplikasi tidak bisa membacanya.
- Refresh token terenkripsi AES-GCM. Kunci enkripsi hanya ada di secret Edge Function.
- Sesi akun cloud di perangkat disimpan terenkripsi dengan sandi aplikasi, dan dibuang dari memori saat aplikasi dikunci.
- Ingin mencabut semua akses? Keluar dari akun cloud, hapus akun di ☁️ / Lepas akun (ikut mencabut izin di Google), atau hapus baris di tabel `google_accounts`.
