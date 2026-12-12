package com.pixiv.reader.core.network.util

import com.google.gson.JsonObject

fun JsonObject.optString(key: String, default: String = ""): String =
    get(key)?.takeIf { !it.isJsonNull }?.asString ?: default

internal fun JsonObject.optStringOrNull(key: String): String? =
    get(key)?.takeIf { it.isJsonPrimitive }?.asString?.takeIf { it.isNotEmpty() }

fun JsonObject.optInt(key: String, default: Int = 0): Int =
    get(key)?.takeIf { !it.isJsonNull }?.asInt ?: default

fun JsonObject.optLong(key: String, default: Long = 0L): Long =
    get(key)?.takeIf { !it.isJsonNull }?.asLong ?: default

fun JsonObject.optBoolean(key: String, default: Boolean = false): Boolean =
    get(key)?.takeIf { !it.isJsonNull }?.asBoolean ?: default
