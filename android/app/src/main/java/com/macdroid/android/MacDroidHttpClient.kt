package com.macdroid.android

import java.io.IOException
import java.io.InputStream
import java.io.OutputStream
import java.net.HttpURLConnection
import java.net.URI
import java.net.URLEncoder
import java.nio.charset.StandardCharsets
import org.json.JSONArray
import org.json.JSONObject

class MacDroidHttpClient {
    @Throws(IOException::class)
    fun checkConnection(service: MacDroidService): String {
        val url = URI(
            "http",
            null,
            service.ipAddress,
            service.port,
            "/",
            null,
            null,
        ).toURL()
        val connection = url.openConnection() as HttpURLConnection
        connection.connectTimeout = CONNECT_TIMEOUT_MILLIS
        connection.readTimeout = READ_TIMEOUT_MILLIS
        connection.requestMethod = "GET"

        try {
            val statusCode = connection.responseCode
            val responseStream = if (statusCode in 200..299) {
                connection.inputStream
            } else {
                connection.errorStream
            }
            val body = responseStream?.bufferedReader()?.use { it.readText() }.orEmpty()
            if (statusCode !in 200..299) {
                throw IOException("MacDroid returned HTTP $statusCode: $body")
            }
            return body
        } finally {
            connection.disconnect()
        }
    }

    fun getDevice(service: MacDroidService): JSONObject =
        requestJson(service, "GET", "/api/v1/device")

    fun requestPairing(
        service: MacDroidService,
        deviceId: String,
        deviceName: String,
    ): JSONObject {
        val body = JSONObject()
            .put("device_id", deviceId)
            .put("device_name", deviceName)
        return requestJson(service, "POST", "/api/v1/pair/request", body)
    }

    fun getPairingStatus(
        service: MacDroidService,
        requestId: String,
        pollSecret: String,
    ): JSONObject =
        requestJson(
            service,
            "GET",
            "/api/v1/pair/status?request_id=${
                URLEncoder.encode(requestId, StandardCharsets.UTF_8.name())
            }",
            headers = mapOf("X-Pairing-Secret" to pollSecret),
        )

    fun acknowledgePairing(
        service: MacDroidService,
        requestId: String,
        pollSecret: String,
    ): JSONObject =
        requestJson(
            service,
            "POST",
            "/api/v1/pair/ack",
            JSONObject().put("request_id", requestId),
            headers = mapOf("X-Pairing-Secret" to pollSecret),
        )

    fun getStatus(service: MacDroidService, token: String): JSONObject =
        requestJson(service, "GET", "/api/v1/status", token = token)

    fun listFiles(service: MacDroidService, token: String): JSONArray =
        requestJson(service, "GET", "/api/v1/files", token = token).getJSONArray("files")

    fun uploadFile(
        service: MacDroidService,
        token: String,
        filename: String,
        input: InputStream,
        onProgress: (bytesSent: Long, totalBytes: Long) -> Unit = { _, _ -> },
    ): JSONObject {
        val boundary = "MacDroid-" + System.nanoTime().toString()
        val url = baseUrl(service, "/api/v1/files/upload")
        val connection = url.openConnection() as HttpURLConnection
        connection.connectTimeout = CONNECT_TIMEOUT_MILLIS
        connection.readTimeout = 120_000
        connection.requestMethod = "POST"
        connection.doOutput = true
        connection.setRequestProperty("Authorization", "Bearer $token")
        connection.setRequestProperty(
            "Content-Type",
            "multipart/form-data; boundary=$boundary",
        )
        val prefix =
            "--$boundary\r\n" +
                "Content-Disposition: form-data; name=\"file\"; filename=\"${
                    filename.replace("\"", "_")
                }\"\r\n" +
                "Content-Type: application/octet-stream\r\n\r\n"
        val suffix = "\r\n--$boundary--\r\n"
        val prefixBytes = prefix.toByteArray(StandardCharsets.UTF_8)
        val suffixBytes = suffix.toByteArray(StandardCharsets.UTF_8)

        try {
            val buffer = ByteArray(1024 * 256)
            var sent = 0L
            val output = connection.outputStream
            output.write(prefixBytes)
            sent += prefixBytes.size
            var read: Int
            while (input.read(buffer).also { read = it } >= 0) {
                if (read == 0) continue
                output.write(buffer, 0, read)
                sent += read
                onProgress(sent, -1)
            }
            output.write(suffixBytes)
            output.flush()
            val status = connection.responseCode
            val stream = if (status in 200..299) connection.inputStream else connection.errorStream
            val body = stream?.bufferedReader()?.use { it.readText() }.orEmpty()
            if (status !in 200..299) throw IOException("Upload failed: HTTP $status $body")
            return JSONObject(body)
        } finally {
            input.close()
            connection.disconnect()
        }
    }

    fun downloadFile(
        service: MacDroidService,
        token: String,
        filename: String,
        output: OutputStream,
        onProgress: (bytesRead: Long, totalBytes: Long) -> Unit = { _, _ -> },
    ) {
        val encoded = filename.replace(" ", "%20")
        val url = baseUrl(service, "/api/v1/files/download/$encoded")
        val connection = url.openConnection() as HttpURLConnection
        connection.connectTimeout = CONNECT_TIMEOUT_MILLIS
        connection.readTimeout = 120_000
        connection.requestMethod = "GET"
        connection.setRequestProperty("Authorization", "Bearer $token")
        try {
            val status = connection.responseCode
            if (status !in 200..299) {
                val body = connection.errorStream?.bufferedReader()?.use { it.readText() }.orEmpty()
                throw IOException("Download failed: HTTP $status $body")
            }
            val total = connection.contentLengthLong
            connection.inputStream.use { input ->
                val buffer = ByteArray(1024 * 256)
                var received = 0L
                var read: Int
                while (input.read(buffer).also { read = it } >= 0) {
                    if (read == 0) continue
                    output.write(buffer, 0, read)
                    received += read
                    onProgress(received, total)
                }
                output.flush()
            }
        } finally {
            output.close()
            connection.disconnect()
        }
    }

    fun deleteFile(service: MacDroidService, token: String, filename: String): JSONObject =
        requestJson(
            service,
            "DELETE",
            "/api/v1/files/" + filename.replace(" ", "%20"),
            token = token,
        )

    fun getClipboard(service: MacDroidService, token: String): JSONObject =
        requestJson(service, "GET", "/api/v1/clipboard", token = token)

    fun updateClipboard(
        service: MacDroidService,
        token: String,
        changeId: String,
        content: String,
        originDeviceId: String,
    ): JSONObject {
        val body = JSONObject()
            .put("change_id", changeId)
            .put("content", content)
            .put("content_type", "text/plain")
            .put("origin_device_id", originDeviceId)
        return requestJson(service, "PUT", "/api/v1/clipboard", body, token)
    }

    private fun requestJson(
        service: MacDroidService,
        method: String,
        path: String,
        body: JSONObject? = null,
        token: String? = null,
        headers: Map<String, String> = emptyMap(),
    ): JSONObject {
        val connection = baseUrl(service, path).openConnection() as HttpURLConnection
        connection.connectTimeout = CONNECT_TIMEOUT_MILLIS
        connection.readTimeout = READ_TIMEOUT_MILLIS
        connection.requestMethod = method
        token?.let { connection.setRequestProperty("Authorization", "Bearer $it") }
        headers.forEach { (name, value) -> connection.setRequestProperty(name, value) }
        if (body != null) {
            connection.doOutput = true
            connection.setRequestProperty("Content-Type", "application/json")
            connection.outputStream.use {
                it.write(body.toString().toByteArray(StandardCharsets.UTF_8))
            }
        }
        val status = connection.responseCode
        val stream = if (status in 200..299) connection.inputStream else connection.errorStream
        val response = stream?.bufferedReader()?.use { it.readText() }.orEmpty()
        connection.disconnect()
        if (status !in 200..299) throw IOException("MacDroid returned HTTP $status: $response")
        return JSONObject(response)
    }

    private fun baseUrl(service: MacDroidService, path: String): java.net.URL {
        val querySeparator = path.indexOf('?')
        val pathPart = if (querySeparator >= 0) path.substring(0, querySeparator) else path
        val query = if (querySeparator >= 0) path.substring(querySeparator + 1) else null
        return URI(
            "http",
            null,
            service.ipAddress,
            service.port,
            pathPart,
            query,
            null,
        ).toURL()
    }

    private companion object {
        const val CONNECT_TIMEOUT_MILLIS = 5_000
        const val READ_TIMEOUT_MILLIS = 5_000
    }
}
