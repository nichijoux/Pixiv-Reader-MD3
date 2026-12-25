package com.pixiv.reader.desktop.network

import com.pixiv.reader.core.common.parse.PixivUrlParser
import com.pixiv.reader.shared.*

fun resolvePixivLink(text: String): Destination? = PixivUrlParser.target(text)?.destination()
