package com.tony.coreui.presentation.navigation

/** Explains a missed navigation without exposing a destination or its arguments. */
enum class NavigationIssue {
    /** The queue was full, so the newest command was rejected. */
    QUEUE_FULL,

    /** A pending command exceeded the delivery deadline. */
    EXPIRED,

    /** The host returned false, for example when it could not pop the requested entry. */
    REJECTED,

    /** The controller rejected invalid arguments, an unknown destination or an invalid state. */
    INVALID_COMMAND
}
