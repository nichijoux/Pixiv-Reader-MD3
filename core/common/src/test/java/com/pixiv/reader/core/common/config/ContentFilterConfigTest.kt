package com.pixiv.reader.core.common.config

import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class ContentFilterConfigTest {

    @Test
    fun `默认关闭过滤时允许全部作品`() {
        val config = ContentFilterConfig()
        assertFalse(config.isActive)
        assertTrue(config.acceptsWork(isR18 = false, isAi = false))
        assertTrue(config.acceptsWork(isR18 = true, isAi = false))
        assertTrue(config.acceptsWork(isR18 = false, isAi = true))
        assertTrue(config.acceptsWork(isR18 = true, isAi = true))
    }

    @Test
    fun `开启安全模式仅隐藏 R-18 作品`() {
        val config = ContentFilterConfig(hideR18 = true, hideAi = false)
        assertTrue(config.isActive)
        assertTrue(config.acceptsWork(isR18 = false, isAi = false))
        assertTrue(config.acceptsWork(isR18 = false, isAi = true))
        assertFalse(config.acceptsWork(isR18 = true, isAi = false))
        assertFalse(config.acceptsWork(isR18 = true, isAi = true))
    }

    @Test
    fun `开启 AI 过滤仅隐藏 AI 作品`() {
        val config = ContentFilterConfig(hideR18 = false, hideAi = true)
        assertTrue(config.isActive)
        assertTrue(config.acceptsWork(isR18 = false, isAi = false))
        assertTrue(config.acceptsWork(isR18 = true, isAi = false))
        assertFalse(config.acceptsWork(isR18 = false, isAi = true))
        assertFalse(config.acceptsWork(isR18 = true, isAi = true))
    }

    @Test
    fun `同时开启时双重过滤生效`() {
        val config = ContentFilterConfig(hideR18 = true, hideAi = true)
        assertTrue(config.isActive)
        assertTrue(config.acceptsWork(isR18 = false, isAi = false))
        assertFalse(config.acceptsWork(isR18 = true, isAi = false))
        assertFalse(config.acceptsWork(isR18 = false, isAi = true))
        assertFalse(config.acceptsWork(isR18 = true, isAi = true))
    }
}
