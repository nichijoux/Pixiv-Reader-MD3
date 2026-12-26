package com.pixiv.reader.core.data

import com.pixiv.reader.core.common.download.DownloadTarget
import com.pixiv.reader.core.common.download.checkedPage
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive

data class DownloadLinks(val workCount: Int, val urls: List<String>) {
    fun text() = urls.joinToString("\n")
}

class ExportSnapshot(
    val target: DownloadTarget,
    val pageCount: Int,
    val originals: List<String?>,
    val cover: String?,
) {
    init {
        require(target.supported && (target.type == "illust" || target.type == "ugoira"))
        require(pageCount >= 0)
    }

    val pageIndex = checkedPage(target.scope, null)?.also { require(pageCount == 0 || it < pageCount) }
}

private fun String?.link(): String? {
    if (this == null || !startsWith("https://", ignoreCase = true)) return null
    if (any { it.isWhitespace() || it.isISOControl() || it == '\\' }) return null
    val host = substring(8).substringBefore('/').substringBefore('?').substringBefore('#')
    return takeIf { host.isNotEmpty() && '@' !in host }
}

suspend fun <T> resolveOriginalLinks(
    targets: List<T>,
    current: () -> Boolean = { true },
    extract: (T) -> ExportSnapshot,
    fetch: suspend (T) -> List<String?>,
): DownloadLinks {
    val urls = LinkedHashSet<String>()
    val works = HashSet<Long>()
    val fetched = mutableMapOf<Pair<String, Long>, List<String?>>()
    val context = currentCoroutineContext()
    fun checkOwner() {
        context.ensureActive()
        if (!current()) throw CancellationException("Download source changed")
    }
    for (entry in targets) {
        checkOwner()
        val snapshot = try {
            extract(entry)
        } catch (_: RuntimeException) {
            // 解析失败时无法确定是整作还是单页，不能补成整作。
            continue
        }
        val key = snapshot.target
        suspend fun originals() = fetched.getOrPut(key.type to key.id) {
            checkOwner()
            val pages = try {
                fetch(entry).map { it.link() }
            } catch (e: CancellationException) {
                throw e
            } catch (_: Exception) {
                emptyList()
            }
            checkOwner()
            pages
        }
        val page = snapshot.pageIndex
        val saved = snapshot.originals
        val aligned = saved.size == snapshot.pageCount
        val resolved = when {
            // 动图卡片中的静态首图不能替代原始帧压缩包。
            key.type == "ugoira" -> originals().filterNotNull()
            page != null -> {
                // 旧快照曾压缩掉缺失页。下标不可靠时只从详情取这一页。
                val url = if (aligned) saved.getOrNull(page).link() else null
                listOfNotNull(url ?: originals().getOrNull(page))
            }
            else -> {
                val local = saved.map { it.link() }
                if (local.isNotEmpty() && (aligned || snapshot.pageCount == 0) && null !in local) {
                    local.filterNotNull()
                } else {
                    val remote = originals()
                    if (aligned && local.isNotEmpty()) {
                        local.mapIndexedNotNull { i, url -> url ?: remote.getOrNull(i) }
                    } else {
                        remote.filterNotNull().ifEmpty { local.filterNotNull() }
                    }
                }
            }
        }
        if (resolved.isEmpty()) {
            if (page != null) continue
            urls.add(snapshot.cover.link() ?: "https://www.pixiv.net/artworks/${key.id}")
        } else {
            urls.addAll(resolved)
        }
        works.add(key.id)
    }
    checkOwner()
    return DownloadLinks(works.size, urls.toList())
}
