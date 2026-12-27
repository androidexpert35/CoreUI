package com.tony.coreui.presentation.error

import android.content.res.Resources
import androidx.annotation.StringRes
import com.tony.coreui.R
import com.tony.coreui.data.strings.CoreUiStringProvider
import com.tony.coreui.data.strings.StringResolver
import com.tony.coreui.domain.resource.ResourceError
import com.tony.coreui.presentation.state.UIError
import kotlinx.coroutines.CancellationException
import java.util.IllegalFormatException

/**
 * Strategy interface that converts domain, infrastructure, or unexpected failures into
 * presentation-ready [UIError] values.
 */
interface UiErrorMapper {
    /**
     * Maps an arbitrary error payload into a [UIError].
     */
    fun map(errorObject: Any, retryAction: (() -> Unit)? = null): UIError

    /**
     * Maps a categorized [ResourceError] into a [UIError].
     */
    fun mapResourceError(resource: ResourceError?, retryAction: (() -> Unit)? = null): UIError
}
/**
 * Maps failures to localized copy and stable [UiErrorCode] values. Diagnostic details, including
 * domain strings, field names and backend codes, are never copied to the screen by default.
 */
class DefaultUiErrorMapper(
    private val stringResolver: StringResolver = CoreUiStringProvider
) : UiErrorMapper {
    private var approvedValidationMessage: ((ResourceError.ValidationError) -> String?)? = null

    /**
     * Allows a host to supply reviewed, user-facing validation text. Return null or blank for the
     * stock message. Only return text explicitly intended for display, never server diagnostics.
     */
    constructor(
        stringResolver: StringResolver = CoreUiStringProvider,
        approvedValidationMessage: (ResourceError.ValidationError) -> String?
    ) : this(stringResolver) {
        this.approvedValidationMessage = approvedValidationMessage
    }

    override fun map(errorObject: Any, retryAction: (() -> Unit)?): UIError = when (errorObject) {
        is CancellationException -> throw errorObject
        is ResourceError -> mapResourceError(errorObject, retryAction)
        is Throwable -> createError(UiErrorCode.UNEXPECTED, retryAction)
        else -> createError(UiErrorCode.UNKNOWN, retryAction)
    }

    override fun mapResourceError(resource: ResourceError?, retryAction: (() -> Unit)?): UIError {
        val code = when (resource) {
            is ResourceError.LogicError -> UiErrorCode.LOGIC
            is ResourceError.ValidationError -> UiErrorCode.VALIDATION
            is ResourceError.StorageError -> UiErrorCode.STORAGE
            is ResourceError.DatabaseError -> UiErrorCode.DATABASE
            is ResourceError.ServiceError -> UiErrorCode.SERVICE
            is ResourceError.NetworkError -> UiErrorCode.NETWORK
            else -> UiErrorCode.UNKNOWN
        }
        val approved = if (resource is ResourceError.ValidationError) {
            approvedValidationMessage?.invoke(resource)?.takeIf { it.isNotBlank() }
        } else null
        return createError(code, retryAction, approved)
    }

    private fun createError(
        code: UiErrorCode,
        retryAction: (() -> Unit)?,
        approvedMessage: String? = null
    ): UIError {
        val title = stringResolver.resolveOrFallback(code.titleId, FALLBACK_TITLE)
        val message = approvedMessage ?: stringResolver.resolveOrFallback(code.messageId)
        return UIError(
            title = title,
            message = message,
            type = code,
            retryAction = retryAction,
            metadata = buildMap {
                put(TITLE, title)
                if (approvedMessage == null) put(MESSAGE, message)
            }
        )
    }
}

// Compare only library-generated text so locale changes preserve host overrides and retry actions.
private const val TITLE = "coreui.localizedTitle"
private const val MESSAGE = "coreui.localizedMessage"
private const val FALLBACK_TITLE = "Something went wrong"

internal fun UIError.refreshStrings(resolver: StringResolver, diagnostics: UiDiagnostics): UIError {
    val code = type as? UiErrorCode ?: return this
    val refreshTitle = metadata[TITLE] == title
    val refreshMessage = metadata[MESSAGE] == message
    if (!refreshTitle && !refreshMessage) return this
    val newTitle = if (refreshTitle) {
        resolver.resolveOrFallback(code.titleId, FALLBACK_TITLE, diagnostics)
    } else title
    val newMessage = if (refreshMessage) {
        resolver.resolveOrFallback(code.messageId, diagnostics = diagnostics)
    } else message
    return copy(
        title = newTitle,
        message = newMessage,
        metadata = metadata.toMutableMap().apply {
            if (refreshTitle) put(TITLE, newTitle)
            if (refreshMessage) put(MESSAGE, newMessage)
        }
    )
}

internal fun StringResolver.resolveOrFallback(
    @StringRes id: Int,
    fallback: String = "The operation could not be completed.",
    diagnostics: UiDiagnostics = UiDiagnostics.NONE,
    vararg args: Any
): String {
    try {
        return get(id, *args)
    } catch (cancelled: CancellationException) {
        throw cancelled
    } catch (failure: IllegalStateException) {
        if (this !== CoreUiStringProvider || CoreUiStringProvider.isInitialized()) throw failure
    } catch (_: Resources.NotFoundException) {
        // A host can supply resources from a different package.
    } catch (_: IllegalFormatException) {
        // A missing or malformed translation must not expose the format arguments.
    }
    diagnostics.reportSafely(UiDiagnostics.Event.STRING_UNAVAILABLE)
    return fallback
}
