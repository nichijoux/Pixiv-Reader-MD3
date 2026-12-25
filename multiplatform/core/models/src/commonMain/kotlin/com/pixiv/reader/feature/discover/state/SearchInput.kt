package com.pixiv.reader.feature.discover.state

import com.pixiv.reader.core.common.parse.parseNumericId
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.delay
import kotlinx.coroutines.ensureActive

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
