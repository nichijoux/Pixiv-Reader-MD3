package com.pixiv.reader.feature.novel.state

import com.pixiv.reader.core.common.model.SeriesRequestGate
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.async
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

@OptIn(ExperimentalCoroutinesApi::class)
class NovelSeriesRequestGateTest {

    @Test
    fun `切换系列后迟到的旧请求不能提交状态`() = runTest {
        val gate = SeriesRequestGate(10L)
        val oldRequest = gate.currentToken()
        val oldResponse = CompletableDeferred<String>()
        var shownSeries: String? = null
        val oldLoad = async {
            val result = oldResponse.await()
            if (gate.isCurrent(oldRequest)) shownSeries = result
        }

        gate.switchTo(20L)
        val currentRequest = gate.currentToken()
        assertFalse(gate.isCurrent(oldRequest))
        assertTrue(gate.isCurrent(currentRequest))
        if (gate.isCurrent(currentRequest)) shownSeries = "series-20"
        oldResponse.complete("series-10")
        oldLoad.await()

        assertEquals("series-20", shownSeries)
    }

    @Test
    fun `同系列重新切入也使旧代次失效`() {
        val gate = SeriesRequestGate(10L)
        val oldRequest = gate.currentToken()

        gate.switchTo(10L)

        assertFalse(gate.isCurrent(oldRequest))
    }
}
