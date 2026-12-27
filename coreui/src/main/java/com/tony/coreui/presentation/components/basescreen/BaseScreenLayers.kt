package com.tony.coreui.presentation.components.basescreen

import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.focusGroup
import androidx.compose.foundation.layout.Box
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.focusProperties
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.input.pointer.PointerEventPass
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.window.DialogProperties
import com.tony.coreui.R
import com.tony.coreui.presentation.state.UIError
import com.tony.coreui.presentation.state.UIErrorDisplayMode
import com.tony.coreui.presentation.state.UIState

private const val EnterAnimationDurationMillis = 220
private const val ExitAnimationDurationMillis = 150

/** Retain the subtree's state, but exclude it from input and accessibility while covered. */
@Composable
private fun ScreenLayer(blocked: Boolean, content: @Composable () -> Unit) {
    val focusManager = LocalFocusManager.current
    var hasFocus by remember { mutableStateOf(false) }
    if (blocked && hasFocus) {
        LaunchedEffect(focusManager) { focusManager.clearFocus(force = true) }
    }

    val barrier = if (blocked) {
        Modifier
            .clearAndSetSemantics { }
            .pointerInput(Unit) {
                awaitPointerEventScope {
                    while (true) {
                        awaitPointerEvent(PointerEventPass.Initial).changes.forEach { it.consume() }
                    }
                }
            }
    } else {
        Modifier
    }
    Box(
        modifier = barrier
            .onFocusChanged { hasFocus = it.hasFocus }
            .focusProperties { if (blocked) onEnter = { cancelFocusChange() } }
            .focusGroup()
    ) {
        content()
    }
}

/**
 * Renders the content layer of [AppBaseScreen].
 *
 * Delegates to [contentWithState] when both data and [UIState] context are needed, to [content]
 * for data-only rendering, or to [emptyContent] when no data is available and an empty-state
 * composable has been provided. Renders nothing when the state is [BaseScreenContentState.Hidden].
 *
 * @param T the screen data type.
 * @param resolvedState the pre-computed layer state produced by [resolveBaseScreenState].
 * @param uiState the current full [UIState], forwarded to [contentWithState].
 * @param modalLoading whether the loading layer blocks the content underneath.
 * @param emptyContent optional composable shown while [BaseScreenContentState.Empty].
 * @param contentWithState optional composable for rendering data alongside the full [UIState].
 * @param content primary composable for rendering data without [UIState] access.
 */
@Composable
internal fun <T> BaseScreenContentLayer(
    resolvedState: BaseScreenResolvedState<T>,
    uiState: UIState<T>,
    modalLoading: Boolean,
    emptyContent: (@Composable () -> Unit)?,
    contentWithState: (@Composable (T, UIState<T>) -> Unit)?,
    content: @Composable (T) -> Unit
) {
    val covered = resolvedState.errorPresentation is BaseScreenErrorPresentation.BuiltInScreen ||
        resolvedState.errorPresentation is BaseScreenErrorPresentation.CustomScreen
    ScreenLayer(blocked = modalLoading || covered) {
        when (val contentState = resolvedState.contentState) {
            is BaseScreenContentState.Data ->
                contentWithState?.invoke(contentState.value, uiState) ?: content(contentState.value)
            BaseScreenContentState.Empty -> emptyContent?.invoke()
            BaseScreenContentState.Hidden -> Unit
        }
    }
}

/**
 * Renders the loading layer of [AppBaseScreen] with an enter/exit fade animation.
 *
 * A custom [loadingScreen], when provided, takes full precedence over the built-in options.
 * For [BaseLoadingType.OVERLAY] the built-in [LoadingScreen] is rendered with a scrim tint.
 * [BaseLoadingType.NONE] suppresses all output even when [showLoading] is `true`.
 *
 * @param showLoading whether the loading layer is currently active.
 * @param loadingType the built-in loading style to use when no custom screen is provided.
 * @param loadingScreen optional composable that replaces the built-in loading UI entirely.
 */
@Composable
internal fun BaseScreenLoadingLayer(
    showLoading: Boolean,
    loadingType: BaseLoadingType,
    loadingScreen: (@Composable () -> Unit)?
) {
    AnimatedVisibility(
        visible = showLoading,
        enter = fadeIn(animationSpec = tween(durationMillis = EnterAnimationDurationMillis)),
        exit = fadeOut(animationSpec = tween(durationMillis = ExitAnimationDurationMillis))
    ) {
        if (loadingScreen != null) {
            loadingScreen()
        } else {
            when (loadingType) {
                BaseLoadingType.DEFAULT -> LoadingScreen()
                BaseLoadingType.OVERLAY -> LoadingScreen(
                    backgroundColor = MaterialTheme.colorScheme.scrim.copy(alpha = 0.55f)
                )
                BaseLoadingType.NONE -> Unit
            }
        }
    }
}

/**
 * Renders the error presentation layer of [AppBaseScreen].
 *
 * The exact presentation depends on [errorPresentation]:
 * - [BaseScreenErrorPresentation.CustomScreen] — calls the caller-supplied [errorScreen].
 * - [BaseScreenErrorPresentation.BuiltInScreen] — renders the library's default [ErrorScreen].
 * - [BaseScreenErrorPresentation.Dialog] — shows [errorDialog] if provided, otherwise falls back
 *   to the built-in [BaseDialog].
 * - [BaseScreenErrorPresentation.None] — renders nothing.
 *
 * @param errorPresentation the resolved error layer state.
 * @param errorDialogConfig configuration applied to the built-in dialog, including button labels
 * and callbacks.
 * @param dialogProperties [DialogProperties] forwarded to the built-in dialog.
 * @param errorDialog optional composable for a fully custom error dialog.
 * @param errorScreen optional composable for a fully custom full-screen error layout.
 * @param onErrorDialogDismiss callback invoked when the dialog is dismissed via any action.
 */
@Composable
internal fun BaseScreenErrorLayer(
    errorPresentation: BaseScreenErrorPresentation,
    errorDialogConfig: ErrorDialogConfig,
    dialogProperties: DialogProperties,
    errorDialog: (@Composable (UIError, () -> Unit) -> Unit)?,
    errorScreen: (@Composable (UIError) -> Unit)?,
    onErrorDialogDismiss: () -> Unit
) {
    // Keep the transition alive across state changes. A dialog owns its own window and must
    // disappear immediately, so only full-screen treatments participate in this crossfade.
    val screen = when (errorPresentation) {
        is BaseScreenErrorPresentation.CustomScreen,
        is BaseScreenErrorPresentation.BuiltInScreen -> errorPresentation
        else -> BaseScreenErrorPresentation.None
    }
    AnimatedContent(
        targetState = screen,
        contentKey = { it::class },
        transitionSpec = {
            fadeIn(tween(EnterAnimationDurationMillis)) togetherWith
                fadeOut(tween(ExitAnimationDurationMillis)) using null
        },
        label = "CoreUI error"
    ) { visible ->
        ScreenLayer(blocked = visible != screen) {
            when (visible) {
                is BaseScreenErrorPresentation.CustomScreen -> errorScreen?.invoke(visible.error)
                is BaseScreenErrorPresentation.BuiltInScreen -> {
                    val error = visible.error
                    val recovery = error.displayMode == UIErrorDisplayMode.DIALOG
                    val retry = if (recovery) {
                        errorDialogConfig.onRetry ?: error.retryAction
                    } else {
                        error.retryAction
                    }
                    ErrorScreen(
                        title = error.title,
                        description = error.message,
                        primaryButtonText = if (recovery) errorDialogConfig.retryButtonText
                            ?: stringResource(R.string.coreui_action_retry)
                        else stringResource(R.string.coreui_action_retry),
                        onPrimaryButtonClick = retry
                    )
                }
                else -> Unit
            }
        }
    }

    if (errorPresentation is BaseScreenErrorPresentation.Dialog) {
        val dismissErrorDialog = {
            onErrorDialogDismiss()
            errorDialogConfig.onDismissRequest?.invoke()
            Unit
        }

        if (errorDialog != null) {
            errorDialog(errorPresentation.error, dismissErrorDialog)
        } else {
            BaseDialog(
                title = errorPresentation.error.title,
                message = errorPresentation.error.message,
                confirmButtonText = errorDialogConfig.confirmButtonText
                    ?: stringResource(R.string.coreui_action_ok),
                retryButtonText = errorDialogConfig.retryButtonText
                    ?: stringResource(R.string.coreui_action_retry),
                dismissButtonText = errorDialogConfig.dismissButtonText,
                onConfirm = errorDialogConfig.onConfirm,
                onRetry = errorDialogConfig.onRetry ?: errorPresentation.error.retryAction,
                onCancel = errorDialogConfig.onCancel,
                onDismissRequest = dismissErrorDialog,
                properties = dialogProperties
            )
        }
    }
}
