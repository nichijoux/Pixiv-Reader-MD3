package com.pixiv.reader.core.data

import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive

data class DownloadLinks(val workCount: Int, val urls: List<String>)

internal suspend fun <T> resolveOriginalLinks(
    targets: List<T>,
    id: (T) -> Long,
    type: (T) -> String,
    cover: (T) -> String?,
    extract: (T) -> ExportSnapshot,
    fetch: suspend (T) -> List<String?>,
): DownloadLinks {
    val urls = LinkedHashSet<String>()
    val works = HashSet<Long>()
    val fetched = mutableMapOf<Pair<String, Long>, List<String?>>()
    for (entry in targets) {
        currentCoroutineContext().ensureActive()
        if (id(entry) <= 0L || (type(entry) != "illust" && type(entry) != "ugoira")) continue
        val snapshot = try {
            extract(entry)
        } catch (_: RuntimeException) {
            // 解析失败时无法确定是整作还是单页，不能补成整作。
            continue
        }
        val resolved = snapshot.urls.ifEmpty {
            val pages = fetched.getOrPut(type(entry) to id(entry)) {
                try {
                    fetch(entry)
                } catch (e: CancellationException) {
                    throw e
                } catch (_: Exception) {
                    emptyList()
                }
            }
            pages.selectLinks(snapshot.pageIndex)
        }
        if (resolved.isEmpty()) {
            if (snapshot.pageIndex != null) continue
            urls.add(cover(entry)?.takeIf(String::isNotBlank) ?: "https://www.pixiv.net/artworks/${id(entry)}")
        } else {
            urls.addAll(resolved)
        }
        works.add(id(entry))
    }
    return DownloadLinks(works.size, urls.toList())
}

internal data class ExportSnapshot(val pageIndex: Int?, val urls: List<String>)

internal fun List<String?>.selectLinks(pageIndex: Int?): List<String> =
    (if (pageIndex == null) this else listOf(getOrNull(pageIndex)))
        .filterNotNull()
        .filter { it.isNotBlank() && '\n' !in it && '\r' !in it }
