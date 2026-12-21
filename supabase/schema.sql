-- Drive Gabungan: tabel penyimpan login Google (refresh token terenkripsi).
-- Jalankan di Supabase: SQL Editor > New query > tempel > Run.

create table if not exists public.google_accounts (
  id            uuid primary key default gen_random_uuid(),
  user_id       uuid not null references auth.users(id) on delete cascade,
  email         text not null,
  refresh_token text not null,            -- dienkripsi AES-GCM oleh Edge Function
  created_at    timestamptz not null default now(),
  updated_at    timestamptz not null default now(),
  unique (user_id, email)
);

-- RLS aktif TANPA policy: aplikasi (anon/authenticated) tidak bisa membaca tabel ini.
-- Hanya Edge Function (service role) yang boleh.
alter table public.google_accounts enable row level security;
revoke all on table public.google_accounts from anon, authenticated;
grant select, insert, update, delete on table public.google_accounts to service_role;

-- ---------------------------------------------------------------
-- Sinkron riwayat, posisi putar, favorit, dan pengaturan antar perangkat.
-- Tiap pengguna hanya bisa membaca/menulis barisnya sendiri (RLS).
-- Catatan: isi disimpan sebagai JSON biasa (nama file, posisi putar); tanpa token Google.
-- ---------------------------------------------------------------
create table if not exists public.user_sync (
  user_id    uuid primary key references auth.users(id) on delete cascade,
  data       jsonb not null default '{}'::jsonb,
  updated_at timestamptz not null default now()
);
alter table public.user_sync enable row level security;

drop policy if exists "user_sync_select_own" on public.user_sync;
drop policy if exists "user_sync_insert_own" on public.user_sync;
drop policy if exists "user_sync_update_own" on public.user_sync;
create policy "user_sync_select_own" on public.user_sync for select to authenticated using (auth.uid() = user_id);
create policy "user_sync_insert_own" on public.user_sync for insert to authenticated with check (auth.uid() = user_id);
create policy "user_sync_update_own" on public.user_sync for update to authenticated using (auth.uid() = user_id) with check (auth.uid() = user_id);

revoke all on table public.user_sync from anon;
grant select, insert, update on table public.user_sync to authenticated;
