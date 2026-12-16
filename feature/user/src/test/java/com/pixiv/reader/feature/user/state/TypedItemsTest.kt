package com.pixiv.reader.feature.user.state

import com.pixiv.reader.core.database.entity.BrowseHistoryEntity
import com.pixiv.reader.core.database.entity.ReadLaterEntity
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.collect
import kotlinx.coroutines.launch
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.UnconfinedTestDispatcher
import kotlinx.coroutines.test.advanceTimeBy
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertSame
import org.junit.Assert.assertTrue
import org.junit.Test

@OptIn(ExperimentalCoroutinesApi::class)
class TypedItemsTest {
    @Test
    fun `历史三页同时订阅时延迟发射的小说页不会复用插画或用户 ID`() = runTest {
        val types = HistoryFilter.entries.map { it.targetType }
        val inputs = types.associateWith { MutableSharedFlow<List<BrowseHistoryEntity>>() }
        val observations = mutableListOf<String>()
        val cache = TypedItems(backgroundScope) { type ->
            observations += type
            inputs.getValue(type)
        }
        val pages = types.associateWith(cache::forType)
        pages.values.forEach { watch(it) }
        runCurrent()
        val illust = BrowseHistoryEntity(targetType = "illust", targetId = 101L)
        val user = BrowseHistoryEntity(targetType = "user", targetId = 303L)
        inputs.getValue("illust").emit(listOf(illust))
        inputs.getValue("user").emit(listOf(user))
        runCurrent()
        assertTrue(pages.getValue("novel").value.isEmpty())

        val novel = BrowseHistoryEntity(targetType = "novel", targetId = 202L)
        inputs.getValue("novel").emit(listOf(novel))
        runCurrent()
        assertEquals(listOf(illust), pages.getValue("illust").value)
        assertEquals(listOf(novel), pages.getValue("novel").value)
        assertEquals(listOf(user), pages.getValue("user").value)
        assertSame(pages.getValue("illust"), cache.forType("illust"))
        assertEquals(types, observations)
    }

    @Test
    fun `稍后再看新页面首个 DAO 结果到达前保持本类型空列表`() = runTest {
        val inputs = listOf("illust", "novel").associateWith { MutableSharedFlow<List<ReadLaterEntity>>() }
        val cache = TypedItems(backgroundScope) { type -> inputs.getValue(type) }
        val illustPage = cache.forType("illust")
        watch(illustPage)
        runCurrent()
        val illust = ReadLaterEntity(targetType = "illust", targetId = 101L)
        inputs.getValue("illust").emit(listOf(illust))
        runCurrent()

        val novelPage = cache.forType("novel")
        watch(novelPage)
        runCurrent()
        assertTrue(novelPage.value.isEmpty())
        val novel = ReadLaterEntity(targetType = "novel", targetId = 202L)
        inputs.getValue("novel").emit(listOf(novel))
        runCurrent()
        assertEquals(listOf(illust), illustPage.value)
        assertEquals(listOf(novel), novelPage.value)
        assertSame(novelPage, cache.forType("novel"))
    }

    @Test
    fun `离页超过订阅保留时间再返回仍复用自身流并恢复最新数据`() = runTest {
        val inputs = mapOf("illust" to MutableStateFlow(listOf(101L)), "novel" to MutableStateFlow(listOf(202L)))
        val observations = mutableListOf<String>()
        val cache = TypedItems(backgroundScope) { type ->
            observations += type
            inputs.getValue(type)
        }
        val illustPage = cache.forType("illust")
        val subscription = watch(illustPage)
        runCurrent()
        assertEquals(listOf(101L), illustPage.value)
        subscription.cancel()
        advanceTimeBy(5_001)
        runCurrent()
        inputs.getValue("illust").value = listOf(303L)
        val novelPage = cache.forType("novel")
        watch(novelPage)
        assertSame(illustPage, cache.forType("illust"))
        watch(cache.forType("illust"))
        runCurrent()

        assertEquals(listOf(303L), illustPage.value)
        assertEquals(listOf(202L), novelPage.value)
        assertEquals(listOf("illust", "novel"), observations)
    }

    @Test
    fun `恢复历史详情时忽略初始空列表和同一作品换行置顶`() = runTest {
        val page = MutableStateFlow(emptyList<BrowseHistoryEntity>())
        val removed = backgroundScope.launch(UnconfinedTestDispatcher(testScheduler)) {
            page.awaitRemovalOf(101L, BrowseHistoryEntity::targetId)
        }
        assertTrue(removed.isActive)
        val work = BrowseHistoryEntity(id = 5L, targetType = "illust", targetId = 101L)
        val other = work.copy(id = 6L, targetId = 202L)
        page.value = listOf(other, work)
        page.value = listOf(work.copy(id = 7L), other)
        assertTrue(removed.isActive)
        page.value = listOf(other)
        assertTrue(removed.isCompleted)
    }

    @Test
    fun `稍后再看移除其他项不关闭详情直到最后一条选中作品被移除`() = runTest {
        val novel = ReadLaterEntity(targetType = "novel", targetId = 101L)
        val page = MutableStateFlow(listOf(novel, novel.copy(targetId = 202L)))
        val removed = backgroundScope.launch(UnconfinedTestDispatcher(testScheduler)) {
            page.awaitRemovalOf(101L, ReadLaterEntity::targetId)
        }
        page.value = listOf(novel)
        assertTrue(removed.isActive)
        page.value = emptyList()
        assertTrue(removed.isCompleted)
    }

    private fun <T> TestScope.watch(state: StateFlow<List<T>>) =
        backgroundScope.launch(UnconfinedTestDispatcher(testScheduler)) { state.collect {} }
}
