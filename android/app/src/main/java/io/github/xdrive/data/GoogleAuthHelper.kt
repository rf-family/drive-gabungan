package io.github.xdrive.data

import android.content.Context
import android.content.Intent
import android.net.Uri
import androidx.browser.customtabs.CustomTabsIntent
import io.github.xdrive.BuildConfig
import java.security.SecureRandom

/**
 * Launches Google OAuth 2.0 in Chrome Custom Tabs (because Google blocks WebView OAuth).
 * Supports two modes:
 * - Web redirect handoff (default): uses https://rf-family.github.io/drive-gabungan/oauth-callback.html
 *   which automatically bounces back into the app via io.github.xdrive://oauth.
 *   Works with the existing Web Application OAuth Client ID once that redirect URI is added.
 * - Custom scheme redirect: io.github.xdrive://oauth (for Android/Desktop OAuth client types).
 */
object GoogleAuthHelper {

    @Volatile
    var lastState: String = ""

    @Volatile
    var lastRedirectUri: String = ""

    @Volatile
    var lastModeCode: Boolean = false

    private fun randomState(): String {
        val bytes = ByteArray(16)
        SecureRandom().nextBytes(bytes)
        return bytes.joinToString("") { "%02x".format(it) }
    }

    fun launchOAuth(
        context: Context,
        clientId: String,
        useCodeFlow: Boolean,
        useCustomScheme: Boolean,
        loginHint: String? = null
    ) {
        val redirectUri = if (useCustomScheme) {
            BuildConfig.OAUTH_REDIRECT_SCHEME
        } else {
            BuildConfig.OAUTH_REDIRECT_WEB
        }
        val state = randomState()
        lastState = state
        lastRedirectUri = redirectUri
        lastModeCode = useCodeFlow

        val builder = Uri.parse("https://accounts.google.com/o/oauth2/v2/auth").buildUpon()
            .appendQueryParameter("client_id", clientId)
            .appendQueryParameter("redirect_uri", redirectUri)
            .appendQueryParameter("scope", BuildConfig.GOOGLE_SCOPE)
            .appendQueryParameter("state", state)
            .appendQueryParameter("include_granted_scopes", "true")

        if (useCodeFlow) {
            builder
                .appendQueryParameter("response_type", "code")
                .appendQueryParameter("access_type", "offline")
                .appendQueryParameter("prompt", "consent select_account")
        } else {
            builder
                .appendQueryParameter("response_type", "token")
                .appendQueryParameter("prompt", if (loginHint.isNullOrBlank()) "select_account" else "")
        }
        if (!loginHint.isNullOrBlank()) {
            builder.appendQueryParameter("login_hint", loginHint)
        }

        val url = builder.build()
        try {
            CustomTabsIntent.Builder()
                .setShowTitle(true)
                .build()
                .launchUrl(context, url)
        } catch (_: Exception) {
            val intent = Intent(Intent.ACTION_VIEW, url).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            context.startActivity(intent)
        }
    }

    sealed class OAuthResult {
        data class AccessToken(val token: String, val expiresIn: Long) : OAuthResult()
        data class AuthCode(val code: String, val redirectUri: String) : OAuthResult()
        data class Error(val message: String) : OAuthResult()
    }

    fun parseCallback(uri: Uri): OAuthResult? {
        if (uri.scheme != "io.github.xdrive" || uri.host != "oauth") return null

        // Parameters can arrive in query (?code=...) or fragment (#access_token=...)
        val params = mutableMapOf<String, String>()
        uri.queryParameterNames.forEach { k ->
            uri.getQueryParameter(k)?.let { params[k] = it }
        }
        val frag = uri.fragment
        if (!frag.isNullOrBlank()) {
            frag.split("&").forEach { pair ->
                val idx = pair.indexOf('=')
                if (idx > 0) {
                    val k = Uri.decode(pair.substring(0, idx))
                    val v = Uri.decode(pair.substring(idx + 1))
                    params[k] = v
                }
            }
        }

        val err = params["error"]
        if (!err.isNullOrBlank()) {
            return OAuthResult.Error(params["error_description"] ?: err)
        }

        val state = params["state"]
        if (lastState.isNotBlank() && !state.isNullOrBlank() && state != lastState) {
            return OAuthResult.Error("State OAuth tidak cocok. Silakan coba lagi.")
        }

        val code = params["code"]
        if (!code.isNullOrBlank()) {
            val redir = params["redirect_uri"]?.ifBlank { lastRedirectUri } ?: lastRedirectUri
            return OAuthResult.AuthCode(code, redir)
        }

        val accessToken = params["access_token"]
        if (!accessToken.isNullOrBlank()) {
            val exp = params["expires_in"]?.toLongOrNull() ?: 3600L
            return OAuthResult.AccessToken(accessToken, exp)
        }

        return OAuthResult.Error("Respons OAuth tidak berisi token atau kode.")
    }
}
