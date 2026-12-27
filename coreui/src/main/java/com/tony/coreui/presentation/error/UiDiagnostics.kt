package com.tony.coreui.presentation.error

/** Receives only predefined events. No request key, exception, message or user data is passed. */
fun interface UiDiagnostics {
    /** Records an event synchronously. Implementations should return promptly without throwing. */
    fun report(event: Event)

    /** Distinguishes the stage that failed without identifying the screen or the request. */
    enum class Event {
        REQUEST_FAILED,
        COMPLETION_FAILED,
        STRING_UNAVAILABLE
    }

    companion object {
        /** Disables diagnostic output in every build unless the host explicitly opts in. */
        val NONE = UiDiagnostics { }
    }
}

/** A broken diagnostic sink must not change the result of a request. */
internal fun UiDiagnostics.reportSafely(event: UiDiagnostics.Event) {
    try {
        report(event)
    } catch (_: Exception) {
        // Never log a reporter's exception or report the reporting failure recursively.
    }
}
