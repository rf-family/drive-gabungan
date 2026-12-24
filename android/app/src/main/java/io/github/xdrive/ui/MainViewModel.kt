package io.github.xdrive.ui

import android.app.Application
import android.content.Context
import android.content.Intent
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import io.github.xdrive.XDriveApp
import io.github.xdrive.data.*
import io.github.xdrive.player.PlayerActivity
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import org.json.JSONArray
import org.json.JSONObject
import javax.crypto.SecretKey

enum class ActiveSheet {
    NONE, ACCOUNTS, CLOUD, SETTINGS, PASSWORD, STORAGE
}

data class MainUiState(
    val unlocked: Boolean = false,
    val hasVault: Boolean = false,
    val bioEnabled: Boolean = false,
    val lockError: String = "",
    val lockBusy: Boolean = false,
    val showCurtain: Boolean = false,

    val accounts: List<DriveAccount> = emptyList(),
    val selectedAccount: String = "",
    val tab: AppTab = AppTab.FILES,
    val path: List<Breadcrumb> = emptyList(),
    val searchQuery: String = "",
    val filter: FileFilter = FileFilter.ALL,
    val viewMode: ViewMode = ViewMode.GRID,
    val sortKey: SortKey = SortKey.NAME,
    val sortDesc: Boolean = false,

    val files: List<DriveFile> = emptyList(),
    val loading: Boolean = false,
    val statusText: String = "",
    val hasMore: Boolean = false,

    val history: List<HistoryEntry> = emptyList(),
    val favorites: Map<String, FavoriteEntry> = emptyMap(),
    val pins: Map<String, PinnedFile> = emptyMap(),
    val activePinId: String? = null,
    val activePinProgress: Float = 0f,
    val pinQueueSize: Int = 0,

    val multiSelect: Boolean = false,
    val selectedKeys: Set<String> = emptySet(),

    val activeSheet: ActiveSheet = ActiveSheet.NONE,
    val pendingFileForPassword: DriveFile? = null,
    val filePasswordError: String = "",

    // Settings mirrors
    val clientId: String = "",
    val supabaseUrl: String = "",
    val supabaseKey: String = "",
    val useCustomSchemeRedirect: Boolean = false,
    val downloadEnabled: Boolean = true,
    val cacheLimitBytes: Long = 1073741824L,
    val cacheUsedBytes: Long = 0L,
    val pinsUsedBytes: Long = 0L,
    val clearCacheOnLock: Boolean = false,
    val autoLockMs: Long = 60_000L,
    val hideEmail: Boolean = true,
    val flagSecure: Boolean = true,
    val pipFollowOrientation: Boolean = true,
    val updateCheckEnabled: Boolean = true,
    val settingsMsg: String = "",
    val passwordMsg: String = "",
    val bioMsg: String = "",

    // Cloud account
    val cloudEmail: String? = null,
    val cloudMsg: String = "",
    val cloudBusy: Boolean = false,

    // Storage scanner
    val storScanning: Boolean = false,
    val storProgress: String = "",
    val storMinSize: Long = 50L * 1024L * 1024L,
    val storLargest: List<DriveFile> = emptyList(),
    val storDuplicates: List<DuplicateGroup> = emptyList(),

    // Updates
    val updateInfo: UpdateInfo? = null,
    val updateBannerVisible: Boolean = false,
    val updateStatusText: String = "",

    // Toast / snackbar
    val toast: String? = null
)

class MainViewModel(application: Application) : AndroidViewModel(application) {
    private val app = application as XDriveApp
    private val vault = app.vault
    private val prefs = app.prefs
    private val driveApi = app.driveApi
    private val supabase = app.supabase
    private val cacheManager = app.cacheManager
    private val updateChecker = app.updateChecker

    private val _state = MutableStateFlow(
        MainUiState(
            hasVault = vault.hasAppVault(),
            bioEnabled = vault.isBiometricEnabled(),
            clientId = prefs.clientId,
            supabaseUrl = prefs.supabaseUrl,
            supabaseKey = prefs.supabaseKey,
            useCustomSchemeRedirect = prefs.useCustomSchemeRedirect,
            viewMode = prefs.viewMode,
            downloadEnabled = prefs.downloadEnabled,
            cacheLimitBytes = prefs.cacheLimitBytes,
            clearCacheOnLock = prefs.clearCacheOnLock,
            autoLockMs = prefs.autoLockMs,
            hideEmail = prefs.hideEmail,
            flagSecure = prefs.flagSecure,
            pipFollowOrientation = prefs.pipFollowOrientation,
            updateCheckEnabled = prefs.updateCheckEnabled
        )
    )
    val state: StateFlow<MainUiState> = _state.asStateFlow()

    private var vaultKey: SecretKey? = null
    private var cloudSession: CloudSession? = null
    private val cloudEmails = mutableSetOf<String>()
    private val positions = mutableMapOf<String, PositionEntry>()
    private val nextPageTokens = mutableMapOf<String, String>()
    private var filePasswordOkUntil = 0L
    private var noLockUntil = 0L
    private var hiddenAt = 0L
    private var loadJob: Job? = null
    private var searchJob: Job? = null
    private var syncJob: Job? = null
    private var scanJob: Job? = null
    private var pinJob: Job? = null
    private val pinQueue = ArrayDeque<DriveFile>()
    private var pendingPlaylist: List<DriveFile> = emptyList()
    private var playerActive = false
    private var skipAutoBio = false

    val shouldSkipAutoBio: Boolean get() = skipAutoBio

    init {
        applyTabSort(AppTab.FILES)
    }

    fun consumeSkipAutoBio() {
        skipAutoBio = false
    }

    fun clearToast() {
        _state.update { it.copy(toast = null) }
    }

    private fun toast(msg: String) {
        _state.update { it.copy(toast = msg) }
    }

    fun graceLock(ms: Long) {
        noLockUntil = System.currentTimeMillis() + ms
    }

    // ---- Lock / Unlock ----

    fun setupPassword(pw1: String, pw2: String, separateFilePw: Boolean, filePw: String) {
        if (pw1.length < 4) {
            _state.update { it.copy(lockError = "Sandi minimal 4 karakter.") }
            return
        }
        if (pw1 != pw2) {
            _state.update { it.copy(lockError = "Ulangi sandi tidak sama.") }
            return
        }
        val fp = if (separateFilePw) filePw else pw1
        if (separateFilePw && fp.length < 4) {
            _state.update { it.copy(lockError = "Sandi file minimal 4 karakter.") }
            return
        }
        _state.update { it.copy(lockBusy = true, lockError = "") }
        viewModelScope.launch {
            try {
                val key = withContext(Dispatchers.Default) {
                    val k = vault.createVault(pw1, CryptoVault.APP_VAULT)
                    vault.createVault(fp, CryptoVault.FILE_VAULT)
                    vault.remove(CryptoVault.KEY_ACCOUNTS)
                    vault.setFailCount(0)
                    k
                }
                vaultKey = key
                enterApp()
            } catch (e: Exception) {
                _state.update { it.copy(lockError = "Gagal: ${e.message}") }
            } finally {
                _state.update { it.copy(lockBusy = false) }
            }
        }
    }

    fun unlockWithPassword(password: String) {
        _state.update { it.copy(lockBusy = true, lockError = "") }
        viewModelScope.launch {
            try {
                val fails = vault.getFailCount()
                if (fails > 0) delay((fails.coerceAtMost(6)) * 1000L)
                val key = withContext(Dispatchers.Default) {
                    vault.tryKey(password, CryptoVault.APP_VAULT)
                }
                if (key == null) {
                    vault.setFailCount(fails + 1)
                    _state.update { it.copy(lockError = "Sandi salah.") }
                    return@launch
                }
                vault.setFailCount(0)
                vaultKey = key
                enterApp()
            } catch (e: Exception) {
                _state.update { it.copy(lockError = "Gagal: ${e.message}") }
            } finally {
                _state.update { it.copy(lockBusy = false) }
            }
        }
    }

    fun onBiometricSuccess() {
        viewModelScope.launch {
            val key = withContext(Dispatchers.Default) { vault.unlockWithBiometric() }
            if (key == null) {
                _state.update {
                    it.copy(lockError = "Data buka cepat hilang. Buka dengan sandi lalu aktifkan ulang.")
                }
                return@launch
            }
            vault.setFailCount(0)
            vaultKey = key
            enterApp()
        }
    }

    fun enableBiometric() {
        val k = vaultKey ?: return
        try {
            vault.saveBiometricKey(k)
            _state.update {
                it.copy(
                    bioEnabled = true,
                    bioMsg = "Aktif. Berikutnya layar kunci menawarkan sidik jari/kunci layar."
                )
            }
        } catch (e: Exception) {
            _state.update { it.copy(bioMsg = "Gagal mengaktifkan: ${e.message}") }
        }
    }

    fun disableBiometric() {
        vault.clearBiometric()
        _state.update {
            it.copy(bioEnabled = false, bioMsg = "Buka cepat dengan sidik jari dimatikan.")
        }
    }

    private suspend fun enterApp() {
        val k = vaultKey ?: return
        val restored = withContext(Dispatchers.IO) { restoreEncryptedData(k) }
        val pinsMap = withContext(Dispatchers.IO) { cacheManager.loadPins() }
        val cacheUsed = withContext(Dispatchers.IO) { cacheManager.tempCacheUsedBytes() }
        val pinsUsed = withContext(Dispatchers.IO) { cacheManager.pinsUsedBytes() }

        _state.update {
            it.copy(
                unlocked = true,
                hasVault = true,
                lockError = "",
                accounts = restored.accounts,
                history = restored.history,
                favorites = restored.favorites,
                pins = pinsMap,
                cacheUsedBytes = cacheUsed,
                pinsUsedBytes = pinsUsed,
                cloudEmail = cloudSession?.email,
                tab = AppTab.FILES,
                path = emptyList(),
                showCurtain = false
            )
        }
        applyTabSort(AppTab.FILES)
        if (cloudSession != null) {
            cloudSync(false)
            syncNow(false)
        } else if (restored.accounts.any { it.isValid }) {
            loadFiles()
        }
        checkForUpdate(false)
    }

    fun lock(manual: Boolean = false) {
        skipAutoBio = manual
        loadJob?.cancel()
        searchJob?.cancel()
        syncJob?.cancel()
        scanJob?.cancel()
        pinJob?.cancel()
        pinQueue.clear()
        if (prefs.clearCacheOnLock) {
            viewModelScope.launch(Dispatchers.IO) { cacheManager.clearTempCache() }
        }
        vaultKey = null
        cloudSession = null
        cloudEmails.clear()
        positions.clear()
        nextPageTokens.clear()
        filePasswordOkUntil = 0L
        app.playbackBridge = null
        _state.update {
            MainUiState(
                unlocked = false,
                hasVault = vault.hasAppVault(),
                bioEnabled = vault.isBiometricEnabled(),
                clientId = prefs.clientId,
                supabaseUrl = prefs.supabaseUrl,
                supabaseKey = prefs.supabaseKey,
                useCustomSchemeRedirect = prefs.useCustomSchemeRedirect,
                viewMode = prefs.viewMode,
                downloadEnabled = prefs.downloadEnabled,
                cacheLimitBytes = prefs.cacheLimitBytes,
                clearCacheOnLock = prefs.clearCacheOnLock,
                autoLockMs = prefs.autoLockMs,
                hideEmail = prefs.hideEmail,
                flagSecure = prefs.flagSecure,
                pipFollowOrientation = prefs.pipFollowOrientation,
                updateCheckEnabled = prefs.updateCheckEnabled
            )
        }
    }

    fun resetAll() {
        loadJob?.cancel()
        searchJob?.cancel()
        syncJob?.cancel()
        scanJob?.cancel()
        pinJob?.cancel()
        pinQueue.clear()
        vault.clearAll()
        prefs.clearRuntimePrefsOnReset()
        viewModelScope.launch(Dispatchers.IO) {
            cacheManager.clearTempCache()
            cacheManager.clearAllPins()
        }
        vaultKey = null
        cloudSession = null
        cloudEmails.clear()
        positions.clear()
        nextPageTokens.clear()
        filePasswordOkUntil = 0L
        app.playbackBridge = null
        _state.update {
            MainUiState(
                unlocked = false,
                hasVault = false,
                bioEnabled = false,
                clientId = prefs.clientId,
                supabaseUrl = prefs.supabaseUrl,
                supabaseKey = prefs.supabaseKey
            )
        }
    }

    fun onAppBackgrounded() {
        hiddenAt = System.currentTimeMillis()
        if (_state.value.unlocked && prefs.flagSecure && !playerActive &&
            System.currentTimeMillis() >= noLockUntil
        ) {
            _state.update { it.copy(showCurtain = true) }
        }
    }

    fun onAppForegrounded() {
        if (!_state.value.unlocked) {
            _state.update { it.copy(showCurtain = false) }
            return
        }
        val now = System.currentTimeMillis()
        if (hiddenAt > 0L && now - hiddenAt >= prefs.autoLockMs) {
            if (now >= noLockUntil && !playerActive) {
                lock(manual = false)
                return
            }
        }
        hiddenAt = 0L
        if (!prefs.flagSecure) {
            _state.update { it.copy(showCurtain = false) }
        }
    }

    fun dismissCurtain() {
        _state.update { it.copy(showCurtain = false) }
    }

    // ---- Persistence ----

    private data class RestoredData(
        val accounts: List<DriveAccount>,
        val history: List<HistoryEntry>,
        val favorites: Map<String, FavoriteEntry>
    )

    private fun restoreEncryptedData(k: SecretKey): RestoredData {
        val accs = mutableListOf<DriveAccount>()
        vault.loadSealed(k, CryptoVault.KEY_ACCOUNTS)?.let { raw ->
            try {
                val arr = JSONArray(raw)
                var maxN = 0
                for (i in 0 until arr.length()) {
                    DriveAccount.fromJson(arr.getJSONObject(i))?.let {
                        accs.add(it)
                        if (it.number > maxN) maxN = it.number
                    }
                }
                for (i in accs.indices) {
                    if (accs[i].number <= 0) {
                        maxN++
                        accs[i] = accs[i].copy(number = maxN)
                    }
                }
            } catch (_: Exception) {
            }
        }

        cloudSession = vault.loadSealed(k, CryptoVault.KEY_CLOUD_SESS)?.let { raw ->
            try {
                CloudSession.fromJson(JSONObject(raw))
            } catch (_: Exception) {
                null
            }
        }

        val hist = mutableListOf<HistoryEntry>()
        vault.loadSealed(k, CryptoVault.KEY_HISTORY)?.let { raw ->
            try {
                val arr = JSONArray(raw)
                for (i in 0 until arr.length()) {
                    HistoryEntry.fromJson(arr.getJSONObject(i))?.let { hist.add(it) }
                }
            } catch (_: Exception) {
            }
        }

        positions.clear()
        vault.loadSealed(k, CryptoVault.KEY_POSITIONS)?.let { raw ->
            try {
                val obj = JSONObject(raw)
                obj.keys().forEach { key ->
                    val arr = obj.optJSONArray(key) ?: return@forEach
                    PositionEntry.fromSyncArray(arr)?.let { positions[key] = it }
                }
            } catch (_: Exception) {
            }
        }

        val favs = mutableMapOf<String, FavoriteEntry>()
        vault.loadSealed(k, CryptoVault.KEY_FAVORITES)?.let { raw ->
            try {
                val obj = JSONObject(raw)
                obj.keys().forEach { key ->
                    val o = obj.optJSONObject(key) ?: return@forEach
                    FavoriteEntry.fromJson(o)?.let { favs[key] = it }
                }
            } catch (_: Exception) {
            }
        }

        return RestoredData(accs, hist, favs)
    }

    private fun persistAccounts() {
        val k = vaultKey ?: return
        val arr = JSONArray()
        _state.value.accounts.forEach { arr.put(it.toJson()) }
        vault.saveSealed(k, CryptoVault.KEY_ACCOUNTS, arr.toString())
    }

    private fun persistCloudSession() {
        val k = vaultKey ?: return
        val s = cloudSession
        if (s == null) vault.remove(CryptoVault.KEY_CLOUD_SESS)
        else vault.saveSealed(k, CryptoVault.KEY_CLOUD_SESS, s.toJson().toString())
    }

    private fun persistHistory() {
        val k = vaultKey ?: return
        val arr = JSONArray()
        _state.value.history.forEach { arr.put(it.toJson()) }
        vault.saveSealed(k, CryptoVault.KEY_HISTORY, arr.toString())
    }

    private fun persistPositions() {
        val k = vaultKey ?: return
        val obj = JSONObject()
        positions.forEach { (key, v) -> obj.put(key, v.toSyncArray()) }
        vault.saveSealed(k, CryptoVault.KEY_POSITIONS, obj.toString())
    }

    private fun persistFavorites() {
        val k = vaultKey ?: return
        val obj = JSONObject()
        _state.value.favorites.forEach { (key, v) -> obj.put(key, v.toJson()) }
        vault.saveSealed(k, CryptoVault.KEY_FAVORITES, obj.toString())
    }

    private fun scheduleSync() {
        if (cloudSession == null || vaultKey == null) return
        syncJob?.cancel()
        syncJob = viewModelScope.launch {
            delay(6_000L)
            syncNow(false)
        }
    }

    // ---- Accounts & OAuth ----

    fun accountLabel(email: String): String {
        val s = _state.value
        if (!s.hideEmail) return email.substringBefore('@')
        val acc = s.accounts.firstOrNull { it.email.equals(email, ignoreCase = true) }
        return if (acc != null) "Akun ${acc.number}" else "Akun lain"
    }

    fun accountColorHex(email: String): Long {
        val idx = _state.value.accounts.indexOfFirst { it.email.equals(email, ignoreCase = true) }
        val safe = if (idx < 0) 0 else idx
        return Formatters.ACCOUNT_COLORS[safe % Formatters.ACCOUNT_COLORS.size]
    }

    fun startAddAccount(context: Context) {
        val cid = prefs.clientId
        if (cid.isBlank()) {
            _state.update {
                it.copy(
                    activeSheet = ActiveSheet.SETTINGS,
                    settingsMsg = "Isi Google OAuth Client ID terlebih dahulu."
                )
            }
            return
        }
        graceLock(120_000L)
        val useCode = cloudSession != null && prefs.hasSupabaseConfig()
        GoogleAuthHelper.launchOAuth(
            context = context,
            clientId = cid,
            useCodeFlow = useCode,
            useCustomScheme = prefs.useCustomSchemeRedirect
        )
    }

    fun reconnectAccount(context: Context, account: DriveAccount) {
        graceLock(120_000L)
        if (cloudEmails.contains(account.email.lowercase()) && cloudSession != null) {
            viewModelScope.launch {
                try {
                    refreshCloudAccount(account.email)
                    loadFiles()
                } catch (_: Exception) {
                    val cid = prefs.clientId
                    if (cid.isNotBlank()) {
                        GoogleAuthHelper.launchOAuth(
                            context = context,
                            clientId = cid,
                            useCodeFlow = true,
                            useCustomScheme = prefs.useCustomSchemeRedirect,
                            loginHint = account.email
                        )
                    }
                }
            }
            return
        }
        val cid = prefs.clientId
        if (cid.isBlank()) {
            _state.update { it.copy(activeSheet = ActiveSheet.SETTINGS) }
            return
        }
        GoogleAuthHelper.launchOAuth(
            context = context,
            clientId = cid,
            useCodeFlow = false,
            useCustomScheme = prefs.useCustomSchemeRedirect,
            loginHint = account.email
        )
    }

    fun handleOAuthResult(result: GoogleAuthHelper.OAuthResult) {
        if (!_state.value.unlocked) return
        when (result) {
            is GoogleAuthHelper.OAuthResult.Error -> toast("Login Google gagal: ${result.message}")
            is GoogleAuthHelper.OAuthResult.AccessToken -> {
                viewModelScope.launch {
                    try {
                        upsertAccount(result.token, result.expiresIn, isCloud = false)
                        toast("Akun Google tersambung.")
                        loadFiles()
                    } catch (e: Exception) {
                        toast("Gagal membaca akun: ${e.message}")
                    }
                }
            }
            is GoogleAuthHelper.OAuthResult.AuthCode -> {
                viewModelScope.launch {
                    try {
                        val jwt = ensureCloudToken()
                        val res = supabase.exchangeCode(jwt, result.code, result.redirectUri)
                        cloudEmails.add(res.email.lowercase())
                        upsertAccount(res.accessToken, res.expiresIn, isCloud = true)
                        toast("Akun Google tersimpan di cloud.")
                        loadFiles()
                    } catch (e: Exception) {
                        val msg = if (e.message == "no_refresh_token") {
                            "Google tidak mengirim refresh token. Cabut akses aplikasi di akun Google lalu coba lagi."
                        } else {
                            "Gagal menyimpan akun ke cloud: ${e.message}"
                        }
                        toast(msg)
                    }
                }
            }
        }
    }

    private suspend fun upsertAccount(token: String, expiresInSec: Long, isCloud: Boolean): String {
        val about = driveApi.getAbout(token)
        val cur = _state.value.accounts.toMutableList()
        val idx = cur.indexOfFirst { it.email.equals(about.email, ignoreCase = true) }
        val nextNum = if (idx >= 0) cur[idx].number else (cur.maxOfOrNull { it.number } ?: 0) + 1
        val updated = DriveAccount(
            email = about.email,
            token = token,
            exp = System.currentTimeMillis() + (expiresInSec - 60L).coerceAtLeast(60L) * 1000L,
            usage = about.usage,
            limit = about.limit,
            number = nextNum,
            isCloud = isCloud || cloudEmails.contains(about.email.lowercase())
        )
        if (idx >= 0) cur[idx] = updated else cur.add(updated)
        _state.update { it.copy(accounts = cur) }
        persistAccounts()
        return about.email
    }

    fun removeAccount(account: DriveAccount) {
        if (cloudEmails.remove(account.email.lowercase()) && cloudSession != null) {
            viewModelScope.launch {
                try {
                    val t = ensureCloudToken()
                    supabase.removeCloudAccount(t, account.email)
                } catch (_: Exception) {
                }
            }
        }
        val sel = if (_state.value.selectedAccount == account.email) "" else _state.value.selectedAccount
        _state.update {
            it.copy(
                accounts = it.accounts.filterNot { a -> a.email == account.email },
                selectedAccount = sel,
                files = it.files.filterNot { f -> f.acc == account.email }
            )
        }
        persistAccounts()
    }

    fun selectAccountFilter(email: String) {
        val next = if (_state.value.selectedAccount == email) "" else email
        _state.update { it.copy(selectedAccount = next, activeSheet = ActiveSheet.NONE) }
        loadFiles()
    }

    // ---- Cloud Account (Supabase) ----

    private suspend fun ensureCloudToken(): String {
        val s = cloudSession ?: throw IllegalStateException("Belum masuk akun cloud.")
        if (s.exp <= System.currentTimeMillis()) {
            val refreshed = supabase.refreshSession(s)
            cloudSession = refreshed
            persistCloudSession()
            return refreshed.accessToken
        }
        return s.accessToken
    }

    fun cloudAuth(email: String, password: String, signUp: Boolean) {
        if (email.isBlank() || password.length < 8) {
            _state.update { it.copy(cloudMsg = "Isi email dan kata sandi (minimal 8 karakter).") }
            return
        }
        _state.update { it.copy(cloudBusy = true, cloudMsg = "") }
        viewModelScope.launch {
            try {
                val sess = if (signUp) supabase.signUp(email.trim(), password)
                else supabase.signIn(email.trim(), password)
                if (sess == null) {
                    _state.update {
                        it.copy(cloudMsg = "Pendaftaran berhasil. Buka email Anda untuk konfirmasi, lalu tekan Masuk.")
                    }
                    return@launch
                }
                cloudSession = sess
                persistCloudSession()
                _state.update { it.copy(cloudEmail = sess.email, cloudMsg = "Berhasil masuk.") }
                cloudSync(true)
                syncNow(false)
            } catch (e: Exception) {
                _state.update { it.copy(cloudMsg = e.message ?: "Gagal masuk akun cloud.") }
            } finally {
                _state.update { it.copy(cloudBusy = false) }
            }
        }
    }

    fun cloudSignOut() {
        viewModelScope.launch {
            val s = cloudSession
            if (s != null) supabase.logout(s.accessToken)
            cloudSession = null
            cloudEmails.clear()
            persistCloudSession()
            _state.update {
                it.copy(
                    cloudEmail = null,
                    cloudMsg = "Anda keluar dari akun cloud. Akun Google di perangkat ini tetap ada sampai dikunci.",
                    accounts = it.accounts.map { a -> a.copy(isCloud = false) }
                )
            }
        }
    }

    private suspend fun refreshCloudAccount(email: String) {
        val jwt = ensureCloudToken()
        val tok = supabase.getAccountToken(jwt, email)
        upsertAccount(tok.accessToken, tok.expiresIn, isCloud = true)
    }

    fun cloudSync(showMsg: Boolean) {
        if (cloudSession == null) return
        _state.update { it.copy(cloudBusy = true) }
        viewModelScope.launch {
            try {
                val jwt = ensureCloudToken()
                val emails = supabase.listCloudAccounts(jwt)
                cloudEmails.clear()
                emails.forEach { cloudEmails.add(it.lowercase()) }
                var ok = 0
                val bad = mutableListOf<String>()
                for ((i, em) in emails.withIndex()) {
                    try {
                        refreshCloudAccount(em)
                        ok++
                    } catch (e: Exception) {
                        val label = if (prefs.hideEmail) "akun cloud ${i + 1}" else em
                        bad.add(if (e.message == "reauth") "$label (perlu login ulang)" else label)
                    }
                }
                if (showMsg) {
                    val msg = if (emails.isEmpty()) {
                        "Belum ada akun Google di cloud. Tekan + Tambah akun Google."
                    } else {
                        "$ok akun Google disinkronkan." + if (bad.isNotEmpty()) " Gagal: ${bad.joinToString(", ")}" else ""
                    }
                    _state.update { it.copy(cloudMsg = msg) }
                }
                loadFiles()
            } catch (e: Exception) {
                if (showMsg) _state.update { it.copy(cloudMsg = "Sinkron gagal: ${e.message}") }
            } finally {
                _state.update { it.copy(cloudBusy = false) }
            }
        }
    }

    private suspend fun ensureValidCloudTokens() {
        val expiring = _state.value.accounts.filter {
            cloudEmails.contains(it.email.lowercase()) && it.exp - System.currentTimeMillis() < 120_000L
        }
        expiring.forEach {
            try {
                refreshCloudAccount(it.email)
            } catch (_: Exception) {
            }
        }
    }

    fun syncNow(showMsg: Boolean) {
        if (cloudSession == null) return
        viewModelScope.launch {
            try {
                val jwt = ensureCloudToken()
                val uid = SupabaseClient.jwtSub(jwt)
                if (uid.isBlank()) throw IllegalStateException("Sesi cloud tidak valid.")
                val remote = supabase.fetchUserSync(jwt, uid)
                if (remote != null) mergeSyncData(remote)
                supabase.pushUserSync(jwt, uid, packSyncData())
                if (showMsg) _state.update { it.copy(cloudMsg = "Riwayat, posisi, dan favorit tersinkron.") }
            } catch (e: Exception) {
                if (showMsg) _state.update { it.copy(cloudMsg = "Sinkron gagal: ${e.message}") }
            }
        }
    }

    private fun packSyncData(): JSONObject {
        val s = _state.value
        val histArr = JSONArray().apply { s.history.forEach { put(it.toJson()) } }
        val posObj = JSONObject().apply { positions.forEach { (k, v) -> put(k, v.toSyncArray()) } }
        val favObj = JSONObject().apply { s.favorites.forEach { (k, v) -> put(k, v.toJson()) } }
        return JSONObject().apply {
            put("v", 1)
            put("hist", histArr)
            put("pos", posObj)
            put("fav", favObj)
            put("set", prefs.packSyncSettings())
        }
    }

    private fun mergeSyncData(remote: JSONObject) {
        val cur = _state.value
        // History
        val hm = mutableMapOf<String, HistoryEntry>()
        remote.optJSONArray("hist")?.let { arr ->
            for (i in 0 until arr.length()) {
                val entry = HistoryEntry.fromJson(arr.getJSONObject(i)) ?: continue
                val key = "${entry.acc}|${entry.id}"
                val prev = hm[key]
                if (prev == null || entry.timestamp > prev.timestamp) hm[key] = entry
            }
        }
        cur.history.forEach { entry ->
            val key = "${entry.acc}|${entry.id}"
            val prev = hm[key]
            if (prev == null || entry.timestamp > prev.timestamp) hm[key] = entry
        }
        val mergedHist = hm.values.sortedByDescending { it.timestamp }.take(30)

        // Positions
        remote.optJSONObject("pos")?.let { rp ->
            rp.keys().forEach { key ->
                val arr = rp.optJSONArray(key) ?: return@forEach
                val r = PositionEntry.fromSyncArray(arr) ?: return@forEach
                val local = positions[key]
                if (local == null || r.updatedAt > local.updatedAt) positions[key] = r
            }
        }
        val now = System.currentTimeMillis()
        positions.entries.removeAll { it.value.deleted && now - it.value.updatedAt > 30L * 86400_000L }

        // Favorites
        val fm = cur.favorites.toMutableMap()
        remote.optJSONObject("fav")?.let { rf ->
            rf.keys().forEach { key ->
                val o = rf.optJSONObject(key) ?: return@forEach
                val r = FavoriteEntry.fromJson(o) ?: return@forEach
                val local = fm[key]
                if (local == null || r.updatedAt > local.updatedAt) fm[key] = r
            }
        }
        fm.entries.removeAll { it.value.deleted && now - it.value.updatedAt > 30L * 86400_000L }

        // Settings
        remote.optJSONObject("set")?.let { prefs.applySyncSettings(it) }

        val sort = prefs.getTabSort(cur.tab)
        _state.update {
            it.copy(
                history = mergedHist,
                favorites = fm,
                viewMode = prefs.viewMode,
                sortKey = sort.key,
                sortDesc = sort.desc
            )
        }
        persistHistory()
        persistPositions()
        persistFavorites()
    }

    // ---- File Browsing ----

    private fun applyTabSort(tab: AppTab) {
        val sort = prefs.getTabSort(tab)
        _state.update { it.copy(sortKey = sort.key, sortDesc = sort.desc) }
    }

    fun selectTab(tab: AppTab) {
        clearMultiSelect()
        val sort = prefs.getTabSort(tab)
        _state.update {
            it.copy(tab = tab, path = emptyList(), sortKey = sort.key, sortDesc = sort.desc)
        }
        loadFiles()
    }

    fun setFilter(filter: FileFilter) {
        _state.update { it.copy(filter = filter) }
        loadFiles()
    }

    fun setSearch(query: String) {
        _state.update { it.copy(searchQuery = query) }
        searchJob?.cancel()
        searchJob = viewModelScope.launch {
            delay(350L)
            loadFiles()
        }
    }

    fun setViewMode(mode: ViewMode) {
        prefs.viewMode = mode
        prefs.settingsUpdatedAt = System.currentTimeMillis()
        _state.update { it.copy(viewMode = mode) }
        scheduleSync()
    }

    fun setSortKey(key: SortKey) {
        val sort = TabSort(key, key.defaultDesc)
        prefs.setTabSort(_state.value.tab, sort)
        prefs.settingsUpdatedAt = System.currentTimeMillis()
        _state.update { it.copy(sortKey = key, sortDesc = sort.desc) }
        scheduleSync()
        loadFiles()
    }

    fun flipSortDir() {
        val s = _state.value
        val sort = TabSort(s.sortKey, !s.sortDesc)
        prefs.setTabSort(s.tab, sort)
        prefs.settingsUpdatedAt = System.currentTimeMillis()
        _state.update { it.copy(sortDesc = sort.desc) }
        scheduleSync()
        loadFiles()
    }

    fun navigateUp(): Boolean {
        val p = _state.value.path
        if (p.isEmpty()) return false
        _state.update { it.copy(path = p.dropLast(1)) }
        loadFiles()
        return true
    }

    fun navigateToBreadcrumb(index: Int) {
        if (index < 0) _state.update { it.copy(path = emptyList()) }
        else _state.update { it.copy(path = it.path.take(index + 1)) }
        loadFiles()
    }

    private fun buildQuery(): String {
        val s = _state.value
        val parts = mutableListOf("trashed=false")
        val qv = s.searchQuery.trim().replace("\\", "\\\\").replace("'", "\\'")
        val searching = qv.isNotEmpty() || s.filter != FileFilter.ALL
        if (qv.isNotEmpty()) parts.add("name contains '$qv'")
        if (s.filter != FileFilter.ALL) {
            val m = s.filter.mime
            parts.add(if (m.endsWith("/")) "mimeType contains '$m'" else "mimeType='$m'")
        }
        when {
            !searching && s.path.isNotEmpty() -> parts.add("'${s.path.last().id}' in parents")
            s.tab == AppTab.FILES -> if (!searching) parts.add("'root' in parents")
            s.tab == AppTab.STAR -> parts.add("starred=true")
            s.tab == AppTab.SHARED -> parts.add("sharedWithMe=true")
            s.tab == AppTab.HOME -> if (!searching) parts.add("mimeType!='application/vnd.google-apps.folder'")
        }
        return parts.joinToString(" and ")
    }

    private fun orderParam(): String {
        val s = _state.value
        val base = s.sortKey.apiField.ifBlank { "modifiedTime" }
        val dir = if (s.sortKey.apiField.isBlank()) " desc" else if (s.sortDesc) " desc" else ""
        return "folder,$base$dir"
    }

    private fun sortFiles(list: List<DriveFile>): List<DriveFile> {
        val s = _state.value
        return list.sortedWith { a, b ->
            if (a.isFolder != b.isFolder) return@sortedWith if (a.isFolder) -1 else 1
            val cmp = when (s.sortKey) {
                SortKey.NAME -> a.name.compareTo(b.name, ignoreCase = true)
                SortKey.MOD -> a.modifiedTime.compareTo(b.modifiedTime)
                SortKey.CRE -> a.createdTime.compareTo(b.createdTime)
                SortKey.SIZE -> a.displaySize.compareTo(b.displaySize)
                SortKey.TYPE -> a.mimeType.compareTo(b.mimeType, ignoreCase = true)
                SortKey.ACC -> a.acc.compareTo(b.acc, ignoreCase = true)
            }
            val r = if (s.sortDesc) -cmp else cmp
            if (r != 0) r else a.name.compareTo(b.name, ignoreCase = true)
        }
    }

    private fun targetAccounts(): List<DriveAccount> {
        val s = _state.value
        var list = s.accounts.filter { it.isValid }
        if (s.selectedAccount.isNotBlank()) {
            list = list.filter { it.email == s.selectedAccount }
        }
        val searching = s.searchQuery.isNotBlank() || s.filter != FileFilter.ALL
        if (s.path.isNotEmpty() && !searching) {
            list = list.filter { it.email == s.path.first().acc }
        }
        return list
    }

    fun loadFiles() {
        loadJob?.cancel()
        loadJob = viewModelScope.launch {
            _state.update { it.copy(loading = true, statusText = "Memuat…") }
            ensureValidCloudTokens()
            val targets = targetAccounts()
            if (targets.isEmpty()) {
                _state.update {
                    it.copy(
                        loading = false,
                        files = emptyList(),
                        hasMore = false,
                        statusText = if (it.accounts.isEmpty()) "Belum ada akun Google. Ketuk ikon 👤 untuk menambahkan."
                        else "Sesi akun kedaluwarsa. Ketuk ikon 👤 untuk menyambung ulang."
                    )
                }
                return@launch
            }
            nextPageTokens.clear()
            val q = buildQuery()
            val order = orderParam()
            val collected = mutableListOf<DriveFile>()
            val errors = mutableListOf<String>()
            targets.forEach { acc ->
                try {
                    val res = driveApi.listFiles(acc, q, order, pageSize = 50)
                    collected.addAll(res.files)
                    if (!res.nextPageToken.isNullOrBlank()) nextPageTokens[acc.email] = res.nextPageToken
                } catch (e: CancellationException) {
                    throw e
                } catch (e: Exception) {
                    errors.add("${accountLabel(acc.email)}: ${e.message}")
                }
            }
            val sorted = sortFiles(collected)
            val status = buildString {
                append("${sorted.size} item")
                if (errors.isNotEmpty()) append(" • Gagal: ${errors.joinToString("; ")}")
            }
            _state.update {
                it.copy(
                    loading = false,
                    files = sorted,
                    hasMore = nextPageTokens.isNotEmpty(),
                    statusText = status
                )
            }
        }
    }

    fun loadMore() {
        if (nextPageTokens.isEmpty() || _state.value.loading) return
        loadJob?.cancel()
        loadJob = viewModelScope.launch {
            _state.update { it.copy(loading = true) }
            val q = buildQuery()
            val order = orderParam()
            val existing = _state.value.files.toMutableList()
            val tokensCopy = nextPageTokens.toMap()
            nextPageTokens.clear()
            tokensCopy.forEach { (email, tok) ->
                val acc = _state.value.accounts.firstOrNull { it.email == email && it.isValid } ?: return@forEach
                try {
                    val res = driveApi.listFiles(acc, q, order, pageSize = 50, pageToken = tok)
                    existing.addAll(res.files)
                    if (!res.nextPageToken.isNullOrBlank()) nextPageTokens[email] = res.nextPageToken
                } catch (e: CancellationException) {
                    throw e
                } catch (_: Exception) {
                }
            }
            val sorted = sortFiles(existing.distinctBy { it.compositeKey })
            _state.update {
                it.copy(
                    loading = false,
                    files = sorted,
                    hasMore = nextPageTokens.isNotEmpty(),
                    statusText = "${sorted.size} item"
                )
            }
        }
    }

    // ---- File Open & Password Gate ----

    fun onFileClicked(context: Context, file: DriveFile, playlist: List<DriveFile>? = null) {
        if (_state.value.multiSelect && !file.isFolder) {
            toggleSelectFile(file)
            return
        }
        if (file.isFolder) {
            _state.update {
                it.copy(
                    path = it.path + Breadcrumb(file.id, file.name, file.acc),
                    searchQuery = ""
                )
            }
            loadFiles()
            return
        }
        val list = (playlist ?: _state.value.files).filter { !it.isFolder }
        pendingPlaylist = list.ifEmpty { listOf(file) }
        if (System.currentTimeMillis() >= filePasswordOkUntil && vault.hasFileVault()) {
            _state.update { it.copy(pendingFileForPassword = file, filePasswordError = "") }
            return
        }
        launchPlayer(context, file)
    }

    fun submitFilePassword(context: Context, password: String) {
        val target = _state.value.pendingFileForPassword ?: return
        viewModelScope.launch {
            val ok = withContext(Dispatchers.Default) {
                vault.tryKey(password, CryptoVault.FILE_VAULT) != null
            }
            if (!ok) {
                _state.update { it.copy(filePasswordError = "Sandi file salah.") }
                return@launch
            }
            filePasswordOkUntil = System.currentTimeMillis() + 300_000L
            _state.update { it.copy(pendingFileForPassword = null, filePasswordError = "") }
            launchPlayer(context, target)
        }
    }

    fun dismissFilePassword() {
        _state.update { it.copy(pendingFileForPassword = null, filePasswordError = "") }
    }

    private fun launchPlayer(context: Context, file: DriveFile) {
        val list = pendingPlaylist.ifEmpty { listOf(file) }
        val startIdx = list.indexOfFirst { it.id == file.id && it.acc == file.acc }.coerceAtLeast(0)
        playerActive = true
        app.playbackBridge = XDriveApp.PlaybackBridge(
            playlist = list,
            startIndex = startIdx,
            tokenProvider = { email ->
                _state.value.accounts.firstOrNull { it.email == email }?.token
            },
            accountLabelProvider = { email -> accountLabel(email) },
            isFavorite = { f -> isFavorite(f) },
            onToggleFavorite = { f -> toggleFavorite(f) },
            getResumePositionMs = { f -> getResumePositionMs(f) },
            onSavePosition = { f, pos, dur -> savePosition(f, pos, dur) },
            onClearPosition = { f -> clearPosition(f) },
            onTogglePin = { f -> togglePin(f) },
            isPinned = { f -> isPinnedComplete(f) },
            onDownload = { f -> downloadSingle(context, f) },
            onFileOpened = { f -> addHistory(f) },
            onRequireFilePassword = { System.currentTimeMillis() >= filePasswordOkUntil && vault.hasFileVault() },
            verifyFilePassword = { pw -> vault.tryKey(pw, CryptoVault.FILE_VAULT) != null },
            onFilePasswordSuccess = { filePasswordOkUntil = System.currentTimeMillis() + 300_000L },
            onGraceLock = { ms -> graceLock(ms) },
            onPlayerClosed = {
                playerActive = false
                refreshCacheStats()
            }
        )
        val intent = Intent(context, PlayerActivity::class.java)
        context.startActivity(intent)
    }

    // ---- History, Positions, Favorites ----

    private fun addHistory(file: DriveFile) {
        val list = _state.value.history.toMutableList()
        list.removeAll { it.id == file.id && it.acc == file.acc }
        list.add(0, HistoryEntry.fromFile(file))
        val trimmed = list.take(30)
        _state.update { it.copy(history = trimmed) }
        persistHistory()
        scheduleSync()
    }

    fun clearHistory() {
        positions.clear()
        _state.update { it.copy(history = emptyList()) }
        persistHistory()
        persistPositions()
        toast("Riwayat dan posisi putar dihapus.")
    }

    fun getResumePositionMs(file: DriveFile): Long {
        val p = positions[file.compositeKey] ?: return 0L
        if (p.deleted || p.positionMs < 5_000L) return 0L
        if (p.durationMs > 0L && p.positionMs > p.durationMs - 15_000L) return 0L
        return p.positionMs
    }

    fun savePosition(file: DriveFile, positionMs: Long, durationMs: Long) {
        if (durationMs <= 0L) return
        if (positionMs < 5_000L || positionMs > durationMs - 15_000L) {
            positions[file.compositeKey] = PositionEntry(0L, durationMs, System.currentTimeMillis(), deleted = true)
        } else {
            positions[file.compositeKey] = PositionEntry(positionMs, durationMs, System.currentTimeMillis(), deleted = false)
        }
        persistPositions()
        scheduleSync()
    }

    fun clearPosition(file: DriveFile) {
        positions[file.compositeKey] = PositionEntry(0L, 0L, System.currentTimeMillis(), deleted = true)
        persistPositions()
        scheduleSync()
    }

    fun isFavorite(file: DriveFile): Boolean {
        val entry = _state.value.favorites[file.compositeKey]
        return entry != null && !entry.deleted
    }

    fun activeFavorites(): List<FavoriteEntry> =
        _state.value.favorites.values.filter { !it.deleted }.sortedByDescending { it.updatedAt }

    fun toggleFavorite(file: DriveFile) {
        val map = _state.value.favorites.toMutableMap()
        val currentlyFav = map[file.compositeKey]?.let { !it.deleted } == true
        map[file.compositeKey] = FavoriteEntry.fromFile(file, deleted = currentlyFav)
        _state.update { it.copy(favorites = map) }
        persistFavorites()
        scheduleSync()
    }

    // ---- Offline Pinning ----

    fun isPinnedComplete(file: DriveFile): Boolean {
        val p = _state.value.pins[file.id]
        return p != null && p.complete && p.acc == file.acc
    }

    fun togglePin(file: DriveFile) {
        if (!file.isMedia) return
        if (isPinnedComplete(file)) {
            cacheManager.removePin(file.id)
            refreshPins()
            toast("Dihapus dari penyimpanan offline.")
            return
        }
        if (_state.value.activePinId == file.id) {
            pinJob?.cancel()
            toast("Penyematan dijeda.")
            return
        }
        if (pinQueue.none { it.id == file.id }) {
            pinQueue.addLast(file)
            _state.update { it.copy(pinQueueSize = pinQueue.size) }
        }
        runPinQueue()
    }

    private fun runPinQueue() {
        if (pinJob?.isActive == true || pinQueue.isEmpty()) return
        val file = pinQueue.removeFirst()
        _state.update { it.copy(pinQueueSize = pinQueue.size) }
        val acc = _state.value.accounts.firstOrNull { it.email == file.acc && it.isValid }
        if (acc == null) {
            toast("${accountLabel(file.acc)} belum tersambung, ${file.name} dilewati.")
            runPinQueue()
            return
        }
        pinJob = viewModelScope.launch {
            _state.update { it.copy(activePinId = file.id, activePinProgress = 0f) }
            try {
                cacheManager.downloadPin(file, acc) { done, total ->
                    val p = if (total > 0L) (done.toFloat() / total).coerceIn(0f, 1f) else 0f
                    _state.update { it.copy(activePinProgress = p) }
                }
                toast("Tersedia offline: ${file.name}")
            } catch (_: CancellationException) {
                cacheManager.updatePartialPin(file.id)
            } catch (e: Exception) {
                cacheManager.updatePartialPin(file.id)
                toast("Gagal menyematkan ${file.name}: ${e.message}")
            } finally {
                _state.update { it.copy(activePinId = null, activePinProgress = 0f) }
                refreshPins()
                pinJob = null
                runPinQueue()
            }
        }
    }

    fun removePinById(id: String) {
        cacheManager.removePin(id)
        refreshPins()
    }

    fun clearAllPins() {
        pinQueue.clear()
        pinJob?.cancel()
        cacheManager.clearAllPins()
        refreshPins()
        toast("Semua file offline dihapus.")
    }

    private fun refreshPins() {
        viewModelScope.launch(Dispatchers.IO) {
            val pinsMap = cacheManager.loadPins()
            val used = cacheManager.pinsUsedBytes()
            _state.update { it.copy(pins = pinsMap, pinsUsedBytes = used) }
        }
    }

    // ---- Downloads & Multi-select ----

    fun downloadSingle(context: Context, file: DriveFile) {
        if (!prefs.downloadEnabled) {
            toast("Unduh dimatikan di Pengaturan.")
            return
        }
        val acc = _state.value.accounts.firstOrNull { it.email == file.acc && it.isValid }
        if (acc == null) {
            toast("Akun belum tersambung.")
            return
        }
        try {
            DownloadHelper.enqueue(context, file, acc)
            toast("Mengunduh ${file.name}… lihat notifikasi unduhan.")
        } catch (e: Exception) {
            toast("Gagal memulai unduhan: ${e.message}")
        }
    }

    fun toggleMultiSelect() {
        _state.update {
            it.copy(multiSelect = !it.multiSelect, selectedKeys = emptySet())
        }
    }

    fun clearMultiSelect() {
        _state.update { it.copy(multiSelect = false, selectedKeys = emptySet()) }
    }

    fun toggleSelectFile(file: DriveFile) {
        if (file.isFolder) return
        val cur = _state.value.selectedKeys.toMutableSet()
        if (!cur.add(file.compositeKey)) cur.remove(file.compositeKey)
        _state.update { it.copy(selectedKeys = cur) }
    }

    fun selectAllVisible() {
        val visible = _state.value.files.filter { !it.isFolder }.map { it.compositeKey }.toSet()
        val allSelected = visible.isNotEmpty() && visible.all { it in _state.value.selectedKeys }
        _state.update { it.copy(selectedKeys = if (allSelected) emptySet() else visible) }
    }

    fun multiDownload(context: Context) {
        val selected = _state.value.files.filter { it.compositeKey in _state.value.selectedKeys && !it.isFolder }
        if (selected.isEmpty()) return toast("Pilih file dulu.")
        selected.forEach { downloadSingle(context, it) }
        clearMultiSelect()
    }

    fun multiPin() {
        val selected = _state.value.files.filter {
            it.compositeKey in _state.value.selectedKeys && it.isMedia && !isPinnedComplete(it)
        }
        if (selected.isEmpty()) return toast("Tidak ada video/audio baru untuk disematkan.")
        selected.forEach { f ->
            if (pinQueue.none { it.id == f.id }) pinQueue.addLast(f)
        }
        toast("${selected.size} file masuk antrean offline.")
        clearMultiSelect()
        runPinQueue()
    }

    fun multiFavorite() {
        val selected = _state.value.files.filter { it.compositeKey in _state.value.selectedKeys && !it.isFolder }
        if (selected.isEmpty()) return toast("Pilih file dulu.")
        val allFav = selected.all { isFavorite(it) }
        val map = _state.value.favorites.toMutableMap()
        selected.forEach { f ->
            map[f.compositeKey] = FavoriteEntry.fromFile(f, deleted = allFav)
        }
        _state.update { it.copy(favorites = map) }
        persistFavorites()
        scheduleSync()
        toast(if (allFav) "Dihapus dari favorit." else "${selected.size} file masuk favorit.")
        clearMultiSelect()
    }

    // ---- Sheets & Settings ----

    fun openSheet(sheet: ActiveSheet) {
        if (sheet == ActiveSheet.SETTINGS) refreshCacheStats()
        _state.update { it.copy(activeSheet = sheet, settingsMsg = "", passwordMsg = "", bioMsg = "") }
    }

    fun closeSheet() {
        _state.update { it.copy(activeSheet = ActiveSheet.NONE) }
    }

    fun refreshCacheStats() {
        viewModelScope.launch(Dispatchers.IO) {
            val temp = cacheManager.tempCacheUsedBytes()
            val pins = cacheManager.pinsUsedBytes()
            _state.update { it.copy(cacheUsedBytes = temp, pinsUsedBytes = pins) }
        }
    }

    fun saveConnectionSettings(cid: String, sbUrl: String, sbKey: String, customScheme: Boolean) {
        val cleanKey = sbKey.trim()
        if (cleanKey.isNotEmpty() && SupabaseClient.isForbiddenKey(cleanKey)) {
            _state.update {
                it.copy(settingsMsg = "Ditolak! Jangan masukkan secret key / service_role di aplikasi.")
            }
            return
        }
        prefs.clientId = cid
        prefs.supabaseUrl = sbUrl
        prefs.supabaseKey = cleanKey
        prefs.useCustomSchemeRedirect = customScheme
        _state.update {
            it.copy(
                clientId = prefs.clientId,
                supabaseUrl = prefs.supabaseUrl,
                supabaseKey = prefs.supabaseKey,
                useCustomSchemeRedirect = prefs.useCustomSchemeRedirect,
                settingsMsg = "Pengaturan disimpan."
            )
        }
    }

    fun setDownloadEnabled(enabled: Boolean) {
        prefs.downloadEnabled = enabled
        _state.update { it.copy(downloadEnabled = enabled) }
    }

    fun setCacheLimit(bytes: Long) {
        prefs.cacheLimitBytes = bytes
        _state.update { it.copy(cacheLimitBytes = bytes) }
        viewModelScope.launch(Dispatchers.IO) {
            cacheManager.releaseCache()
            _state.update { it.copy(cacheUsedBytes = cacheManager.tempCacheUsedBytes()) }
        }
    }

    fun clearTempCache() {
        viewModelScope.launch(Dispatchers.IO) {
            cacheManager.clearTempCache()
            _state.update { it.copy(cacheUsedBytes = 0L) }
            toast("Cache video dibersihkan.")
        }
    }

    fun setClearCacheOnLock(enabled: Boolean) {
        prefs.clearCacheOnLock = enabled
        _state.update { it.copy(clearCacheOnLock = enabled) }
    }

    fun setAutoLockMs(ms: Long) {
        prefs.autoLockMs = ms
        _state.update { it.copy(autoLockMs = ms) }
    }

    fun setHideEmail(hide: Boolean) {
        prefs.hideEmail = hide
        _state.update { it.copy(hideEmail = hide) }
    }

    fun setFlagSecure(enabled: Boolean) {
        prefs.flagSecure = enabled
        _state.update { it.copy(flagSecure = enabled) }
    }

    fun setPipFollowOrientation(enabled: Boolean) {
        prefs.pipFollowOrientation = enabled
        _state.update { it.copy(pipFollowOrientation = enabled) }
    }

    fun setUpdateCheckEnabled(enabled: Boolean) {
        prefs.updateCheckEnabled = enabled
        _state.update { it.copy(updateCheckEnabled = enabled) }
    }

    fun changeAppPassword(oldPw: String, newPw1: String, newPw2: String) {
        if (newPw1.length < 4) return _state.update { it.copy(passwordMsg = "Sandi baru minimal 4 karakter.") }
        if (newPw1 != newPw2) return _state.update { it.copy(passwordMsg = "Ulangi sandi baru tidak sama.") }
        viewModelScope.launch {
            val ok = withContext(Dispatchers.Default) {
                vault.tryKey(oldPw, CryptoVault.APP_VAULT) != null
            }
            if (!ok) return@launch _state.update { it.copy(passwordMsg = "Sandi lama salah.") }
            val newKey = withContext(Dispatchers.Default) {
                val nk = vault.createVault(newPw1, CryptoVault.APP_VAULT)
                nk
            }
            vaultKey = newKey
            persistAccounts()
            persistCloudSession()
            persistHistory()
            persistPositions()
            persistFavorites()
            if (vault.isBiometricEnabled()) vault.saveBiometricKey(newKey)
            _state.update { it.copy(passwordMsg = "Sandi aplikasi berhasil diubah.") }
        }
    }

    fun changeFilePassword(oldPw: String, newPw1: String, newPw2: String) {
        if (newPw1.length < 4) return _state.update { it.copy(passwordMsg = "Sandi file baru minimal 4 karakter.") }
        if (newPw1 != newPw2) return _state.update { it.copy(passwordMsg = "Ulangi sandi file baru tidak sama.") }
        viewModelScope.launch {
            val ok = withContext(Dispatchers.Default) {
                vault.tryKey(oldPw, CryptoVault.FILE_VAULT) != null
            }
            if (!ok) return@launch _state.update { it.copy(passwordMsg = "Sandi file lama salah.") }
            withContext(Dispatchers.Default) {
                vault.createVault(newPw1, CryptoVault.FILE_VAULT)
            }
            filePasswordOkUntil = 0L
            _state.update { it.copy(passwordMsg = "Sandi file berhasil diubah.") }
        }
    }

    // ---- Storage Scanner ----

    fun setStorMinSize(bytes: Long) {
        _state.update { it.copy(storMinSize = bytes) }
    }

    fun startStorageScan() {
        val accs = _state.value.accounts.filter { it.isValid }
        if (accs.isEmpty()) {
            _state.update { it.copy(storProgress = "Belum ada akun Google tersambung.") }
            return
        }
        scanJob?.cancel()
        scanJob = viewModelScope.launch {
            val minSz = _state.value.storMinSize
            val all = mutableListOf<DriveFile>()
            _state.update {
                it.copy(
                    storScanning = true,
                    storProgress = "Memulai pemindaian…",
                    storLargest = emptyList(),
                    storDuplicates = emptyList()
                )
            }
            try {
                for (acc in accs) {
                    var tok: String? = null
                    var pages = 0
                    do {
                        val res = driveApi.listFiles(
                            account = acc,
                            query = "trashed=false and 'me' in owners and mimeType!='application/vnd.google-apps.folder'",
                            orderBy = "quotaBytesUsed desc",
                            pageSize = 100,
                            pageToken = tok
                        )
                        all.addAll(res.files.filter { it.displaySize >= minSz })
                        tok = res.nextPageToken
                        pages++
                        _state.update {
                            it.copy(storProgress = "Memindai ${accountLabel(acc.email)}: ${all.size} file ≥ ${Formatters.bytes(minSz)}…")
                        }
                    } while (!tok.isNullOrBlank() && pages < 20)
                }
                val largest = all.sortedByDescending { it.displaySize }.take(100)
                val dupes = all.filter { it.md5Checksum.isNotBlank() && it.displaySize > 0L }
                    .groupBy { it.md5Checksum }
                    .filter { it.value.size > 1 }
                    .map { (md5, list) -> DuplicateGroup(md5, list.first().displaySize, list) }
                    .sortedByDescending { it.fileSize * (it.files.size - 1) }

                _state.update {
                    it.copy(
                        storScanning = false,
                        storLargest = largest,
                        storDuplicates = dupes,
                        storProgress = "Selesai: ${largest.size} file besar, ${dupes.size} grup duplikat."
                    )
                }
            } catch (_: CancellationException) {
                _state.update { it.copy(storScanning = false, storProgress = "Pemindaian dibatalkan.") }
            } catch (e: Exception) {
                _state.update { it.copy(storScanning = false, storProgress = "Gagal: ${e.message}") }
            }
        }
    }

    fun stopStorageScan() {
        scanJob?.cancel()
    }

    // ---- Updates ----

    fun checkForUpdate(manual: Boolean) {
        viewModelScope.launch {
            try {
                val info = updateChecker.check(manual) ?: return@launch
                val dismissed = prefs.dismissedUpdateBuild == info.latestBuild
                val status = buildString {
                    append(if (info.installedBuild > 0) "Terpasang: build ${info.installedBuild}. " else "Versi lokal (dev). ")
                    append(if (info.latestBuild > 0) "Terbaru: build ${info.latestBuild}." else "Rilis terbaru tidak dikenali.")
                }
                _state.update {
                    it.copy(
                        updateInfo = info,
                        updateStatusText = status,
                        updateBannerVisible = info.hasUpdate && (manual || !dismissed)
                    )
                }
            } catch (e: Exception) {
                if (manual) _state.update { it.copy(updateStatusText = "Gagal memeriksa: ${e.message}") }
            }
        }
    }

    fun dismissUpdateBanner() {
        _state.value.updateInfo?.let { prefs.dismissedUpdateBuild = it.latestBuild }
        _state.update { it.copy(updateBannerVisible = false) }
    }
}
