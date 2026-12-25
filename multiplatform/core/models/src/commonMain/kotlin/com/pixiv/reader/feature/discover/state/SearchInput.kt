package com.pixiv.reader.feature.discover.state

import com.pixiv.reader.core.common.parse.parseNumericId
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.delay
import kotlinx.coroutines.ensureActive

// 由搜索会话持有，离开结果页再回来不重放入参。相同词的下一次明确跳转仍可消费。
class SearchDelivery {
    private var last: Triple<String, SearchType?, Int>? = null

    fun take(query: String?, type: SearchType? = null, sequence: Int = 0): String? {
        val term = query?.trim()?.takeIf { it.isNotEmpty() }
        val next = term?.let { Triple(it, type, sequence) }
        if (last == next) return null
        last = next
        return term
    }
}

/** 切换结果类型和重试沿用提交词，编辑中的草稿只在清空或确认时改变结果归属。 */
data class SearchInput(val draft: String = "", val submitted: String? = null) {
    fun edit(text: String) = if (text.isBlank()) SearchInput() else copy(draft = text)

    fun submit(text: String = draft): SearchInput {
        val word = text.trim()
        return if (word.isEmpty()) this else SearchInput(word, word)
    }

    val changed get() = draft.isNotBlank() && draft.trim() != submitted

    suspend fun suggestions(isLink: Boolean, request: suspend (String) -> List<String>): List<String> {
        val word = draft.trim()
        if (submitted != null || word.isEmpty() || word.length > 80 || isLink ||
            "://" in word || parseNumericId(word) != null) return emptyList()
        delay(300)
        val tags = try {
            request(word)
        } catch (e: CancellationException) {
            throw e
        } catch (_: Exception) {
            emptyList()
        }
        currentCoroutineContext().ensureActive()
        return tags
    }
}
