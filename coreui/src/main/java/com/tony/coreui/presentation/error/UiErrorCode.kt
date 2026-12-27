package com.tony.coreui.presentation.error

import androidx.annotation.StringRes
import com.tony.coreui.R

/** Stable classifications stored in UIError.type instead of retaining the originating failure. */
enum class UiErrorCode(
    @StringRes internal val titleId: Int,
    @StringRes internal val messageId: Int = R.string.coreui_error_generic_fallback_message
) {
    LOGIC(R.string.coreui_error_generic_title),
    VALIDATION(R.string.coreui_error_validation_title, R.string.coreui_error_validation_message),
    STORAGE(R.string.coreui_error_storage_title),
    DATABASE(R.string.coreui_error_database_title),
    SERVICE(R.string.coreui_error_service_title),
    NETWORK(R.string.coreui_error_network_title, R.string.coreui_error_network_message),
    UNEXPECTED(R.string.coreui_error_unexpected_title, R.string.coreui_error_unknown_fallback_message),
    UNKNOWN(R.string.coreui_error_unknown_title, R.string.coreui_error_unknown_message)
}
