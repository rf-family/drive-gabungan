package io.github.xdrive.data

import android.content.Context
import org.json.JSONObject

class PreferencesStore(context: Context) {

    private val prefs = context.getSharedPreferences("dg_prefs", Context.MODE_PRIVATE)

    var clientId: String
        get() = prefs.getString("cid", "") ?: ""
        set(v) = prefs.edit().putString("cid", v.trim()).apply()

    var supabaseUrl: String
        get() = (prefs.getString("sb_url", "") ?: "").trimEnd('/')
        set(v) = prefs.edit().putString("sb_url", v.trim().trimEnd('/')).apply()

    var supabaseKey: String
        get() = prefs.getString("sb_key", "") ?: ""
        set(v) = prefs.edit().putString("sb_key", v.trim()).apply()

    var useCustomSchemeRedirect: Boolean
        get() = prefs.getBoolean("oauth_custom_scheme", false)
        set(v) = prefs.edit().putBoolean("oauth_custom_scheme", v).apply()

    var viewMode: ViewMode
        get() = ViewMode.fromKey(prefs.getString("view", "grid") ?: "grid")
        set(v) = prefs.edit().putString("view", v.key).apply()

    var downloadEnabled: Boolean
        get() = prefs.getBoolean("dl_on", true)
        set(v) = prefs.edit().putBoolean("dl_on", v).apply()

    var cacheLimitBytes: Long
        get() = prefs.getLong("mc_bytes", 1073741824L) // 1 GB default
        set(v) = prefs.edit().putLong("mc_bytes", v).apply()

    var clearCacheOnLock: Boolean
        get() = prefs.getBoolean("mc_clear_lock", false)
        set(v) = prefs.edit().putBoolean("mc_clear_lock", v).apply()

    var autoLockMs: Long
        get() = prefs.getLong("lock_ms", 60_000L)
        set(v) = prefs.edit().putLong("lock_ms", v).apply()

    var hideEmail: Boolean
        get() = prefs.getBoolean("hide_email", true)
        set(v) = prefs.edit().putBoolean("hide_email", v).apply()

    var flagSecure: Boolean
        get() = prefs.getBoolean("flag_secure", true)
        set(v) = prefs.edit().putBoolean("flag_secure", v).apply()

    var pipFollowOrientation: Boolean
        get() = prefs.getBoolean("pip_follow", true)
        set(v) = prefs.edit().putBoolean("pip_follow", v).apply()

    var playbackSpeed: Float
        get() = prefs.getFloat("speed", 1f)
        set(v) = prefs.edit().putFloat("speed", v).apply()

    var autoNext: Boolean
        get() = prefs.getBoolean("auto_next", false)
        set(v) = prefs.edit().putBoolean("auto_next", v).apply()

    var resumePlayback: Boolean
        get() = prefs.getBoolean("resume_on", true)
        set(v) = prefs.edit().putBoolean("resume_on", v).apply()

    var autoSubtitle: Boolean
        get() = prefs.getBoolean("auto_sub", true)
        set(v) = prefs.edit().putBoolean("auto_sub", v).apply()

    var subtitleScale: Float
        get() = prefs.getFloat("sub_scale", 1f).coerceIn(0.6f, 2f)
        set(v) = prefs.edit().putFloat("sub_scale", v.coerceIn(0.6f, 2f)).apply()

    var updateCheckEnabled: Boolean
        get() = prefs.getBoolean("upd_chk", true)
        set(v) = prefs.edit().putBoolean("upd_chk", v).apply()

    var lastUpdateCheckMs: Long
        get() = prefs.getLong("upd_last_ms", 0L)
        set(v) = prefs.edit().putLong("upd_last_ms", v).apply()

    var dismissedUpdateBuild: Int
        get() = prefs.getInt("upd_dismiss", 0)
        set(v) = prefs.edit().putInt("upd_dismiss", v).apply()

    var settingsUpdatedAt: Long
        get() = prefs.getLong("set_u", 0L)
        set(v) = prefs.edit().putLong("set_u", v).apply()

    fun getTabSort(tab: AppTab): TabSort {
        val defaultKey = if (tab == AppTab.FILES) SortKey.NAME else SortKey.MOD
        val defaultDesc = defaultKey.defaultDesc
        val k = SortKey.fromKey(prefs.getString("st_${tab.key}_k", defaultKey.key) ?: defaultKey.key)
        val d = prefs.getBoolean("st_${tab.key}_d", defaultDesc)
        return TabSort(k, d)
    }

    fun setTabSort(tab: AppTab, sort: TabSort) {
        prefs.edit()
            .putString("st_${tab.key}_k", sort.key.key)
            .putBoolean("st_${tab.key}_d", sort.desc)
            .apply()
    }

    fun hasSupabaseConfig(): Boolean = supabaseUrl.isNotBlank() && supabaseKey.isNotBlank()

    fun packSyncSettings(): JSONObject = JSONObject().apply {
        put("view", viewMode.key)
        put("sp", playbackSpeed.toDouble())
        put("an", autoNext)
        put("rs", resumePlayback)
        put("as", autoSubtitle)
        put("ss", subtitleScale.toDouble())
        put("u", settingsUpdatedAt)
        val st = JSONObject()
        for (tab in AppTab.entries) {
            val s = getTabSort(tab)
            st.put(tab.key, JSONObject().put("k", s.key.key).put("d", if (s.desc) "desc" else "asc"))
        }
        put("ST", st)
    }

    fun applySyncSettings(st: JSONObject) {
        val u = st.optLong("u", 0L)
        if (u <= settingsUpdatedAt) return
        if (st.has("view")) viewMode = ViewMode.fromKey(st.optString("view"))
        val sp = st.optDouble("sp", 1.0).toFloat()
        if (sp in listOf(0.5f, 0.75f, 1f, 1.25f, 1.5f, 2f)) playbackSpeed = sp
        if (st.has("an")) autoNext = st.optBoolean("an")
        if (st.has("rs")) resumePlayback = st.optBoolean("rs", true)
        if (st.has("as")) autoSubtitle = st.optBoolean("as", true)
        val ss = st.optDouble("ss", 1.0).toFloat()
        if (ss in 0.6f..2f) subtitleScale = ss
        val stObj = st.optJSONObject("ST")
        if (stObj != null) {
            for (tab in AppTab.entries) {
                val x = stObj.optJSONObject(tab.key) ?: continue
                setTabSort(tab, TabSort(SortKey.fromKey(x.optString("k")), x.optString("d") == "desc"))
            }
        }
        settingsUpdatedAt = u
    }

    fun clearRuntimePrefsOnReset() {
        val cid = clientId
        val sbUrl = supabaseUrl
        val sbKey = supabaseKey
        prefs.edit().clear()
            .putString("cid", cid)
            .putString("sb_url", sbUrl)
            .putString("sb_key", sbKey)
            .apply()
    }
}
