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
