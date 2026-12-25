package com.pixiv.reader.testing

import com.pixiv.reader.core.network.session.NetworkSettings

internal object ConnectionSamples {
    val http = NetworkSettings(
        imageHost = "one.example.org", proxyMode = "http", proxyHost = "localhost", proxyPort = "8080",
    )
    val socks = http.copy(imageHost = "two.example.org", proxyMode = "socks")
}
