package com.tony.coreui.sample

import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.hasTestTag
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onFirst
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.test.espresso.Espresso.pressBack
import com.tony.coreui.sample.app.MainActivity
import org.junit.Rule
import org.junit.Test

/** Checks that published navigation concepts also work together in a real host. */
class SampleFlowTest {
    @get:Rule val compose = createAndroidComposeRule<MainActivity>()

    @Test
    fun artistRefreshAndAlbumRetryKeepPreviouslyLoadedData() {
        compose.onNodeWithTag("sections_toggle").performScrollTo().performClick()
        val albums = hasTestTag("albums_content") and hasText("Night Sky\nAfterglow")
        val artists = hasTestTag("artists_content") and hasText("Mira\nDune")
        compose.waitUntil(10_000) {
            compose.onAllNodes(albums).fetchSemanticsNodes().isNotEmpty() &&
                compose.onAllNodes(artists).fetchSemanticsNodes().isNotEmpty()
        }

        compose.onNodeWithTag("albums_fail").performScrollTo().performClick()
        compose.waitUntil(10_000) {
            compose.onAllNodes(hasTestTag("albums_error")).fetchSemanticsNodes().isNotEmpty()
        }
        compose.onNode(albums).assertExists()
        compose.onNodeWithTag("artists_refresh").performScrollTo().performClick()
        val updatedArtists = hasTestTag("artists_content") and hasText("Dune\nMira")
        compose.waitUntil(10_000) {
            compose.onAllNodes(updatedArtists).fetchSemanticsNodes().isNotEmpty()
        }
        compose.onNodeWithTag("albums_error").assertExists()
        compose.onNode(albums).assertExists()

        compose.activityRule.scenario.recreate()
        compose.waitUntil(10_000) {
            compose.onAllNodes(updatedArtists).fetchSemanticsNodes().isNotEmpty()
        }
        compose.onNodeWithTag("albums_error").assertExists()
        compose.onNode(albums).assertExists()

        compose.onNodeWithTag("albums_retry").performScrollTo().performClick()
        compose.waitUntil(10_000) {
            compose.onAllNodes(hasTestTag("albums_refresh")).fetchSemanticsNodes().isNotEmpty() &&
                compose.onAllNodes(hasTestTag("albums_loading")).fetchSemanticsNodes().isEmpty()
        }
        compose.onNodeWithTag("albums_error").assertDoesNotExist()
        compose.onNode(albums).assertExists()
        compose.onNode(updatedArtists).assertExists()
    }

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
