package com.tony.coreui.sample

import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.onFirst
import androidx.compose.ui.test.performClick
import androidx.test.espresso.Espresso.pressBack
import com.tony.coreui.sample.app.MainActivity
import org.junit.Rule
import org.junit.Test

/** Checks that published navigation concepts also work together in a real host. */
class SampleFlowTest {
    @get:Rule val compose = createAndroidComposeRule<MainActivity>()

    @Test
    fun openAlbumAndReturnToLibrary() {
        val album = hasText(compose.activity.getString(R.string.sample_library_open_album))
        val detail = hasText(compose.activity.getString(R.string.sample_detail_title))
        compose.waitUntil(10_000) { compose.onAllNodes(album).fetchSemanticsNodes().isNotEmpty() }
        compose.onAllNodes(album).onFirst().performClick()
        compose.waitUntil(10_000) { compose.onAllNodes(detail).fetchSemanticsNodes().isNotEmpty() }
        compose.waitForIdle()
        pressBack()
        compose.waitUntil(10_000) { compose.onAllNodes(album).fetchSemanticsNodes().isNotEmpty() }
    }
}
