package com.pixiv.reader.core.ui.state

import com.pixiv.api.Pageable
import com.pixiv.reader.core.common.model.PageBatch

fun <T> Pageable<T>.pageBatch() = PageBatch(items, nextPageUrl)
