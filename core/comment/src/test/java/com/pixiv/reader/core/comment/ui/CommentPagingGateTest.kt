package com.pixiv.reader.core.comment.ui

import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class CommentPagingGateTest {
    @Test
    fun `首页全被过滤后加载结束会补拉`() {
        val gate = CommentPagingGate()
        assertFalse(gate.request(loading = true, rawCount = 0))
        assertTrue(gate.request(rawCount = 30))
    }

    @Test
    fun `续页全被过滤后按原始数量推进再次补拉`() {
        val gate = CommentPagingGate()
        assertTrue(gate.request(rawCount = 30))
        assertFalse(gate.request(loadingMore = true, rawCount = 30))
        assertTrue(gate.request(rawCount = 60))
        assertFalse(gate.request(rawCount = 60))
    }

    @Test
    fun `连续过滤空页达到上限停止且手动续页后可以继续`() {
        val gate = CommentPagingGate(maxAutoPages = 3)
        for (count in listOf(30, 60, 90)) assertTrue(gate.request(rawCount = count))
        assertFalse(gate.request(rawCount = 120))
        gate.onManualLoad(rawCount = 120, shownCount = 0)
        assertFalse(gate.request(rawCount = 120))
        assertTrue(gate.request(rawCount = 150))
    }

    @Test
    fun `加载失败停止自动请求直到明确重试有新结果`() {
        val gate = CommentPagingGate()
        assertTrue(gate.request(rawCount = 30))
        assertFalse(gate.request(error = "failed", rawCount = 30))
        assertFalse(gate.request(error = "failed", rawCount = 60))
        gate.onManualLoad(rawCount = 30, shownCount = 0)
        assertFalse(gate.request(loadingMore = true, rawCount = 30))
        assertTrue(gate.request(rawCount = 60))
    }

    @Test
    fun `去重后没有数量增长和空响应均不会自动循环`() {
        for (count in listOf(0, 30)) {
            val gate = CommentPagingGate()
            assertTrue(gate.request(rawCount = count))
            assertFalse(gate.request(loadingMore = true, rawCount = count))
            repeat(5) { assertFalse(gate.request(rawCount = count)) }
        }
    }

    @Test
    fun `有可见增长时重置连续空页预算`() {
        val gate = CommentPagingGate(maxAutoPages = 2)
        assertTrue(gate.request(rawCount = 30))
        assertTrue(gate.request(rawCount = 60))
        assertTrue(gate.request(rawCount = 90, shownCount = 5))
        assertTrue(gate.request(rawCount = 120, shownCount = 5))
        assertFalse(gate.request(rawCount = 150, shownCount = 5))
    }

    @Test
    fun `不在底部或没有更多时不请求且刷新会重置旧门槛`() {
        val gate = CommentPagingGate(maxAutoPages = 1)
        assertFalse(gate.request(nearEnd = false, rawCount = 30))
        assertFalse(gate.request(hasMore = false, rawCount = 30))
        assertTrue(gate.request(rawCount = 30))
        assertFalse(gate.request(rawCount = 60))
        assertFalse(gate.request(loading = true, rawCount = 0))
        assertTrue(gate.request(rawCount = 30))
    }

    private fun CommentPagingGate.request(
        nearEnd: Boolean = true,
        loading: Boolean = false,
        loadingMore: Boolean = false,
        hasMore: Boolean = true,
        error: String? = null,
        rawCount: Int,
        shownCount: Int = 0,
    ) = shouldLoad(nearEnd, loading, loadingMore, hasMore, error, rawCount, shownCount)
}
