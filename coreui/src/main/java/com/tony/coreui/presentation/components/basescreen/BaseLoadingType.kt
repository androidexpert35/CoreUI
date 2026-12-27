package com.tony.coreui.presentation.components.basescreen

/**
 * Defines how loading feedback should be rendered by [AppBaseScreen].
 *
 * Input handling applies to the screen content even when the loading indicator is customized.
 */
enum class BaseLoadingType {
    /** Modal loading blocks interaction with the underlying content until the request finishes. */
    DEFAULT,
    /** Informational loading keeps content interactive behind a translucent indicator. */
    OVERLAY,
    /** Suppresses all built-in loading UI; the consumer handles loading presentation itself. */
    NONE
}
