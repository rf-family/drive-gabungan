package io.github.xdrive.data

import org.json.JSONArray
import org.json.JSONObject

enum class AppTab(val key: String, val label: String) {
    HOME("home", "Beranda"),
    STAR("star", "Berbintang"),
    SHARED("shared", "Dibagikan"),
    FILES("files", "Drive Saya");

    companion object {
        fun fromKey(k: String): AppTab = entries.firstOrNull { it.key == k } ?: FILES
    }
}

enum class ViewMode(val key: String, val label: String) {
    LIST("list", "Daftar"),
    COMPACT("compact", "Ringkas"),
    GRID("grid", "Kisi"),
    DETAIL("det", "Detail");

    companion object {
        fun fromKey(k: String): ViewMode = entries.firstOrNull { it.key == k } ?: GRID
    }
}

enum class SortKey(
    val key: String,
    val label: String,
    val apiField: String,
    val defaultDesc: Boolean
) {
    MOD("mod", "Diubah", "modifiedTime", true),
    CRE("cre", "Dibuat", "createdTime", true),
    NAME("name", "Nama", "name_natural", false),
    SIZE("size", "Ukuran", "quotaBytesUsed", true),
    TYPE("type", "Tipe", "", false),
    ACC("acc", "Akun", "", false);

    companion object {
        fun fromKey(k: String): SortKey = entries.firstOrNull { it.key == k } ?: NAME
    }
}

data class TabSort(val key: SortKey, val desc: Boolean)

enum class FileFilter(val mime: String, val label: String) {
    ALL("", "Semua"),
    VIDEO("video/", "Video"),
    IMAGE("image/", "Gambar"),
    AUDIO("audio/", "Audio"),
    PDF("application/pdf", "PDF"),
    DOC("application/vnd.google-apps.document", "Dokumen"),
    FOLDER("application/vnd.google-apps.folder", "Folder")
}

data class DriveAccount(
    val email: String,
    val token: String,
    val exp: Long,
    val usage: Long,
    val limit: Long,
    val number: Int,
    val isCloud: Boolean = false
) {
    val isValid: Boolean get() = exp > System.currentTimeMillis()

    fun toJson(): JSONObject = JSONObject().apply {
        put("email", email)
        put("token", token)
        put("exp", exp)
        put("usage", usage)
        put("limit", limit)
        put("n", number)
    }

    companion object {
        fun fromJson(o: JSONObject): DriveAccount? {
            val email = o.optString("email")
            val token = o.optString("token")
            if (email.isBlank() || token.isBlank()) return null
            return DriveAccount(
                email = email,
                token = token,
                exp = o.optLong("exp", 0L),
                usage = o.optLong("usage", 0L),
                limit = o.optLong("limit", 0L),
                number = o.optInt("n", 0)
            )
        }
    }
}

data class DriveFile(
    val id: String,
    val name: String,
    val mimeType: String,
    val size: Long,
    val quotaBytesUsed: Long,
    val acc: String,
    val modifiedTime: String = "",
    val createdTime: String = "",
    val parents: List<String> = emptyList(),
    val md5Checksum: String = "",
    val starred: Boolean = false,
    val shared: Boolean = false
) {
    val isFolder: Boolean get() = mimeType == "application/vnd.google-apps.folder"
    val isVideo: Boolean get() = mimeType.startsWith("video/")
    val isAudio: Boolean get() = mimeType.startsWith("audio/")
    val isMedia: Boolean get() = isVideo || isAudio
    val isImage: Boolean get() = mimeType.startsWith("image/")
    val isGoogleApp: Boolean get() = mimeType.startsWith("application/vnd.google-apps.") && !isFolder
    val displaySize: Long get() = if (size > 0) size else quotaBytesUsed
    val compositeKey: String get() = "$acc|$id"

    fun toJson(): JSONObject = JSONObject().apply {
        put("id", id)
        put("name", name)
        put("mimeType", mimeType)
        put("size", size.toString())
        if (quotaBytesUsed > 0) put("quotaBytesUsed", quotaBytesUsed.toString())
        put("acc", acc)
        if (modifiedTime.isNotEmpty()) put("modifiedTime", modifiedTime)
        if (createdTime.isNotEmpty()) put("createdTime", createdTime)
        if (parents.isNotEmpty()) put("parents", JSONArray(parents))
        if (md5Checksum.isNotEmpty()) put("md5Checksum", md5Checksum)
    }

    companion object {
        fun fromJson(o: JSONObject, fallbackAcc: String = ""): DriveFile {
            val parentsArr = o.optJSONArray("parents")
            val parentsList = mutableListOf<String>()
            if (parentsArr != null) {
                for (i in 0 until parentsArr.length()) {
                    parentsList.add(parentsArr.optString(i))
                }
            }
            return DriveFile(
                id = o.optString("id"),
                name = o.optString("name"),
                mimeType = o.optString("mimeType"),
                size = o.optString("size").toLongOrNull() ?: o.optLong("size", 0L),
                quotaBytesUsed = o.optString("quotaBytesUsed").toLongOrNull()
                    ?: o.optLong("quotaBytesUsed", 0L),
                acc = o.optString("acc").ifBlank { fallbackAcc },
                modifiedTime = o.optString("modifiedTime"),
                createdTime = o.optString("createdTime"),
                parents = parentsList,
                md5Checksum = o.optString("md5Checksum"),
                starred = o.optBoolean("starred", false),
                shared = o.optBoolean("shared", false)
            )
        }
    }
}

data class HistoryEntry(
    val id: String,
    val name: String,
    val mimeType: String,
    val size: Long,
    val acc: String,
    val modifiedTime: String = "",
    val parents: List<String> = emptyList(),
    val timestamp: Long = System.currentTimeMillis()
) {
    fun toDriveFile(): DriveFile = DriveFile(
        id = id,
        name = name,
        mimeType = mimeType,
        size = size,
        quotaBytesUsed = size,
        acc = acc,
        modifiedTime = modifiedTime,
        parents = parents
    )

    fun toJson(): JSONObject = toDriveFile().toJson().apply {
        put("t", timestamp)
    }

    companion object {
        fun fromFile(f: DriveFile, t: Long = System.currentTimeMillis()) = HistoryEntry(
            id = f.id,
            name = f.name,
            mimeType = f.mimeType,
            size = f.size,
            acc = f.acc,
            modifiedTime = f.modifiedTime,
            parents = f.parents,
            timestamp = t
        )

        fun fromJson(o: JSONObject): HistoryEntry? {
            val id = o.optString("id")
            val acc = o.optString("acc")
            if (id.isBlank() || acc.isBlank()) return null
            val f = DriveFile.fromJson(o, acc)
            return HistoryEntry(
                id = f.id,
                name = f.name,
                mimeType = f.mimeType,
                size = f.size,
                acc = f.acc,
                modifiedTime = f.modifiedTime,
                parents = f.parents,
                timestamp = o.optLong("t", 0L)
            )
        }
    }
}

data class PositionEntry(
    val positionMs: Long,
    val durationMs: Long,
    val updatedAt: Long,
    val deleted: Boolean = false
) {
    // Web sync stores [seconds, durationSeconds, updatedAtMs, deleted(0|1)]
    fun toSyncArray(): JSONArray = JSONArray().apply {
        put(positionMs / 1000.0)
        put(durationMs / 1000.0)
        put(updatedAt)
        put(if (deleted) 1 else 0)
    }

    companion object {
        fun fromSyncArray(arr: JSONArray): PositionEntry? {
            if (arr.length() < 3) return null
            val posSec = arr.optDouble(0, 0.0)
            val durSec = arr.optDouble(1, 0.0)
            val upd = arr.optLong(2, 0L)
            val del = arr.optInt(3, 0) != 0 || arr.optBoolean(3, false)
            return PositionEntry(
                positionMs = (posSec * 1000.0).toLong().coerceAtLeast(0L),
                durationMs = (durSec * 1000.0).toLong().coerceAtLeast(0L),
                updatedAt = upd,
                deleted = del
            )
        }
    }
}

data class FavoriteEntry(
    val id: String,
    val name: String,
    val mimeType: String,
    val size: Long,
    val acc: String,
    val modifiedTime: String = "",
    val parents: List<String> = emptyList(),
    val updatedAt: Long = System.currentTimeMillis(),
    val deleted: Boolean = false
) {
    fun toDriveFile(): DriveFile = DriveFile(
        id = id,
        name = name,
        mimeType = mimeType,
        size = size,
        quotaBytesUsed = size,
        acc = acc,
        modifiedTime = modifiedTime,
        parents = parents
    )

    fun toJson(): JSONObject = toDriveFile().toJson().apply {
        put("u", updatedAt)
        if (deleted) put("del", 1)
    }

    companion object {
        fun fromFile(f: DriveFile, deleted: Boolean, u: Long = System.currentTimeMillis()) =
            FavoriteEntry(
                id = f.id,
                name = f.name,
                mimeType = f.mimeType,
                size = f.size,
                acc = f.acc,
                modifiedTime = f.modifiedTime,
                parents = f.parents,
                updatedAt = u,
                deleted = deleted
            )

        fun fromJson(o: JSONObject): FavoriteEntry? {
            val id = o.optString("id")
            val acc = o.optString("acc")
            if (id.isBlank() || acc.isBlank()) return null
            val f = DriveFile.fromJson(o, acc)
            return FavoriteEntry(
                id = f.id,
                name = f.name,
                mimeType = f.mimeType,
                size = f.size,
                acc = f.acc,
                modifiedTime = f.modifiedTime,
                parents = f.parents,
                updatedAt = o.optLong("u", 0L),
                deleted = o.optInt("del", 0) != 0 || o.optBoolean("del", false)
            )
        }
    }
}

data class PinnedFile(
    val id: String,
    val name: String,
    val mimeType: String,
    val size: Long,
    val acc: String,
    val modifiedTime: String = "",
    val downloadedBytes: Long = 0L,
    val complete: Boolean = false,
    val updatedAt: Long = System.currentTimeMillis()
) {
    val progress: Float get() = if (size > 0) (downloadedBytes.toFloat() / size).coerceIn(0f, 1f) else 0f

    fun toDriveFile(): DriveFile = DriveFile(
        id = id,
        name = name,
        mimeType = mimeType,
        size = size,
        quotaBytesUsed = size,
        acc = acc,
        modifiedTime = modifiedTime
    )

    fun toJson(): JSONObject = JSONObject().apply {
        put("id", id)
        put("name", name)
        put("mime", mimeType)
        put("size", size)
        put("acc", acc)
        put("mod", modifiedTime)
        put("dl", downloadedBytes)
        put("ok", complete)
        put("t", updatedAt)
    }

    companion object {
        fun fromJson(o: JSONObject): PinnedFile? {
            val id = o.optString("id")
            if (id.isBlank()) return null
            return PinnedFile(
                id = id,
                name = o.optString("name", id),
                mimeType = o.optString("mime"),
                size = o.optLong("size", 0L),
                acc = o.optString("acc"),
                modifiedTime = o.optString("mod"),
                downloadedBytes = o.optLong("dl", 0L),
                complete = o.optBoolean("ok", false),
                updatedAt = o.optLong("t", 0L)
            )
        }
    }
}

data class CloudSession(
    val accessToken: String,
    val refreshToken: String,
    val exp: Long,
    val email: String
) {
    fun toJson(): JSONObject = JSONObject().apply {
        put("at", accessToken)
        put("rt", refreshToken)
        put("exp", exp)
        put("email", email)
    }

    companion object {
        fun fromJson(o: JSONObject): CloudSession? {
            val at = o.optString("at")
            val rt = o.optString("rt")
            if (at.isBlank() || rt.isBlank()) return null
            return CloudSession(
                accessToken = at,
                refreshToken = rt,
                exp = o.optLong("exp", 0L),
                email = o.optString("email")
            )
        }
    }
}

data class Breadcrumb(val id: String, val name: String, val acc: String)

data class UpdateInfo(
    val installedBuild: Int,
    val latestBuild: Int,
    val tagName: String,
    val downloadUrl: String,
    val hasUpdate: Boolean
)

data class DuplicateGroup(
    val md5: String,
    val fileSize: Long,
    val files: List<DriveFile>
)

object Formatters {
    fun bytes(b: Long, zero: String = "—"): String {
        if (b <= 0L) return zero
        val units = arrayOf("B", "KB", "MB", "GB", "TB")
        var v = b.toDouble()
        var i = 0
        while (v >= 1024.0 && i < units.lastIndex) {
            v /= 1024.0
            i++
        }
        return if (i == 0) "${v.toLong()} ${units[i]}" else String.format("%.1f %s", v, units[i])
    }

    fun time(ms: Long): String {
        val totalSec = (ms / 1000L).coerceAtLeast(0L)
        val h = totalSec / 3600L
        val m = (totalSec % 3600L) / 60L
        val s = totalSec % 60L
        return if (h > 0) String.format("%d:%02d:%02d", h, m, s) else String.format("%d:%02d", m, s)
    }

    fun shortDate(iso: String): String {
        if (iso.length < 10) return ""
        return iso.substring(0, 10)
    }

    val ACCOUNT_COLORS = longArrayOf(
        0xFF6D7CFFL,
        0xFF35C7FFL,
        0xFFFF7AB6L,
        0xFFFFB84DL,
        0xFF4ADE80L,
        0xFFC084FCL
    )
}
