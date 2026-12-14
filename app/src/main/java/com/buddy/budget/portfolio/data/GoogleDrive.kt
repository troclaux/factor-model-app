package com.buddy.budget.portfolio.data

import com.buddy.budget.i18n.tr
import com.google.gson.JsonObject
import com.google.gson.JsonParser
import java.io.InputStream
import java.net.HttpURLConnection
import java.net.URL
import java.net.URLEncoder

/** A file in Google Drive, with what is needed to check its download. */
data class DriveFile(val id: String, val size: Long, val sha256: String)

/** The access token was not accepted: it expired or was revoked. */
class DriveTokenRejected : Exception()

/** Reads files through the Drive REST API; only ever sends GET requests. */
class GoogleDrive(private val baseUrl: String = "https://www.googleapis.com/drive/v3/files") {

    /**
     * The most recent carteira.db in [folderId], or null when there is none. Every update is a new file with a new id,
     * and for a moment there may be two with this name, so it is always looked up by folder and name.
     */
    fun latestLedger(folderId: String, token: String): DriveFile? {
        val query = "name = 'carteira.db' and '$folderId' in parents and trashed = false"
        val parameters = mapOf("q" to query, "orderBy" to "modifiedTime desc", "pageSize" to "1", "fields" to "files(id,size,sha256Checksum,modifiedTime)")
        val address = baseUrl + "?" + parameters.entries.joinToString("&") { (name, value) -> name + "=" + URLEncoder.encode(value, "UTF-8") }
        val body = get(address, token) { it.bufferedReader().readText() }
        val file = JsonParser.parseString(body).asJsonObject.getAsJsonArray("files").firstOrNull()?.asJsonObject ?: return null
        return DriveFile(file.get("id").asString, file.get("size").asLong, file.get("sha256Checksum").asString)
    }

    fun <Value> download(file: DriveFile, token: String, read: (InputStream) -> Value): Value = get("$baseUrl/${file.id}?alt=media", token, read)

    private fun <Value> get(address: String, token: String, read: (InputStream) -> Value): Value {
        val connection = URL(address).openConnection() as HttpURLConnection
        connection.setRequestProperty("Authorization", "Bearer $token")
        connection.useCaches = false
        connection.connectTimeout = 15_000
        connection.readTimeout = 30_000
        try {
            val status = connection.responseCode
            if (status == HttpURLConnection.HTTP_UNAUTHORIZED) throw DriveTokenRejected()
            if (status !in 200..299) {
                val reason = runCatching {
                    JsonParser.parseString(connection.errorStream.bufferedReader().readText()).asJsonObject.get("error").let { it as JsonObject }.get("message").asString
                }.getOrNull()
                throw IllegalStateException("Google Drive: ${reason ?: tr("unexpected response")} (HTTP $status)")
            }
            return connection.inputStream.use(read)
        } finally {
            connection.disconnect()
        }
    }

    companion object {
        /** The id in a folder's link, or the id itself; null when [text] is neither. */
        fun folderIdOf(text: String): String? =
            (Regex("/folders/([A-Za-z0-9_-]+)").find(text)?.groupValues?.get(1) ?: text.trim()).takeIf { it.matches(Regex("[A-Za-z0-9_-]{10,}")) }
    }
}
