package com.pixiv.reader.core.ui.component.detail

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull

class HeroSeedStoreTest {

    @Test
    fun seedWithActivateHeroUpdatesActiveKeyAndConsumesOnce() {
        val key = illustCoverKey(101L)
        val seed = HeroSeed(coverUrl = "https://example.com/101.jpg", aspectRatio = 0.75f)

        HeroSeedStore.seed(key, seed, activateHero = true)

        assertEquals(key, HeroSeedStore.activeKey)
        assertEquals(seed, HeroSeedStore.consume(key))
        assertNull(HeroSeedStore.consume(key))
    }

    @Test fun equalIdsKeepThePreviewTextAndImageOfEachKindUntilConsumed() {
        val illust = HeroSeed("image", 1.5f, "画", "甲")
        val novel = HeroSeed("novel", 0.75f, "书", "乙")
        HeroSeedStore.seed(illustCoverKey(91), illust)
        HeroSeedStore.seed(novelCoverKey(91), novel, activateHero = false)
        assertEquals(novel, HeroSeedStore.consume(novelCoverKey(91)))
        assertEquals(illust, HeroSeedStore.consume(illustCoverKey(91)))
        assertNull(HeroSeedStore.consume(novelCoverKey(91)))
        HeroSeedStore.clear(illustCoverKey(91))
    }

    @Test
    fun seedWithoutActivateHeroPreservesPreviousActiveKey() {
        val firstKey = illustCoverKey(201L)
        val paneKey = novelCoverKey(202L)
        val firstSeed = HeroSeed(coverUrl = "https://example.com/201.jpg", aspectRatio = 1f)
        val paneSeed = HeroSeed(coverUrl = "https://example.com/202.jpg", aspectRatio = 0.75f)

        HeroSeedStore.seed(firstKey, firstSeed, activateHero = true)
        HeroSeedStore.seed(paneKey, paneSeed, activateHero = false)

        assertEquals(firstKey, HeroSeedStore.activeKey)
        assertEquals(paneSeed, HeroSeedStore.consume(paneKey))
        HeroSeedStore.clear(firstKey)
        assertNull(HeroSeedStore.consume(firstKey))
    }
}
