package com.pixiv.reader.core.network.session

internal fun webSessionToken(cookie: String): String? =
    cookie
        .split(';')
        .map { it.trim() }
        .firstOrNull { it.startsWith("csrf_token=") }
        ?.substringAfter('=')
