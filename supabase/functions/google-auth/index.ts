// Edge Function "google-auth" untuk Drive Gabungan.
// Menyimpan refresh token Google (terenkripsi) milik pengguna Supabase, dan
// menukarnya menjadi access token baru kapan pun aplikasi butuh.
//
// Secret yang harus diisi (Edge Functions > Secrets):
//   GOOGLE_CLIENT_ID, GOOGLE_CLIENT_SECRET, TOKEN_ENC_KEY (teks acak minimal 16 karakter)
// SUPABASE_URL dan kunci admin disediakan otomatis oleh Supabase.
import { createClient } from 'npm:@supabase/supabase-js@2'

const CORS = {
  'Access-Control-Allow-Origin': '*',
  'Access-Control-Allow-Headers': 'authorization, x-client-info, apikey, content-type',
  'Access-Control-Allow-Methods': 'POST, OPTIONS',
}
const json = (body: unknown, status = 200) =>
  new Response(JSON.stringify(body), { status, headers: { ...CORS, 'Content-Type': 'application/json' } })

const CLIENT_ID = Deno.env.get('GOOGLE_CLIENT_ID') ?? ''
const CLIENT_SECRET = Deno.env.get('GOOGLE_CLIENT_SECRET') ?? ''
const ENC = Deno.env.get('TOKEN_ENC_KEY') ?? ''

function adminKey(): string {
  try {
    const k = JSON.parse(Deno.env.get('SUPABASE_SECRET_KEYS') ?? '{}')
    if (k.default) return k.default
  } catch (_) { /* pakai kunci lama */ }
  return Deno.env.get('SUPABASE_SERVICE_ROLE_KEY') ?? ''
}
const admin = createClient(Deno.env.get('SUPABASE_URL') ?? '', adminKey(), {
  auth: { persistSession: false, autoRefreshToken: false },
})

// ---- enkripsi refresh token (AES-GCM, kunci = SHA-256 dari TOKEN_ENC_KEY) ----
const b64 = (u: Uint8Array) => btoa(String.fromCharCode(...u))
const unb64 = (s: string) => Uint8Array.from(atob(s), (c) => c.charCodeAt(0))
async function aesKey() {
  const h = await crypto.subtle.digest('SHA-256', new TextEncoder().encode(ENC))
  return crypto.subtle.importKey('raw', h, 'AES-GCM', false, ['encrypt', 'decrypt'])
}
async function seal(text: string) {
  const iv = crypto.getRandomValues(new Uint8Array(12))
  const ct = new Uint8Array(await crypto.subtle.encrypt({ name: 'AES-GCM', iv }, await aesKey(), new TextEncoder().encode(text)))
  return b64(iv) + '.' + b64(ct)
}
async function unseal(s: string) {
  const [i, c] = s.split('.')
  return new TextDecoder().decode(await crypto.subtle.decrypt({ name: 'AES-GCM', iv: unb64(i) }, await aesKey(), unb64(c)))
}

const TOKEN_URL = 'https://oauth2.googleapis.com/token'
async function googleToken(params: Record<string, string>) {
  const r = await fetch(TOKEN_URL, {
    method: 'POST',
    headers: { 'Content-Type': 'application/x-www-form-urlencoded' },
    body: new URLSearchParams({ client_id: CLIENT_ID, client_secret: CLIENT_SECRET, ...params }),
  })
  return { ok: r.ok, t: await r.json() }
}

Deno.serve(async (req) => {
  if (req.method === 'OPTIONS') return new Response('ok', { headers: CORS })
  if (req.method !== 'POST') return json({ error: 'Gunakan POST' }, 405)
  if (!CLIENT_ID || !CLIENT_SECRET || ENC.length < 16) {
    return json({ error: 'Secret belum lengkap: GOOGLE_CLIENT_ID, GOOGLE_CLIENT_SECRET, TOKEN_ENC_KEY (min. 16 karakter).' }, 500)
  }
  const jwt = (req.headers.get('Authorization') ?? '').replace(/^Bearer\s+/i, '')
  const { data: u, error: ue } = await admin.auth.getUser(jwt)
  if (ue || !u?.user) return json({ error: 'Belum masuk akun cloud.' }, 401)
  const uid = u.user.id

  // deno-lint-ignore no-explicit-any
  let body: any = {}
  try { body = await req.json() } catch (_) { /* kosong */ }

  try {
    switch (body.action) {
      case 'list': {
        const { data, error } = await admin.from('google_accounts').select('email').eq('user_id', uid).order('email')
        if (error) throw error
        return json({ accounts: data })
      }
      case 'exchange': {
        const code = String(body.code ?? '')
        if (!code) return json({ error: 'code kosong' }, 400)
        const redirectUri = String(body.redirect_uri ?? 'postmessage') || 'postmessage'
        const { ok, t } = await googleToken({ code, redirect_uri: redirectUri, grant_type: 'authorization_code' })
        if (!ok) return json({ error: 'Google: ' + (t.error_description || t.error) }, 400)
        const ui = await (await fetch('https://www.googleapis.com/oauth2/v2/userinfo', {
          headers: { Authorization: 'Bearer ' + t.access_token },
        })).json()
        const email = String(ui.email ?? '').toLowerCase()
        if (!email) return json({ error: 'Email Google tidak terbaca' }, 400)
        if (t.refresh_token) {
          const { error } = await admin.from('google_accounts').upsert(
            { user_id: uid, email, refresh_token: await seal(t.refresh_token), updated_at: new Date().toISOString() },
            { onConflict: 'user_id,email' },
          )
          if (error) throw error
        } else {
          const { data: ex } = await admin.from('google_accounts').select('id').eq('user_id', uid).eq('email', email).maybeSingle()
          if (!ex) return json({ error: 'no_refresh_token' }, 400)
        }
        return json({ email, access_token: t.access_token, expires_in: t.expires_in })
      }
      case 'token': {
        const email = String(body.email ?? '').toLowerCase()
        const { data, error } = await admin.from('google_accounts').select('refresh_token').eq('user_id', uid).eq('email', email).maybeSingle()
        if (error) throw error
        if (!data) return json({ error: 'Akun tidak ada di cloud' }, 404)
        const { ok, t } = await googleToken({ refresh_token: await unseal(data.refresh_token), grant_type: 'refresh_token' })
        if (!ok) {
          if (t.error === 'invalid_grant') return json({ error: 'reauth' }, 401)
          return json({ error: 'Google: ' + (t.error_description || t.error) }, 400)
        }
        return json({ email, access_token: t.access_token, expires_in: t.expires_in })
      }
      case 'remove': {
        const email = String(body.email ?? '').toLowerCase()
        const { data } = await admin.from('google_accounts').select('refresh_token').eq('user_id', uid).eq('email', email).maybeSingle()
        if (data) {
          try {
            await fetch('https://oauth2.googleapis.com/revoke?token=' + encodeURIComponent(await unseal(data.refresh_token)), { method: 'POST' })
          } catch (_) { /* abaikan */ }
        }
        const { error } = await admin.from('google_accounts').delete().eq('user_id', uid).eq('email', email)
        if (error) throw error
        return json({ ok: true })
      }
      default:
        return json({ error: 'Aksi tidak dikenal' }, 400)
    }
  } catch (e) {
    return json({ error: String((e as Error).message ?? e) }, 500)
  }
})
