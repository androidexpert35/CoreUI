package com.tony.coreui.presentation.components.basescreen

import com.tony.coreui.presentation.state.UIError
import com.tony.coreui.presentation.state.UIErrorDisplayMode
import com.tony.coreui.presentation.state.UIState
import com.tony.coreui.presentation.state.UIStatus

/**
 * Fully resolved UI layer state for a single [AppBaseScreen] render pass.
 *
 * @param T the screen data type.
 * @param contentState whether and what to show in the content layer.
 * @param showLoading whether the loading layer should be visible.
 * @param errorPresentation how the error layer should present the current error, if any.
 */
internal data class BaseScreenResolvedState<T>(
    val contentState: BaseScreenContentState<T>,
    val showLoading: Boolean,
    val errorPresentation: BaseScreenErrorPresentation = BaseScreenErrorPresentation.None
)

/** Discriminated state for the content layer of [AppBaseScreen]. */
internal sealed interface BaseScreenContentState<out T> {
    /**
     * Data is available and should be rendered.
     * @param value the current data to display.
     */
    data class Data<T>(val value: T) : BaseScreenContentState<T>

    /** No data is available; an empty-state composable should be shown if one is provided. */
    data object Empty : BaseScreenContentState<Nothing>

    /** The content layer should not be rendered at all. */
    data object Hidden : BaseScreenContentState<Nothing>
}

/** Discriminated state for the error layer of [AppBaseScreen]. */
internal sealed interface BaseScreenErrorPresentation {
    /**
     * A caller-supplied full-screen error composable should be shown.
     * @param error the error to display.
     */
    data class CustomScreen(val error: UIError) : BaseScreenErrorPresentation

    /**
     * The library's default [ErrorScreen] should be shown.
     * @param error the error to display.
     */
    data class BuiltInScreen(val error: UIError) : BaseScreenErrorPresentation

    /**
     * An error dialog (custom or built-in) should be shown.
     * @param error the error to display.
     */
    data class Dialog(val error: UIError) : BaseScreenErrorPresentation

    /** No error presentation is needed. */
    data object None : BaseScreenErrorPresentation
}

/**
 * Derives the three-layer render state for [AppBaseScreen] from the current [UIState].
 *
 * Error presentation is resolved in priority order:
 * 1. [UIErrorDisplayMode.NONE] always leaves presentation to the host.
 * 2. A custom error screen replaces the built-in treatments.
 * 3. A dismissed dialog returns to the data, or to a recovery screen when no data exists.
 *    Without a retry action, prefer the host's empty slot if supplied.
 *
 * Content visibility is then gated by whether the loading or error state should suppress it
 * according to [renderPolicy].
 *
 * @param T the screen data type.
 * @param uiState the current [UIState] to resolve.
 * @param renderPolicy controls visibility behaviour during loading and error states.
 * @param loadingType the active loading indicator type, used to decide content hiding.
 * @param hasEmptyContent whether the caller provided an empty-state composable.
 * @param hasCustomErrorScreen whether the caller provided a custom error-screen composable.
 * @param hasDialogRetry whether the dialog configuration supplies its own retry callback.
 * @return a [BaseScreenResolvedState] describing what each layer should render.
 */
internal fun <T> resolveBaseScreenState(
    uiState: UIState<T>,
    renderPolicy: BaseScreenRenderPolicy,
    loadingType: BaseLoadingType,
    hasEmptyContent: Boolean,
    hasCustomErrorScreen: Boolean,
    hasDialogRetry: Boolean = false
): BaseScreenResolvedState<T> {
    val status = uiState.status
    val data = uiState.data
    val error = uiState.error
    val isLoading = status == UIStatus.LOADING
    val isError = status == UIStatus.ERROR
    val errorPresentation = when {
        !isError || error == null || error.displayMode == UIErrorDisplayMode.NONE ->
            BaseScreenErrorPresentation.None
        hasCustomErrorScreen -> BaseScreenErrorPresentation.CustomScreen(error)
        error.displayMode == UIErrorDisplayMode.FULL_SCREEN ->
            BaseScreenErrorPresentation.BuiltInScreen(error)
        uiState.showErrorDialog -> BaseScreenErrorPresentation.Dialog(error)
        data == null && (hasDialogRetry || error.retryAction != null || !hasEmptyContent) ->
            BaseScreenErrorPresentation.BuiltInScreen(error)
        else -> BaseScreenErrorPresentation.None
    }

    val hideContentForDefaultLoading =
        isLoading &&
            loadingType == BaseLoadingType.DEFAULT &&
            renderPolicy.hideContentOnDefaultLoading
    val hideContentForError =
        (errorPresentation is BaseScreenErrorPresentation.BuiltInScreen ||
            errorPresentation is BaseScreenErrorPresentation.CustomScreen) &&
            !renderPolicy.keepContentVisibleOnError

    val contentState = when {
        data != null && !hideContentForDefaultLoading && !hideContentForError ->
            BaseScreenContentState.Data(data)
        data == null &&
            hasEmptyContent &&
            !isLoading &&
            errorPresentation == BaseScreenErrorPresentation.None ->
            BaseScreenContentState.Empty
        else -> BaseScreenContentState.Hidden
    }

    return BaseScreenResolvedState(
        contentState = contentState,
        showLoading = isLoading && loadingType != BaseLoadingType.NONE,
        errorPresentation = errorPresentation
    )
}
