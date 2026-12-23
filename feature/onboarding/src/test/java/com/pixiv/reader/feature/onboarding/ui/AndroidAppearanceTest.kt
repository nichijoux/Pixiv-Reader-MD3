package com.pixiv.reader.feature.onboarding.ui

import org.junit.Assert.assertEquals
import org.junit.Test

class AndroidAppearanceTest {
    @Test
    fun `本地预览图资源 URI 格式符合 Coil ResourceUriFetcher 契约`() {
        assertEquals(
            "android.resource://com.pixiv.reader/2131230890",
            localDrawableResourceUri("com.pixiv.reader", 2131230890),
        )
    }
}
