package com.music.bitchord.desktop

import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.withContext
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.buildJsonArray
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import kotlinx.serialization.json.longOrNull
import kotlinx.serialization.json.put
import java.io.ByteArrayOutputStream
import java.io.IOException
import java.net.URI
import java.net.URLEncoder
import java.net.http.HttpClient
import java.net.http.HttpRequest
import java.net.http.HttpResponse
import java.nio.charset.StandardCharsets
import java.time.Duration
import java.util.UUID

/**
 * Plain REST calls into Google Drive's hidden `appDataFolder`, matching Android's `DriveApi`.
 */
internal object DesktopDriveApi {

    private const val MIME = "application/gzip"
    private const val API = "https://www.googleapis.com/drive/v3"
    private const val UPLOAD = "https://www.googleapis.com/upload/drive/v3"
    private const val FIELDS = "id,name,md5Checksum,modifiedTime,size,appProperties"

    private val json = Json { ignoreUnknownKeys = true }
    private val client: HttpClient = HttpClient.newBuilder()
        .connectTimeout(Duration.ofSeconds(15))
        .build()

    class Unauthorized : IOException("Google Drive refused the sign-in")

    class DriveError(val code: Int, message: String) : IOException(message)

    data class DriveFile(
        val id: String,
        val name: String,
        val md5: String?,
        val modifiedAt: String,
        val sizeBytes: Long,
        val properties: Map<String, String>,
    )

    data class Profile(val email: String?, val name: String?)

    suspend fun profile(token: String): Profile = withContext(Dispatchers.IO) {
        val url = "$API/about?fields=${enc("user(emailAddress,displayName)")}"
        val req = HttpRequest.newBuilder(URI(url))
            .timeout(Duration.ofSeconds(20))
            .header("Authorization", "Bearer $token")
            .GET()
            .build()
        val body = executeString(req)
        val user = body["user"]?.jsonObject
        Profile(
            email = user?.get("emailAddress")?.jsonPrimitive?.contentOrNull,
            name = user?.get("displayName")?.jsonPrimitive?.contentOrNull,
        )
    }

    suspend fun listAll(token: String): List<DriveFile> = withContext(Dispatchers.IO) {
        val files = mutableListOf<DriveFile>()
        var page: String? = null
        do {
            ensureActive()
            val url = buildString {
                append("$API/files?spaces=appDataFolder")
                append("&q=").append(enc("trashed = false"))
                append("&fields=").append(enc("nextPageToken,files($FIELDS)"))
                append("&pageSize=1000")
                page?.let { append("&pageToken=").append(enc(it)) }
            }
            val req = HttpRequest.newBuilder(URI(url))
                .timeout(Duration.ofSeconds(20))
                .header("Authorization", "Bearer $token")
                .GET()
                .build()
            val body = executeString(req)
            body["files"]?.jsonArray?.mapNotNullTo(files) { it.jsonObject.toDriveFile() }
            page = body["nextPageToken"]?.jsonPrimitive?.contentOrNull
        } while (page != null)
        files
    }

    suspend fun put(
        token: String,
        name: String,
        bytes: ByteArray,
        properties: Map<String, String>,
        existingId: String?,
    ): DriveFile = withContext(Dispatchers.IO) {
        val metadataJson = buildJsonObject {
            put("name", name)
            put("mimeType", MIME)
            put("appProperties", buildJsonObject { properties.forEach { (k, v) -> put(k, v) } })
            if (existingId == null) put("parents", buildJsonArray { add(JsonPrimitive("appDataFolder")) })
        }.toString()

        val boundary = "bitchord-${UUID.randomUUID()}"
        val payload = ByteArrayOutputStream().apply {
            write("--$boundary\r\nContent-Type: application/json; charset=UTF-8\r\n\r\n".toByteArray(StandardCharsets.UTF_8))
            write(metadataJson.toByteArray(StandardCharsets.UTF_8))
            write("\r\n--$boundary\r\nContent-Type: $MIME\r\n\r\n".toByteArray(StandardCharsets.UTF_8))
            write(bytes)
            write("\r\n--$boundary--\r\n".toByteArray(StandardCharsets.UTF_8))
        }.toByteArray()

        val base = if (existingId == null) "$UPLOAD/files" else "$UPLOAD/files/$existingId"
        val url = "$base?uploadType=multipart&fields=${enc(FIELDS)}"
        val method = if (existingId == null) "POST" else "PATCH"
        val req = HttpRequest.newBuilder(URI(url))
            .timeout(Duration.ofSeconds(60))
            .header("Authorization", "Bearer $token")
            .header("Content-Type", "multipart/related; boundary=$boundary")
            .method(method, HttpRequest.BodyPublishers.ofByteArray(payload))
            .build()
        executeString(req).toDriveFile() ?: error("Drive's reply had no file in it")
    }

    suspend fun download(
        token: String,
        id: String,
        expectedBytes: Long = 0L,
        onProgress: (received: Long, total: Long) -> Unit = { _, _ -> },
    ): ByteArray = withContext(Dispatchers.IO) {
        val url = "$API/files/$id?alt=media"
        val req = HttpRequest.newBuilder(URI(url))
            .timeout(Duration.ofSeconds(60))
            .header("Authorization", "Bearer $token")
            .GET()
            .build()
        val response = client.send(req, HttpResponse.BodyHandlers.ofInputStream())
        if (response.statusCode() !in 200..299) {
            val errBody = response.body().use { it.readBytes().decodeToString() }
            throwForStatus(response.statusCode(), errBody)
        }
        val total = response.headers().firstValueAsLong("Content-Length").let {
            if (it.isPresent && it.asLong > 0L) it.asLong else expectedBytes
        }
        val out = ByteArrayOutputStream(total.coerceIn(0L, Int.MAX_VALUE.toLong()).toInt())
        var received = 0L
        onProgress(0L, total)
        response.body().use { input ->
            val buffer = ByteArray(64 * 1024)
            while (true) {
                ensureActive()
                val read = input.read(buffer)
                if (read < 0) break
                out.write(buffer, 0, read)
                received += read
                onProgress(received, total)
            }
        }
        out.toByteArray()
    }

    suspend fun delete(token: String, id: String) = withContext(Dispatchers.IO) {
        val req = HttpRequest.newBuilder(URI("$API/files/$id"))
            .timeout(Duration.ofSeconds(20))
            .header("Authorization", "Bearer $token")
            .DELETE()
            .build()
        val response = client.send(req, HttpResponse.BodyHandlers.ofString())
        when {
            response.statusCode() in 200..299 || response.statusCode() == 404 -> Unit
            else -> throwForStatus(response.statusCode(), response.body())
        }
    }

    private fun executeString(request: HttpRequest): JsonObject {
        val response = client.send(request, HttpResponse.BodyHandlers.ofString())
        if (response.statusCode() in 200..299) {
            return json.parseToJsonElement(response.body()).jsonObject
        }
        throwForStatus(response.statusCode(), response.body())
    }

    private fun throwForStatus(code: Int, body: String): Nothing {
        when (code) {
            401 -> throw Unauthorized()
            in 500..599 -> throw IOException("Google Drive is having trouble (HTTP $code)")
            else -> {
                val msg = runCatching {
                    json.parseToJsonElement(body).jsonObject["error"]
                        ?.jsonObject?.get("message")?.jsonPrimitive?.contentOrNull
                }.getOrNull()
                throw DriveError(code, msg ?: "Google Drive said no (HTTP $code)")
            }
        }
    }

    private fun JsonObject.toDriveFile(): DriveFile? {
        val id = get("id")?.jsonPrimitive?.contentOrNull ?: return null
        return DriveFile(
            id = id,
            name = get("name")?.jsonPrimitive?.contentOrNull.orEmpty(),
            md5 = get("md5Checksum")?.jsonPrimitive?.contentOrNull,
            modifiedAt = get("modifiedTime")?.jsonPrimitive?.contentOrNull.orEmpty(),
            sizeBytes = get("size")?.jsonPrimitive?.longOrNull ?: 0L,
            properties = get("appProperties")?.jsonObject
                ?.mapNotNull { (k, v) -> v.jsonPrimitive.contentOrNull?.let { k to it } }
                ?.toMap()
                .orEmpty(),
        )
    }

    private fun enc(value: String): String = URLEncoder.encode(value, StandardCharsets.UTF_8)
}
