package com.tony.coreui.presentation.components.basescreen

import androidx.activity.ComponentActivity
import androidx.compose.foundation.clickable
import androidx.compose.foundation.focusable
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.size
import androidx.compose.material3.Text
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.click
import androidx.compose.ui.test.junit4.v2.createAndroidComposeRule
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.onRoot
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.test.performTouchInput
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import androidx.core.view.WindowCompat
import androidx.test.espresso.Espresso.pressBack
import com.tony.coreui.R
import com.tony.coreui.presentation.state.UIError
import com.tony.coreui.presentation.state.UIErrorDisplayMode
import com.tony.coreui.presentation.state.UIState
import com.tony.coreui.presentation.state.UIStatus
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test

class AppBaseScreenTest {
    @get:Rule val compose = createAndroidComposeRule<ComponentActivity>()

    @Test
    fun okWithoutDismissCallbackRevealsRetryWhenInitialLoadFailed() {
        var retries = 0
        val state = failure(UIError("Offline", "Try later", retryAction = { retries++ }))
        compose.setContent {
            AppBaseScreen(uiState = state, emptyContent = { Text("Empty") }) { Text(it) }
        }
        val ok = compose.activity.getString(R.string.coreui_action_ok)
        compose.onNodeWithText(ok).performClick()
        compose.onNodeWithText(ok).assertDoesNotExist()
        compose.onNodeWithText("Empty").assertDoesNotExist()
        compose.onNodeWithText(compose.activity.getString(R.string.coreui_action_retry))
            .performScrollTo().performClick()
        compose.runOnIdle { assertEquals(1, retries) }
    }

    @Test
    fun backWithoutDismissCallbackReturnsToExistingData() {
        val state = failure(UIError("Offline", "Try later")).copy(data = "Existing")
        compose.setContent { AppBaseScreen(uiState = state) { Text(it) } }
        compose.onNodeWithText("Offline").assertIsDisplayed()
        pressBack()
        compose.onNodeWithText("Offline").assertDoesNotExist()
        compose.onNodeWithText("Existing").assertIsDisplayed()
    }

    @Test
    fun localRetryKeepsAnIdenticalFailureVisibleOverRetainedData() {
        var retries = 0
        val state = failure(UIError("Offline", "Try later", retryAction = { retries++ }))
            .copy(data = "Existing")
        compose.setContent { AppBaseScreen(uiState = state) { Text(it) } }
        compose.onNodeWithText(compose.activity.getString(R.string.coreui_action_retry))
            .performClick()
        compose.onNodeWithText("Offline").assertIsDisplayed()
        compose.runOnIdle { assertEquals(1, retries) }
    }

    @Test
    fun synchronousRetryFailureRemainsVisibleEvenWithAnIdenticalError() {
        val failure = failure(UIError("Offline", "Try later"))
        var state by mutableStateOf(failure)
        var retries = 0
        compose.setContent {
            AppBaseScreen(
                uiState = state,
                onErrorDialogDismiss = { state = state.copy(showErrorDialog = false) },
                errorDialogConfig = ErrorDialogConfig(
                    onRetry = {
                        assertFalse(state.showErrorDialog)
                        retries++
                        state = failure
                    }
                )
            ) { Text(it) }
        }
        compose.onNodeWithText(compose.activity.getString(R.string.coreui_action_retry))
            .performClick()
        compose.onNodeWithText(compose.activity.getString(R.string.coreui_action_ok))
            .assertIsDisplayed()
        compose.runOnIdle { assertEquals(1, retries) }
    }

    @Test
    fun modalRefreshPreservesCompositionAndBlocksTapsFocusAndSemantics() {
        var status by mutableStateOf(UIStatus.SUCCESS)
        var mode by mutableStateOf(BaseLoadingType.DEFAULT)
        val requester = FocusRequester()
        var focused = false
        var creations = 0
        var taps = 0
        compose.setContent {
            AppBaseScreen(uiState = UIState(status, "Submit"), loadingType = mode) { label ->
                DisposableEffect(Unit) {
                    creations++
                    onDispose { }
                }
                Box(
                    Modifier.fillMaxSize()
                        .focusRequester(requester)
                        .onFocusChanged { focused = it.hasFocus }
                        // A clickable alone only accepts keyboard focus outside touch mode.
                        .focusable()
                        .clickable { taps++ }
                ) { Text(label) }
            }
        }
        compose.runOnIdle { requester.requestFocus() }
        compose.runOnIdle {
            assertTrue(focused)
            status = UIStatus.LOADING
        }
        compose.onNodeWithText("Submit").assertDoesNotExist()
        compose.onRoot().performTouchInput { click() }
        compose.runOnIdle {
            assertFalse(focused)
            assertEquals(0, taps)
            mode = BaseLoadingType.OVERLAY
        }
        compose.onNodeWithText("Submit").assertExists()
        compose.onRoot().performTouchInput { click() }
        compose.runOnIdle {
            assertEquals(1, taps)
            status = UIStatus.SUCCESS
        }
        compose.runOnIdle { assertEquals(1, creations) }
    }

    @Test
    fun progressTextUsesClampedPercentage() {
        var percentage by mutableStateOf(-1)
        compose.setContent { LoadingScreen(progress = percentage) }
        compose.onNodeWithText(compose.activity.getString(R.string.coreui_loading_progress_label, 0))
            .assertExists()
        compose.runOnIdle { percentage = 101 }
        compose.onNodeWithText(compose.activity.getString(R.string.coreui_loading_progress_label, 100))
            .assertExists()
    }

    @Test
    fun wideDialogLabelsAndLargeTextRemainReachableInShortRtlLayout() {
        val actions = listOf("Annulla operazione", "Riprova il caricamento", "Conferma e chiudi")
        compose.setContent {
            CompositionLocalProvider(
                LocalDensity provides Density(LocalDensity.current.density, fontScale = 2f),
                LocalLayoutDirection provides LayoutDirection.Rtl
            ) {
                BaseDialog(
                    modifier = Modifier.size(320.dp, 240.dp),
                    title = "Connessione assente",
                    message = "Verifica la connessione. ".repeat(10),
                    dismissButtonText = actions[0],
                    retryButtonText = actions[1],
                    confirmButtonText = actions[2],
                    onCancel = {},
                    onRetry = {},
                    onConfirm = {},
                    onDismissRequest = {}
                )
            }
        }
        actions.forEach { compose.onNodeWithText(it).performScrollTo().assertIsDisplayed() }
    }

    @Test
    fun fullScreenErrorIsDisposedAfterItsExitAnimation() {
        var state by mutableStateOf(failure(UIError("Failed", "Offline", displayMode = UIErrorDisplayMode.FULL_SCREEN)))
        var disposed = false
        compose.setContent {
            AppBaseScreen(
                uiState = state,
                errorScreen = {
                    DisposableEffect(Unit) { onDispose { disposed = true } }
                    Text(it.title)
                }
            ) { Text(it) }
        }
        compose.onNodeWithText("Failed").assertIsDisplayed()
        compose.mainClock.autoAdvance = false
        compose.runOnIdle { state = UIState(UIStatus.SUCCESS, "Ready") }
        compose.mainClock.advanceTimeBy(64)
        compose.runOnIdle { assertFalse(disposed) }
        compose.mainClock.advanceTimeBy(300)
        compose.runOnIdle { assertTrue(disposed) }
    }

    @Test
    fun overlappingScreensRestoreHostIconContrastAfterOutgoingScreenLeavesFirst() {
        var outgoing by mutableStateOf(true)
        var incoming by mutableStateOf(false)
        val window = compose.activity.window
        val controller = WindowCompat.getInsetsController(window, window.decorView)
        val original = compose.runOnIdle {
            controller.isAppearanceLightStatusBars to controller.isAppearanceLightNavigationBars
        }
        compose.setContent {
            if (outgoing) SystemAppearance(Color.White)
            if (incoming) SystemAppearance(Color.Black)
        }
        compose.runOnIdle {
            assertTrue(controller.isAppearanceLightStatusBars)
            incoming = true
        }
        compose.runOnIdle { outgoing = false }
        compose.runOnIdle {
            assertFalse(controller.isAppearanceLightStatusBars)
            assertFalse(controller.isAppearanceLightNavigationBars)
            incoming = false
        }
        compose.runOnIdle {
            assertEquals(original.first, controller.isAppearanceLightStatusBars)
            assertEquals(original.second, controller.isAppearanceLightNavigationBars)
        }
    }

    @Test
    fun defaultPolicyKeepsBarIconsReadableAndOptOutLeavesThemToHost() {
        var barColor by mutableStateOf(Color.White)
        var lightIcons by mutableStateOf<Boolean?>(null)
        var policy by mutableStateOf(BaseScreenRenderPolicy())
        val window = compose.activity.window
        val controller = WindowCompat.getInsetsController(window, window.decorView)
        // Start from light icons, which are unreadable on the white screen below.
        compose.runOnUiThread {
            controller.isAppearanceLightStatusBars = false
            controller.isAppearanceLightNavigationBars = false
        }
        compose.setContent {
            AppBaseScreen(
                uiState = UIState(status = UIStatus.SUCCESS, data = "Ready"),
                statusBarColor = barColor,
                useLightStatusIcons = lightIcons,
                renderPolicy = policy
            ) { Text(it) }
        }
        compose.runOnIdle {
            assertTrue(controller.isAppearanceLightStatusBars)
            assertTrue(controller.isAppearanceLightNavigationBars)
            lightIcons = true
        }
        compose.runOnIdle {
            assertFalse(controller.isAppearanceLightStatusBars)
            lightIcons = null
            barColor = Color.Black
        }
        compose.runOnIdle {
            assertFalse(controller.isAppearanceLightStatusBars)
            assertFalse(controller.isAppearanceLightNavigationBars)
            barColor = Color.White
            policy = BaseScreenRenderPolicy(applySystemAppearance = false)
        }
        compose.runOnIdle {
            assertFalse(controller.isAppearanceLightStatusBars)
            assertFalse(controller.isAppearanceLightNavigationBars)
        }
    }

    private fun failure(error: UIError) = UIState<String>(
        status = UIStatus.ERROR,
        error = error,
        showErrorDialog = true
    )
}
