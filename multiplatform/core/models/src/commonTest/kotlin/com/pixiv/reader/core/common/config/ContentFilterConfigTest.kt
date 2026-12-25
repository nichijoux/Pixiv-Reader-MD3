package com.pixiv.reader.core.common.config

import kotlin.test.Test
import kotlin.test.assertFalse
import kotlin.test.assertTrue

class ContentFilterConfigTest {
    @Test fun normalizedTagsIgnoreEmptyLegacySlotsAndDoNotChangeInput() {
        val values = listOf(null, "  ", " BLUE ", "blue", " 夜 ")
        val keys = FeedFilter.normalizedTags(values.asSequence())
        assertTrue(keys == setOf("blue", "夜"))
        assertTrue(values[2] == " BLUE ")
    }

    @Test fun sameMaskRulesForStoredAndNormalizedTagsAndTypedTargets() {
        fun blocked(key: String, id: Long?, tag: String, server: Boolean = false, normalized: Boolean = false) =
            matchesBlock(server, key, id, listOf(tag), setOf("novel:7"), setOf(4L),
                if (normalized) setOf("blue") else listOf(" Blue "), normalized) { it }
        assertFalse(blocked("illust:7", 3, "海"))
        assertTrue(blocked("novel:7", 3, "海"))
        assertTrue(blocked("illust:7", 4, "海"))
        assertTrue(blocked("illust:7", null, "海", server = true))
        assertTrue(blocked("illust:7", null, "BLUE"))
        assertTrue(blocked("illust:7", null, " blue ", normalized = true))
    }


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
