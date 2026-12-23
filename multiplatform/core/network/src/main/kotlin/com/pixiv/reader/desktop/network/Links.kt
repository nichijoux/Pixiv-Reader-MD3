package com.pixiv.reader.desktop.network

import com.pixiv.reader.core.common.parse.PixivUrlParser
import com.pixiv.reader.shared.*

private val readerLink = Regex("""pixiv://reader/([0-9]+)/?""")

fun resolvePixivLink(text: String): Destination? {
    val address = text.trim()
    if (address == "pixiv://downloads" || address == "pixiv://downloads/") return Destination.Downloads
    readerLink.matchEntire(address)?.let { match ->
        val novel = match.groupValues[1].toLongOrNull()?.takeIf { it > 0 } ?: return null
        return Destination.Reader(novel)
    }
    return PixivUrlParser.parse(text)?.destination()
}
