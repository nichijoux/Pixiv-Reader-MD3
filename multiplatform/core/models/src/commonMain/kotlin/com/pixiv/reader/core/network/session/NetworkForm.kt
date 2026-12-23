package com.pixiv.reader.core.network.session

enum class NetworkProbeTarget {
    API,
    OAUTH,
    IMAGE,
}

enum class NetworkProbeError {
    TIMEOUT,
    CONNECTION_RESET,
    CONNECTION_REFUSED,
    DNS_FAILED,
    TLS_FAILED,
    NETWORK_ERROR,
}

data class NetworkProbeResult(
    val target: NetworkProbeTarget,
    val statusCode: Int? = null,
    val latencyMs: Long = 0L,
    val error: NetworkProbeError? = null,
) {
    val isReachable: Boolean get() = statusCode != null
    val isRejectedByServer: Boolean get() = statusCode == 403
}

data class NetworkForm(
    val imageHost: String = "",
    val proxyMode: String = "system",
    val proxyHost: String = "",
    val proxyPort: String = "",
) {
    val usesExplicitProxy: Boolean get() = proxyMode == "http" || proxyMode == "socks"
}
