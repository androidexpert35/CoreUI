package com.tony.coreui.presentation.viewmodel

/** Determines how a screen handles overlapping requests for the same operation key. */
enum class UiRequestPolicy {
    /** Cancel the previous load and discard its result even if the fetch ignores cancellation. */
    LATEST_WINS,

    /** Ignore duplicate submissions until the first request has finished. */
    SINGLE_FLIGHT
}
