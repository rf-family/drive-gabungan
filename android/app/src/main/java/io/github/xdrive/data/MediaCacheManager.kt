package io.github.xdrive.data

import android.content.Context
import android.os.StatFs
import androidx.annotation.OptIn
import androidx.media3.common.util.UnstableApi
import androidx.media3.database.StandaloneDatabaseProvider
import androidx.media3.datasource.cache.LeastRecentlyUsedCacheEvictor
import androidx.media3.datasource.cache.SimpleCache
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import okhttp3.OkHttpClient
import okhttp3.Request
import org.json.JSONObject
import java.io.File
import java.io.FileOutputStream

/**
 * Manages two separate local media stores:
 * 1) Temporary Media3 LRU cache (media_cache/) for smooth seek/replay without re-downloading.
 * 2) Offline pinned files (pins/) that are never evicted automatically.
 */
@OptIn(UnstableApi::class)
class MediaCacheManager(
    private val context: Context,
    private val prefs: PreferencesStore,
    private val http: OkHttpClient
) {
    private val cacheDir = File(context.cacheDir, "media_cache")
    private val pinsDir = File(context.filesDir, "pins")
    private val pinsIndexFile = File(pinsDir, "index.json")

    @Volatile
    private var simpleCache: SimpleCache? = null
    private var currentLimit: Long = -1L

    @Synchronized
    fun getSimpleCache(): SimpleCache? {
        val limit = prefs.cacheLimitBytes
        if (limit <= 0L) {
            releaseCache()
            return null
        }
        val existing = simpleCache
        if (existing != null && currentLimit == limit) return existing
        releaseCache()
        if (!cacheDir.exists()) cacheDir.mkdirs()
        return try {
            val evictor = LeastRecentlyUsedCacheEvictor(limit)
            val db = StandaloneDatabaseProvider(context)
            SimpleCache(cacheDir, evictor, db).also {
                simpleCache = it
                currentLimit = limit
            }
        } catch (_: Exception) {
            null
        }
    }

    @Synchronized
    fun releaseCache() {
        try {
            simpleCache?.release()
        } catch (_: Exception) {
        }
        simpleCache = null
        currentLimit = -1L
    }

    fun tempCacheUsedBytes(): Long = dirSize(cacheDir)

    @Synchronized
    fun clearTempCache() {
        releaseCache()
        cacheDir.deleteRecursively()
        cacheDir.mkdirs()
    }

    // ---- Offline Pinned Files ----

    private fun ensurePinsDir() {
        if (!pinsDir.exists()) pinsDir.mkdirs()
    }

    fun pinFileOnDisk(fileId: String): File {
        ensurePinsDir()
        return File(pinsDir, "$fileId.bin")
    }

    fun isPinnedComplete(fileId: String): Boolean {
        val p = loadPins()[fileId] ?: return false
        return p.complete && pinFileOnDisk(fileId).exists()
    }

    @Synchronized
    fun loadPins(): MutableMap<String, PinnedFile> {
        ensurePinsDir()
        if (!pinsIndexFile.exists()) return mutableMapOf()
        return try {
            val j = JSONObject(pinsIndexFile.readText(Charsets.UTF_8))
            val out = mutableMapOf<String, PinnedFile>()
            j.keys().forEach { k ->
                val obj = j.optJSONObject(k) ?: return@forEach
                val pf = PinnedFile.fromJson(obj) ?: return@forEach
                out[k] = pf
            }
            out
        } catch (_: Exception) {
            mutableMapOf()
        }
    }

    @Synchronized
    private fun savePins(map: Map<String, PinnedFile>) {
        ensurePinsDir()
        val j = JSONObject()
        map.forEach { (k, v) -> j.put(k, v.toJson()) }
        pinsIndexFile.writeText(j.toString(), Charsets.UTF_8)
    }

    @Synchronized
    fun removePin(fileId: String) {
        val map = loadPins()
        map.remove(fileId)
        savePins(map)
        pinFileOnDisk(fileId).delete()
    }

    @Synchronized
    fun clearAllPins() {
        pinsDir.deleteRecursively()
        ensurePinsDir()
    }

    fun pinsUsedBytes(): Long = dirSize(pinsDir)

    fun availableStorageBytes(): Long {
        return try {
            val stat = StatFs(context.filesDir.absolutePath)
            stat.availableBytes
        } catch (_: Exception) {
            Long.MAX_VALUE
        }
    }

    suspend fun downloadPin(
        file: DriveFile,
        account: DriveAccount,
        onProgress: (Long, Long) -> Unit
    ) = withContext(Dispatchers.IO) {
        ensurePinsDir()
        val target = pinFileOnDisk(file.id)
        val existingBytes = if (target.exists()) target.length() else 0L
        val needed = (file.size - existingBytes).coerceAtLeast(0L)
        if (file.size > 0L && needed > 0L && availableStorageBytes() < (needed * 1.05).toLong()) {
            throw IllegalStateException("Ruang penyimpanan tidak cukup untuk ${file.name}.")
        }
        val map = loadPins()
        map[file.id] = PinnedFile(
            id = file.id,
            name = file.name,
            mimeType = file.mimeType,
            size = file.size,
            acc = file.acc,
            modifiedTime = file.modifiedTime,
            downloadedBytes = existingBytes,
            complete = false,
            updatedAt = System.currentTimeMillis()
        )
        savePins(map)

        val reqBuilder = Request.Builder()
            .url(DriveApiClient.mediaUrl(file.id))
            .header("Authorization", "Bearer ${account.token}")
        if (existingBytes > 0L && (file.size == 0L || existingBytes < file.size)) {
            reqBuilder.header("Range", "bytes=$existingBytes-")
        }

        http.newCall(reqBuilder.build()).execute().use { res ->
            if (!res.isSuccessful && res.code != 206) {
                throw IllegalStateException("Drive HTTP ${res.code}")
            }
            val append = res.code == 206 && existingBytes > 0L
            val body = res.body ?: throw IllegalStateException("Respons kosong")
            var totalDownloaded = if (append) existingBytes else 0L
            val totalExpected = if (file.size > 0L) file.size else (body.contentLength() + totalDownloaded)
            val buf = ByteArray(64 * 1024)
            var lastNotify = 0L

            FileOutputStream(target, append).use { out ->
                body.byteStream().use { input ->
                    while (true) {
                        val read = input.read(buf)
                        if (read < 0) break
                        out.write(buf, 0, read)
                        totalDownloaded += read
                        val now = System.currentTimeMillis()
                        if (now - lastNotify > 250L) {
                            lastNotify = now
                            onProgress(totalDownloaded, totalExpected)
                        }
                    }
                }
            }
            onProgress(totalDownloaded, totalExpected)
            val finalMap = loadPins()
            finalMap[file.id] = PinnedFile(
                id = file.id,
                name = file.name,
                mimeType = file.mimeType,
                size = if (file.size > 0L) file.size else totalDownloaded,
                acc = file.acc,
                modifiedTime = file.modifiedTime,
                downloadedBytes = totalDownloaded,
                complete = true,
                updatedAt = System.currentTimeMillis()
            )
            savePins(finalMap)
        }
    }

    private fun dirSize(dir: File): Long {
        if (!dir.exists()) return 0L
        var sum = 0L
        dir.walkTopDown().forEach { if (it.isFile) sum += it.length() }
        return sum
    }

    fun updatePartialPin(fileId: String) {
        val target = pinFileOnDisk(fileId)
        val map = loadPins()
        val entry = map[fileId] ?: return
        if (!entry.complete && target.exists()) {
            map[fileId] = entry.copy(
                downloadedBytes = target.length(),
                updatedAt = System.currentTimeMillis()
            )
            savePins(map)
        }
    }
}
