package com.pixiv.reader.core.network.session

import org.junit.Assert.*
import org.junit.Test

class SiteSessionsTest {
    @Test fun accountChangeInvalidatesBothSitesEvenWithUnchangedValues() {
        val sites = SiteSessions()
        for (site in WebSite.entries) {
            assertEquals(0L, sites.observe(site, 1, "same"))
            assertEquals(1L, sites.observe(site, 2, "same"))
            assertEquals(2L, sites.observe(site, 2, "other"))
            assertEquals(3L, sites.observe(site, 2, "same"))
            assertEquals(4L, sites.observe(site, 2, null))
            assertEquals(4L, sites.observe(site, 2, ""))
        }
    }
}
