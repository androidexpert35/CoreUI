package com.tony.coreui.presentation.components.basescreen

/**
 * Rendering policy for [AppBaseScreen].
 *
 * The host owns the window by default. Refreshes retain the content's composition and scroll
 * position as long as the state still carries data.
 *
 * @param applySystemAppearance when `true`, [SystemAppearance] is applied automatically.
 * @param hideContentOnDefaultLoading when `true`, [BaseLoadingType.DEFAULT] replaces content while
 * loading.
 * @param keepContentVisibleOnError when `true`, the latest rendered content remains underneath
 * full-screen error treatments when data is available.
 */
data class BaseScreenRenderPolicy(
    val applySystemAppearance: Boolean = false,
    val hideContentOnDefaultLoading: Boolean = false,
    val keepContentVisibleOnError: Boolean = true
)
