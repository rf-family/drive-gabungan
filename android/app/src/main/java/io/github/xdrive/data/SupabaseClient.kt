package io.github.xdrive.data

import android.util.Base64
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody
import org.json.JSONArray
import org.json.JSONObject

class SupabaseClient(
    private val prefs: PreferencesStore,
    private val http: OkHttpClient
) {
    private val jsonType = "application/json; charset=utf-8".toMediaType()

    private fun requireConfig(): Pair<String, String> {
        val url = prefs.supabaseUrl
        val key = prefs.supabaseKey
        if (url.isBlank() || key.isBlank()) {
            throw IllegalStateException("Isi Supabase URL dan Publishable key di Pengaturan dulu.")
        }
        return url to key
    }

    suspend fun request(
        path: String,
        method: String = "POST",
        token: String? = null,
        body: String? = null,
        extraHeaders: Map<String, String> = emptyMap()
    ): String = withContext(Dispatchers.IO) {
        val (base, key) = requireConfig()
        val reqBuilder = Request.Builder()
            .url(base + path)
            .header("apikey", key)
            .header("Content-Type", "application/json")
        if (!token.isNullOrBlank()) {
            reqBuilder.header("Authorization", "Bearer $token")
        }
        extraHeaders.forEach { (k, v) -> reqBuilder.header(k, v) }
        val reqBody = if (method == "GET" || method == "HEAD") {
            null
        } else {
            (body ?: "{}").toRequestBody(jsonType)
        }
        reqBuilder.method(method, reqBody)

        http.newCall(reqBuilder.build()).execute().use { res ->
            val raw = res.body?.string().orEmpty()
            if (!res.isSuccessful) {
                val msg = try {
                    val j = JSONObject(raw)
                    j.optString("error")
                        .ifBlank { j.optString("msg") }
                        .ifBlank { j.optString("error_description") }
                        .ifBlank { j.optString("message") }
                        .ifBlank { "HTTP ${res.code}" }
                } catch (_: Exception) {
                    "HTTP ${res.code}"
                }
                throw IllegalStateException(msg)
            }
            raw
        }
    }

    private fun parseSession(raw: String, fallbackEmail: String): CloudSession? {
        val j = JSONObject(raw)
        val at = j.optString("access_token")
        if (at.isBlank()) return null
        val rt = j.optString("refresh_token")
        val expiresIn = j.optLong("expires_in", 3600L)
        val email = j.optJSONObject("user")?.optString("email")?.ifBlank { fallbackEmail } ?: fallbackEmail
        return CloudSession(
            accessToken = at,
            refreshToken = rt,
            exp = System.currentTimeMillis() + (expiresIn - 60L) * 1000L,
            email = email
        )
    }

    suspend fun signIn(email: String, password: String): CloudSession {
        val body = JSONObject().put("email", email).put("password", password).toString()
        val raw = request("/auth/v1/token?grant_type=password", body = body)
        return parseSession(raw, email) ?: throw IllegalStateException("Token tidak diterima dari Supabase.")
    }

    suspend fun signUp(email: String, password: String): CloudSession? {
        val body = JSONObject().put("email", email).put("password", password).toString()
        val raw = request("/auth/v1/signup", body = body)
        return parseSession(raw, email)
    }

    suspend fun refreshSession(session: CloudSession): CloudSession {
        val body = JSONObject().put("refresh_token", session.refreshToken).toString()
        val raw = request("/auth/v1/token?grant_type=refresh_token", body = body)
        return parseSession(raw, session.email)
            ?: throw IllegalStateException("Gagal memperbarui sesi cloud.")
    }

    suspend fun logout(accessToken: String) {
        try {
            request("/auth/v1/logout", token = accessToken)
        } catch (_: Exception) {
        }
    }

    suspend fun googleAuthFn(
        token: String,
        action: String,
        params: JSONObject = JSONObject()
    ): JSONObject {
        params.put("action", action)
        val raw = request("/functions/v1/google-auth", token = token, body = params.toString())
        return JSONObject(raw)
    }

    suspend fun listCloudAccounts(token: String): List<String> {
        val j = googleAuthFn(token, "list")
        val arr = j.optJSONArray("accounts") ?: return emptyList()
        val out = mutableListOf<String>()
        for (i in 0 until arr.length()) {
            val em = arr.optJSONObject(i)?.optString("email").orEmpty()
            if (em.isNotBlank()) out.add(em)
        }
        return out.sorted()
    }

    data class CloudTokenResult(val email: String, val accessToken: String, val expiresIn: Long)

    suspend fun exchangeCode(token: String, code: String, redirectUri: String?): CloudTokenResult {
        val p = JSONObject().put("code", code)
        if (!redirectUri.isNullOrBlank()) p.put("redirect_uri", redirectUri)
        val j = googleAuthFn(token, "exchange", p)
        return CloudTokenResult(
            email = j.getString("email"),
            accessToken = j.getString("access_token"),
            expiresIn = j.optLong("expires_in", 3600L)
        )
    }

    suspend fun getAccountToken(token: String, email: String): CloudTokenResult {
        val j = googleAuthFn(token, "token", JSONObject().put("email", email))
        return CloudTokenResult(
            email = j.getString("email"),
            accessToken = j.getString("access_token"),
            expiresIn = j.optLong("expires_in", 3600L)
        )
    }

    suspend fun removeCloudAccount(token: String, email: String) {
        googleAuthFn(token, "remove", JSONObject().put("email", email))
    }

    suspend fun fetchUserSync(token: String, uid: String): JSONObject? {
        val raw = request(
            path = "/rest/v1/user_sync?select=data&user_id=eq.$uid",
            method = "GET",
            token = token
        )
        val arr = JSONArray(raw)
        if (arr.length() == 0) return null
        return arr.optJSONObject(0)?.optJSONObject("data")
    }

    suspend fun pushUserSync(token: String, uid: String, payload: JSONObject) {
        val row = JSONObject()
            .put("user_id", uid)
            .put("data", payload)
            .put("updated_at", java.time.Instant.now().toString())
        val arr = JSONArray().put(row)
        request(
            path = "/rest/v1/user_sync",
            method = "POST",
            token = token,
            body = arr.toString(),
            extraHeaders = mapOf("Prefer" to "resolution=merge-duplicates,return=minimal")
        )
    }

    companion object {
        fun isForbiddenKey(key: String): Boolean =
            key.startsWith("sb_secret_") || key.contains("service_role", ignoreCase = true)

        fun jwtSub(jwt: String): String {
            return try {
                val parts = jwt.split(".")
                if (parts.size < 2) return ""
                val payload = parts[1].replace('-', '+').replace('_', '/')
                val padded = payload.padEnd((payload.length + 3) / 4 * 4, '=')
                val json = JSONObject(String(Base64.decode(padded, Base64.DEFAULT), Charsets.UTF_8))
                json.optString("sub")
            } catch (_: Exception) {
                ""
            }
        }
    }
}
