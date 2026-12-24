package io.github.xdrive.data

import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import okhttp3.OkHttpClient
import okhttp3.Request
import org.json.JSONObject
import java.net.URLEncoder
import java.util.concurrent.TimeUnit

class DriveApiException(val statusCode: Int, message: String) : Exception(message)

class DriveApiClient(val http: OkHttpClient = defaultHttpClient()) {

    companion object {
        const val BASE = "https://www.googleapis.com/drive/v3"
        const val FILE_FIELDS =
            "nextPageToken,files(id,name,mimeType,size,quotaBytesUsed,modifiedTime,createdTime,parents,md5Checksum,starred,shared)"

        fun defaultHttpClient(): OkHttpClient = OkHttpClient.Builder()
            .connectTimeout(20, TimeUnit.SECONDS)
            .readTimeout(60, TimeUnit.SECONDS)
            .writeTimeout(30, TimeUnit.SECONDS)
            .build()

        fun mediaUrl(fileId: String): String = "$BASE/files/$fileId?alt=media"

        fun exportPdfUrl(fileId: String): String =
            "$BASE/files/$fileId/export?mimeType=" + URLEncoder.encode("application/pdf", "UTF-8")
    }

    private suspend fun getJson(url: String, token: String): JSONObject =
        withContext(Dispatchers.IO) {
            val req = Request.Builder()
                .url(url)
                .header("Authorization", "Bearer $token")
                .build()
            http.newCall(req).execute().use { res ->
                val body = res.body?.string().orEmpty()
                if (!res.isSuccessful) {
                    val msg = try {
                        val j = JSONObject(body)
                        val e = j.optJSONObject("error")
                        e?.optString("message")?.ifBlank { "HTTP ${res.code}" } ?: "HTTP ${res.code}"
                    } catch (_: Exception) {
                        "HTTP ${res.code}"
                    }
                    throw DriveApiException(res.code, msg)
                }
                JSONObject(body)
            }
        }

    data class AboutResult(val email: String, val usage: Long, val limit: Long)

    suspend fun getAbout(token: String): AboutResult {
        val j = getJson("$BASE/about?fields=user,storageQuota", token)
        val email = j.getJSONObject("user").getString("emailAddress")
        val q = j.optJSONObject("storageQuota") ?: JSONObject()
        val usage = q.optString("usage").toLongOrNull() ?: 0L
        val limit = q.optString("limit").toLongOrNull() ?: 0L
        return AboutResult(email, usage, limit)
    }

    data class ListResult(val files: List<DriveFile>, val nextPageToken: String?)

    suspend fun listFiles(
        account: DriveAccount,
        query: String,
        orderBy: String,
        pageSize: Int = 50,
        pageToken: String? = null
    ): ListResult {
        val qEnc = URLEncoder.encode(query, "UTF-8")
        val oEnc = URLEncoder.encode(orderBy, "UTF-8")
        val fEnc = URLEncoder.encode(FILE_FIELDS, "UTF-8")
        val url = buildString {
            append("$BASE/files?q=$qEnc&orderBy=$oEnc&pageSize=$pageSize&fields=$fEnc")
            append("&supportsAllDrives=true&includeItemsFromAllDrives=true")
            if (!pageToken.isNullOrBlank()) {
                append("&pageToken=").append(URLEncoder.encode(pageToken, "UTF-8"))
            }
        }
        val j = getJson(url, account.token)
        val arr = j.optJSONArray("files")
        val list = mutableListOf<DriveFile>()
        if (arr != null) {
            for (i in 0 until arr.length()) {
                list.add(DriveFile.fromJson(arr.getJSONObject(i), account.email))
            }
        }
        val next = j.optString("nextPageToken").takeIf { it.isNotBlank() }
        return ListResult(list, next)
    }

    suspend fun fetchText(url: String, token: String): ByteArray = withContext(Dispatchers.IO) {
        val req = Request.Builder()
            .url(url)
            .header("Authorization", "Bearer $token")
            .build()
        http.newCall(req).execute().use { res ->
            if (!res.isSuccessful) throw DriveApiException(res.code, "HTTP ${res.code}")
            res.body?.bytes() ?: ByteArray(0)
        }
    }

    suspend fun probeMedia(fileId: String, token: String): String = withContext(Dispatchers.IO) {
        val req = Request.Builder()
            .url(mediaUrl(fileId))
            .header("Authorization", "Bearer $token")
            .header("Range", "bytes=0-1")
            .build()
        http.newCall(req).execute().use { res ->
            val ct = res.header("Content-Type") ?: "?"
            if (res.isSuccessful) {
                "Server OK (HTTP ${res.code}, tipe $ct). Kemungkinan codec/format tidak didukung perangkat."
            } else {
                val body = res.body?.string().orEmpty()
                val extra = try {
                    val e = JSONObject(body).optJSONObject("error")
                    e?.optString("message").orEmpty()
                } catch (_: Exception) {
                    ""
                }
                "HTTP ${res.code} ${if (extra.isNotBlank()) "($extra) " else ""}tipe $ct. Coba sambung ulang akun."
            }
        }
    }
}
