package com.macdroid.android

data class MacDroidService(
    val instanceName: String,
    val hostName: String,
    val ipAddress: String,
    val port: Int,
) {
    val id: String
        get() = instanceName
}
