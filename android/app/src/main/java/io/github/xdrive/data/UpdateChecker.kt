package io.github.xdrive.data

import io.github.xdrive.BuildConfig
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import okhttp3.OkHttpClient
import okhttp3.Request
import org.json.JSONObject

class UpdateChecker(
    private val prefs: PreferencesStore,
    private val http: OkHttpClient
) {
    suspend fun check(manual: Boolean): UpdateInfo? = withContext(Dispatchers.IO) {
        if (!manual) {
            if (!prefs.updateCheckEnabled) return@withContext null
            val now = System.currentTimeMillis()
            if (now - prefs.lastUpdateCheckMs < 6L * 3600L * 1000L) return@withContext null
        }
        val req = Request.Builder()
            .url(BuildConfig.REL_API)
            .header("Accept", "application/vnd.github+json")
            .build()
        http.newCall(req).execute().use { res ->
            if (!res.isSuccessful) throw IllegalStateException("HTTP ${res.code}")
            val j = JSONObject(res.body?.string().orEmpty())
            val tag = j.optString("tag_name")
            val match = Regex("^build-(\\d+)$").find(tag)
            val latest = match?.groupValues?.get(1)?.toIntOrNull() ?: 0
            val assets = j.optJSONArray("assets")
            var dlUrl = j.optString("html_url")
            if (assets != null) {
                for (i in 0 until assets.length()) {
                    val a = assets.optJSONObject(i) ?: continue
                    if (a.optString("name").endsWith(".apk", ignoreCase = true)) {
                        dlUrl = a.optString("browser_download_url", dlUrl)
                        break
                    }
                }
            }
            prefs.lastUpdateCheckMs = System.currentTimeMillis()
            val installed = BuildConfig.BUILD_NUMBER
            UpdateInfo(
                installedBuild = installed,
                latestBuild = latest,
                tagName = tag,
                downloadUrl = dlUrl,
                hasUpdate = latest > installed && latest > 0
            )
        }
    }
}
