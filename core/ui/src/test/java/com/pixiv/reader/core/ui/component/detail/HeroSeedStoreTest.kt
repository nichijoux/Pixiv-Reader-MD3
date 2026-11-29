package com.pixiv.reader.core.ui.component.detail

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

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
