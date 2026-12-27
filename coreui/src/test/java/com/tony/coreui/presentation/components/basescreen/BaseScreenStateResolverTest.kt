package com.tony.coreui.presentation.components.basescreen

import com.tony.coreui.presentation.state.UIError
import com.tony.coreui.presentation.state.UIErrorDisplayMode
import com.tony.coreui.presentation.state.UIState
import com.tony.coreui.presentation.state.UIStatus
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class BaseScreenStateResolverTest {

    @Test
    fun explicitReplacementHidesContentWhileShowingLoadingLayer() {
        val resolvedState = resolveBaseScreenState(
            uiState = UIState(status = UIStatus.LOADING, data = "ready"),
            renderPolicy = BaseScreenRenderPolicy(hideContentOnDefaultLoading = true),
            loadingType = BaseLoadingType.DEFAULT,
            hasEmptyContent = false,
            hasCustomErrorScreen = false
        )

        assertTrue(resolvedState.contentState is BaseScreenContentState.Hidden)
        assertTrue(resolvedState.showLoading)
        assertEquals(BaseScreenErrorPresentation.None, resolvedState.errorPresentation)
    }

    @Test
    fun defaultRefreshRetainsDataAndLeavesWindowOwnershipToHost() {
        val policy = BaseScreenRenderPolicy()
        val resolved = resolveBaseScreenState(
            uiState = UIState(status = UIStatus.LOADING, data = "ready"),
            renderPolicy = policy,
            loadingType = BaseLoadingType.DEFAULT,
            hasEmptyContent = false,
            hasCustomErrorScreen = false
        )

        assertEquals(false, policy.applySystemAppearance)
        assertEquals(BaseScreenContentState.Data("ready"), resolved.contentState)
        assertTrue(resolved.showLoading)
    }

    @Test
    fun overlayLoadingKeepsLatestContentVisible() {
        val resolvedState = resolveBaseScreenState(
            uiState = UIState(status = UIStatus.LOADING, data = "ready"),
            renderPolicy = BaseScreenRenderPolicy(),
            loadingType = BaseLoadingType.OVERLAY,
            hasEmptyContent = false,
            hasCustomErrorScreen = false
        )

        assertEquals("ready", (resolvedState.contentState as BaseScreenContentState.Data).value)
        assertTrue(resolvedState.showLoading)
    }

    @Test
    fun builtInFullScreenErrorHidesContentWhenPolicyDisablesVisibility() {
        val resolvedState = resolveBaseScreenState(
            uiState = UIState(
                status = UIStatus.ERROR,
                data = "ready",
                error = UIError(
                    title = "Oops",
                    message = "Something failed",
                    displayMode = UIErrorDisplayMode.FULL_SCREEN
                )
            ),
            renderPolicy = BaseScreenRenderPolicy(keepContentVisibleOnError = false),
            loadingType = BaseLoadingType.NONE,
            hasEmptyContent = false,
            hasCustomErrorScreen = false
        )

        assertTrue(resolvedState.contentState is BaseScreenContentState.Hidden)
        assertEquals(
            BaseScreenErrorPresentation.BuiltInScreen(
                UIError(
                    title = "Oops",
                    message = "Something failed",
                    displayMode = UIErrorDisplayMode.FULL_SCREEN
                )
            ),
            resolvedState.errorPresentation
        )
    }

    @Test
    fun builtInFullScreenErrorKeepsContentVisibleByDefault() {
        val resolvedState = resolveBaseScreenState(
            uiState = UIState(
                status = UIStatus.ERROR,
                data = "ready",
                error = UIError(
                    title = "Oops",
                    message = "Something failed",
                    displayMode = UIErrorDisplayMode.FULL_SCREEN
                )
            ),
            renderPolicy = BaseScreenRenderPolicy(),
            loadingType = BaseLoadingType.NONE,
            hasEmptyContent = false,
            hasCustomErrorScreen = false
        )

        assertEquals("ready", (resolvedState.contentState as BaseScreenContentState.Data).value)
        assertTrue(resolvedState.errorPresentation is BaseScreenErrorPresentation.BuiltInScreen)
    }

    @Test
    fun suppressedErrorsNeverInvokeTheCustomErrorSlot() {
        val resolvedState = resolveBaseScreenState(
            uiState = UIState<String>(
                status = UIStatus.ERROR,
                error = UIError(
                    title = "Silent",
                    message = "Handled elsewhere",
                    displayMode = UIErrorDisplayMode.NONE
                )
            ),
            renderPolicy = BaseScreenRenderPolicy(),
            loadingType = BaseLoadingType.NONE,
            hasEmptyContent = true,
            hasCustomErrorScreen = true
        )

        assertEquals(BaseScreenContentState.Empty, resolvedState.contentState)
        assertEquals(BaseScreenErrorPresentation.None, resolvedState.errorPresentation)
    }

    @Test
    fun dismissedDialogReturnsToExistingDataEvenWithRetry() {
        val resolved = dismissed(data = "ready", hasDialogRetry = true)
        assertEquals(BaseScreenContentState.Data("ready"), resolved.contentState)
        assertEquals(BaseScreenErrorPresentation.None, resolved.errorPresentation)
    }

    @Test
    fun dismissedDialogWithNoDataKeepsRecoveryAvailable() {
        val error = UIError("Failed", "Offline", retryAction = {})
        assertEquals(BaseScreenErrorPresentation.BuiltInScreen(error), dismissed(error).errorPresentation)
        assertTrue(dismissed(hasDialogRetry = true).errorPresentation is BaseScreenErrorPresentation.BuiltInScreen)
        assertTrue(dismissed(emptySlot = false).errorPresentation is BaseScreenErrorPresentation.BuiltInScreen)
        assertEquals(BaseScreenContentState.Empty, dismissed().contentState)
    }

    private fun dismissed(
        error: UIError = UIError("Failed", "Offline"),
        data: String? = null,
        emptySlot: Boolean = true,
        hasDialogRetry: Boolean = false
    ) = resolveBaseScreenState(
        uiState = UIState(status = UIStatus.ERROR, data = data, error = error, showErrorDialog = false),
        renderPolicy = BaseScreenRenderPolicy(),
        loadingType = BaseLoadingType.DEFAULT,
        hasEmptyContent = emptySlot,
        hasCustomErrorScreen = false,
        hasDialogRetry = hasDialogRetry
    )
}
