package com.ironlog.app.sync.drive

import android.accounts.Account
import android.content.Context
import android.util.Log
import com.google.android.gms.auth.GoogleAuthUtil
import com.ironlog.app.sync.DriveBackend
import com.ironlog.app.sync.DriveNotAuthorizedException
import com.ironlog.app.sync.DriveUnavailableException
import com.ironlog.app.sync.DriveVersionConflictException
import com.ironlog.app.sync.SyncDocument
import com.ironlog.app.sync.SyncDiagnostics
import com.ironlog.app.sync.SyncJson
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.BufferedReader
import java.io.IOException
import java.net.HttpURLConnection
import java.net.URL
import java.net.URLEncoder

/**
 * Real Google Drive backend.
 *
 * Uses the `drive.appdata` scope, so the app can only ever see the hidden per-app folder it
 * created itself — never the user's regular Drive files.
 *
 * Talks to Drive REST v3 directly over HTTPS with a bearer token from GoogleAuthUtil. The
 * document is stored as one JSON file; writes use `If-Match` with the file's ETag so a
 * concurrent write from another device is rejected rather than silently overwriting it.
 */
class GoogleDriveBackend(
    private val context: Context,
    private val account: Account,
    override val displayName: String = "Google Drive (${account.name})"
) : DriveBackend {

    companion object {
        const val SCOPE_APPDATA = "oauth2:https://www.googleapis.com/auth/drive.appdata"
        const val SCOPE_APPDATA_SHORT = "https://www.googleapis.com/auth/drive.appdata"
        private const val FILE_NAME = "ironlog-sync.json"
        private const val BASE = "https://www.googleapis.com/drive/v3"
        private const val UPLOAD = "https://www.googleapis.com/upload/drive/v3"
        private const val TAG = "IronLogDrive"
    }

    @Volatile
    private var cachedFileId: String? = null

    private suspend fun token(): String = withContext(Dispatchers.IO) {
        try {
            GoogleAuthUtil.getToken(context, account, SCOPE_APPDATA)
        } catch (e: Exception) {
            // Name the exception type as well as its message: GoogleAuthUtil failures are
            // often a bare type with a null message, which leaves nothing to diagnose.
            throw DriveNotAuthorizedException(
                "Google account needs to be reconnected: ${SyncDiagnostics.describe(e)}",
                e
            )
        }
    }

    private suspend fun invalidateToken() = withContext(Dispatchers.IO) {
        try {
            val token = GoogleAuthUtil.getToken(context, account, SCOPE_APPDATA)
            GoogleAuthUtil.clearToken(context, token)
        } catch (e: Exception) {
            Log.w(TAG, "Could not clear token", e)
        }
    }

    private data class FileMeta(val id: String, val etag: String?)

    /**
     * Resolves the app's single sync file inside appDataFolder, including its current ETag.
     * The ETag is the version token used for optimistic concurrency on write.
     */
    private suspend fun findFile(token: String): FileMeta? = withContext(Dispatchers.IO) {
        cachedFileId?.let { id ->
            val meta = getMeta(token, id)
            if (meta != null) return@withContext meta
            cachedFileId = null
        }
        val query = "name = '$FILE_NAME' and trashed = false"
        val url = "$BASE/files?spaces=appDataFolder&fields=" +
            URLEncoder.encode("files(id,name)", "UTF-8") +
            "&q=" + URLEncoder.encode(query, "UTF-8")
        val body = request(token, "GET", url)
        // An unchecked cast here used to throw a bare ClassCastException with no context.
        val json = SyncJson.json.parseToJsonElement(body) as? kotlinx.serialization.json.JsonObject
            ?: throw DriveUnavailableException(
                "Drive returned an unexpected file list: ${body.take(200)}"
            )
        val files = json["files"] as? kotlinx.serialization.json.JsonArray ?: return@withContext null
        val first = files.firstOrNull() as? kotlinx.serialization.json.JsonObject ?: return@withContext null
        val id = (first["id"] as? kotlinx.serialization.json.JsonPrimitive)?.content
            ?: return@withContext null
        cachedFileId = id
        // Re-read metadata so we always have a fresh ETag for the next write.
        getMeta(token, id) ?: FileMeta(id, null)
    }

    private suspend fun getMeta(token: String, fileId: String): FileMeta? =
        withContext(Dispatchers.IO) {
            val conn = try {
                // Drive API v3 removed `etag` from the File resource, so selecting it in
                // `fields` is rejected with 400 "Invalid field selection etag". The ETag is an
                // HTTP response header, not a body field, so it must not be requested here.
                openConnection(token, "GET", "$BASE/files/$fileId?fields=id,name")
            } catch (e: Exception) {
                throw DriveUnavailableException(
                    "Could not read the sync file metadata: ${SyncDiagnostics.describe(e)}",
                    e
                )
            }
            try {
                val etag = conn.getHeaderField("ETag")
                val code = conn.responseCode
                when {
                    code == HttpURLConnection.HTTP_NOT_FOUND -> null
                    code in 200..299 -> {
                        drain(conn)
                        FileMeta(fileId, etag)
                    }
                    // A rejected request must be visible. Returning null here used to hide a
                    // 400 and silently drop the ETag, which disabled If-Match concurrency.
                    else -> throw DriveUnavailableException(
                        "Drive metadata request failed ($code): ${readError(conn)}"
                    )
                }
            } catch (e: IOException) {
                throw DriveUnavailableException(
                    "Could not read the sync file metadata: ${SyncDiagnostics.describe(e)}",
                    e
                )
            } finally {
                conn.disconnect()
            }
        }

    override suspend fun read(): DriveBackend.Snapshot = withContext(Dispatchers.IO) {
        var token = token()
        var retried = false
        while (true) {
            try {
                val meta = findFile(token) ?: return@withContext DriveBackend.Snapshot(null, null)
                val body = request(token, "GET", "$BASE/files/${meta.id}?alt=media")
                if (body.isBlank()) return@withContext DriveBackend.Snapshot(null, meta.etag)
                val document = try {
                    SyncJson.json.decodeFromString(SyncDocument.serializer(), body)
                } catch (e: Exception) {
                    // A corrupt or foreign file must not crash sync with a bare parse error.
                    throw DriveUnavailableException(
                        "The sync file in Drive could not be read: ${SyncDiagnostics.describe(e)}",
                        e
                    )
                }
                return@withContext DriveBackend.Snapshot(document, meta.etag)
            } catch (e: DriveNotAuthorizedException) {
                if (retried) throw e
                invalidateToken()
                token = token()
                retried = true
            }
        }
        @Suppress("UNREACHABLE_CODE")
        error("unreachable")
    }

    override suspend fun write(document: SyncDocument, expectedVersion: String?): String =
        // The whole body must run off the caller's thread. The update branch below opens its
        // own connection and previously ran on whatever dispatcher called it: a manual
        // "Sync now" comes from the main thread, which threw NetworkOnMainThreadException.
        // Creating the file for the first time worked because createFile() had its own
        // withContext(Dispatchers.IO).
        withContext(Dispatchers.IO) {
            val json = SyncJson.json.encodeToString(SyncDocument.serializer(), document)
            var token = token()
            var retried = false
            while (true) {
                try {
                    val meta = findFile(token)
                    if (meta == null) {
                        // Create. expectedVersion must be null for a create to be valid.
                        if (expectedVersion != null) {
                            throw DriveVersionConflictException(expectedVersion, null)
                        }
                        val id = createFile(token, json)
                        cachedFileId = id
                        return@withContext getMeta(token, id)?.etag ?: "created"
                    }

                    // `etag` must not appear in `fields`: Drive API v3 dropped it from the File
                    // resource and rejects the request with 400. The new ETag is read from the
                    // response header below.
                    val url = "$UPLOAD/files/${meta.id}?uploadType=media&fields=id"
                    val conn = openConnection(token, "PATCH", url)
                    try {
                        expectedVersion?.let { conn.setRequestProperty("If-Match", it) }
                        conn.doOutput = true
                        conn.setFixedLengthStreamingMode(json.toByteArray(Charsets.UTF_8).size)
                        conn.setRequestProperty("Content-Type", "application/json; charset=UTF-8")
                        conn.outputStream.use { it.write(json.toByteArray(Charsets.UTF_8)) }

                        val code = conn.responseCode
                        val etag = conn.getHeaderField("ETag")
                        if (code == HttpURLConnection.HTTP_PRECON_FAILED) {
                            throw DriveVersionConflictException(expectedVersion, etag)
                        }
                        if (code == HttpURLConnection.HTTP_UNAUTHORIZED) {
                            throw DriveNotAuthorizedException("Drive rejected the access token")
                        }
                        if (code !in 200..299) {
                            throw DriveUnavailableException("Drive write failed ($code): ${readError(conn)}")
                        }
                        drain(conn)
                        return@withContext etag ?: "updated"
                    } catch (e: IOException) {
                        throw DriveUnavailableException(
                            "Drive write failed: ${SyncDiagnostics.describe(e)}",
                            e
                        )
                    } finally {
                        conn.disconnect()
                    }
                } catch (e: DriveNotAuthorizedException) {
                    if (retried) throw e
                    invalidateToken()
                    token = token()
                    retried = true
                }
            }
            @Suppress("UNREACHABLE_CODE")
            error("unreachable")
        }

    private suspend fun createFile(token: String, json: String): String = withContext(Dispatchers.IO) {
        val boundary = "ironlog${System.currentTimeMillis()}"
        val metadata = """{"name":"$FILE_NAME","parents":["appDataFolder"],"mimeType":"application/json"}"""
        val body = buildString {
            append("--$boundary\r\n")
            append("Content-Type: application/json; charset=UTF-8\r\n\r\n")
            append(metadata)
            append("\r\n--$boundary\r\n")
            append("Content-Type: application/json; charset=UTF-8\r\n\r\n")
            append(json)
            append("\r\n--$boundary--\r\n")
        }.toByteArray(Charsets.UTF_8)

        val url = "$UPLOAD/files?uploadType=multipart&fields=id"
        val conn = openConnection(token, "POST", url)
        conn.doOutput = true
        conn.setFixedLengthStreamingMode(body.size)
        conn.setRequestProperty("Content-Type", "multipart/related; boundary=$boundary")
        conn.outputStream.use { it.write(body) }

        val code = conn.responseCode
        if (code !in 200..299) {
            val error = readError(conn)
            conn.disconnect()
            throw DriveUnavailableException("Drive create failed ($code): $error")
        }
        val response = drain(conn)
        conn.disconnect()
        val parsed = SyncJson.json.parseToJsonElement(response) as kotlinx.serialization.json.JsonObject
        (parsed["id"] as? kotlinx.serialization.json.JsonPrimitive)?.content
            ?: throw DriveUnavailableException("Drive create returned no file id")
    }

    private fun openConnection(token: String, method: String, url: String): HttpURLConnection {
        val conn = URL(url).openConnection() as HttpURLConnection
        conn.requestMethod = method
        conn.setRequestProperty("Authorization", "Bearer $token")
        conn.setRequestProperty("Accept", "application/json")
        conn.connectTimeout = 20_000
        conn.readTimeout = 30_000
        return conn
    }

    private fun drain(conn: HttpURLConnection): String =
        (conn.inputStream ?: conn.errorStream)?.bufferedReader()?.use(BufferedReader::readText)
            ?: ""

    private fun readError(conn: HttpURLConnection): String = try {
        conn.errorStream?.bufferedReader()?.use(BufferedReader::readText) ?: ""
    } catch (e: IOException) {
        ""
    }

    private suspend fun request(token: String, method: String, url: String): String =
        withContext(Dispatchers.IO) {
            val conn = try {
                openConnection(token, method, url)
            } catch (e: Exception) {
                // DNS, TLS and malformed-URL failures surface here. Without this they reached
                // the UI as a bare exception type with a null message.
                throw DriveUnavailableException(
                    "Could not reach Google Drive: ${SyncDiagnostics.describe(e)}",
                    e
                )
            }
            try {
                val code = conn.responseCode
                if (code == HttpURLConnection.HTTP_UNAUTHORIZED) {
                    throw DriveNotAuthorizedException("Drive rejected the access token")
                }
                if (code !in 200..299) {
                    val error = readError(conn)
                    throw DriveUnavailableException("Drive request failed ($code): $error")
                }
                drain(conn)
            } catch (e: IOException) {
                throw DriveUnavailableException(
                    "Drive request failed: ${SyncDiagnostics.describe(e)}",
                    e
                )
            } finally {
                conn.disconnect()
            }
        }
}
