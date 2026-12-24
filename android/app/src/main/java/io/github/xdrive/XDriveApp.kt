package io.github.xdrive

import android.app.Application
import io.github.xdrive.data.CryptoVault
import io.github.xdrive.data.DriveApiClient
import io.github.xdrive.data.DriveFile
import io.github.xdrive.data.MediaCacheManager
import io.github.xdrive.data.PreferencesStore
import io.github.xdrive.data.SupabaseClient
import io.github.xdrive.data.UpdateChecker

/**
 * Shared application-wide dependency container and transient in-memory playback bridge
 * between MainActivity and PlayerActivity (avoids putting tokens in Intent extras).
 */
class XDriveApp : Application() {
    lateinit var vault: CryptoVault
        private set
    lateinit var prefs: PreferencesStore
        private set
    lateinit var driveApi: DriveApiClient
        private set
    lateinit var supabase: SupabaseClient
        private set
    lateinit var cacheManager: MediaCacheManager
        private set
    lateinit var updateChecker: UpdateChecker
        private set

    // Transient session reference cleared on app lock
    var playbackBridge: PlaybackBridge? = null

    override fun onCreate() {
        super.onCreate()
        instance = this
        vault = CryptoVault(this)
        prefs = PreferencesStore(this)
        driveApi = DriveApiClient()
        supabase = SupabaseClient(prefs, driveApi.http)
        cacheManager = MediaCacheManager(this, prefs, driveApi.http)
        updateChecker = UpdateChecker(prefs, driveApi.http)
    }

    data class PlaybackBridge(
        val playlist: List<DriveFile>,
        val startIndex: Int,
        val tokenProvider: (String) -> String?,
        val accountLabelProvider: (String) -> String,
        val isFavorite: (DriveFile) -> Boolean,
        val onToggleFavorite: (DriveFile) -> Unit,
        val getResumePositionMs: (DriveFile) -> Long,
        val onSavePosition: (DriveFile, Long, Long) -> Unit,
        val onClearPosition: (DriveFile) -> Unit,
        val onTogglePin: (DriveFile) -> Unit,
        val isPinned: (DriveFile) -> Boolean,
        val onDownload: (DriveFile) -> Unit,
        val onFileOpened: (DriveFile) -> Unit,
        val onRequireFilePassword: () -> Boolean,
        val verifyFilePassword: (String) -> Boolean,
        val onFilePasswordSuccess: () -> Unit,
        val onGraceLock: (Long) -> Unit,
        val onPlayerClosed: () -> Unit
    )

    companion object {
        lateinit var instance: XDriveApp
            private set
    }
}
