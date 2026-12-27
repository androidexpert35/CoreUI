package com.tony.coreui.sample

import com.tony.coreui.presentation.navigation.route.with
import com.tony.coreui.sample.presentation.navigation.SampleRoutes
import org.junit.Assert.assertEquals
import org.junit.Test

class SampleRoutesTest {
    @Test
    fun omittedFiltersAndSectionsUseTheExpectedWireNames() {
        assertEquals("library?filter=ALL", SampleRoutes.library.createRoute())
        assertEquals(
            "album/42?section=OVERVIEW",
            SampleRoutes.detail.createRoute(SampleRoutes.albumId with 42L)
        )
    }
}
