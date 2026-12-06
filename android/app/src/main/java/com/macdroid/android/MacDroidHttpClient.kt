package com.macdroid.android

import java.io.IOException
import java.net.HttpURLConnection
import java.net.URI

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

    private companion object {
        const val CONNECT_TIMEOUT_MILLIS = 5_000
        const val READ_TIMEOUT_MILLIS = 5_000
    }
}
