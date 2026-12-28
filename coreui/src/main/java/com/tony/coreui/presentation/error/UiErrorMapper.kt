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

    override fun map(errorObject: Any, retryAction: (() -> Unit)?): UIError =
        mapWithDiagnostics(errorObject, retryAction, UiDiagnostics.NONE)

    // A mapper can be shared by multiple ViewModels. Never retain their diagnostic sinks.
    internal fun mapWithDiagnostics(
        errorObject: Any,
        retryAction: (() -> Unit)?,
        diagnostics: UiDiagnostics
    ): UIError = when (errorObject) {
        is CancellationException -> throw errorObject
        is ResourceError -> mapResourceWithDiagnostics(errorObject, retryAction, diagnostics)
        is Throwable -> createError(UiErrorCode.UNEXPECTED, retryAction, diagnostics)
        else -> createError(UiErrorCode.UNKNOWN, retryAction, diagnostics)
    }

    override fun mapResourceError(resource: ResourceError?, retryAction: (() -> Unit)?): UIError =
        mapResourceWithDiagnostics(resource, retryAction, UiDiagnostics.NONE)

    internal fun mapResourceWithDiagnostics(
        resource: ResourceError?,
        retryAction: (() -> Unit)?,
        diagnostics: UiDiagnostics
    ): UIError {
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
            try {
                approvedValidationMessage?.invoke(resource)?.takeIf { it.isNotBlank() }
            } catch (cancelled: CancellationException) {
                throw cancelled
            } catch (_: Exception) {
                null
            }
        } else null
        return createError(code, retryAction, diagnostics, approved)
    }

    private fun createError(
        code: UiErrorCode,
        retryAction: (() -> Unit)?,
        diagnostics: UiDiagnostics,
        approvedMessage: String? = null
    ): UIError {
        val title = stringResolver.errorText(code.titleId, FALLBACK_TITLE, diagnostics)
        val message = approvedMessage ?: stringResolver.errorText(code.messageId, FALLBACK_MESSAGE, diagnostics)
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
private const val FALLBACK_MESSAGE = "The operation could not be completed."

// Do not re-enter a failed mapper or resolver when recovering from a host exception.
internal fun mappingFailure(retryAction: (() -> Unit)?) = UIError(
    title = FALLBACK_TITLE,
    message = FALLBACK_MESSAGE,
    type = UiErrorCode.UNEXPECTED,
    retryAction = retryAction,
    metadata = mapOf(TITLE to FALLBACK_TITLE, MESSAGE to FALLBACK_MESSAGE)
)

private fun StringResolver.errorText(
    @StringRes id: Int,
    fallback: String,
    diagnostics: UiDiagnostics
): String = try {
    get(id)
} catch (cancelled: CancellationException) {
    throw cancelled
} catch (_: Exception) {
    diagnostics.reportSafely(UiDiagnostics.Event.STRING_UNAVAILABLE)
    fallback
}

internal fun UIError.refreshStrings(resolver: StringResolver, diagnostics: UiDiagnostics): UIError {
    val code = type as? UiErrorCode ?: return this
    val refreshTitle = metadata[TITLE] == title
    val refreshMessage = metadata[MESSAGE] == message
    if (!refreshTitle && !refreshMessage) return this
    val newTitle = if (refreshTitle) {
        resolver.errorText(code.titleId, FALLBACK_TITLE, diagnostics)
    } else title
    val newMessage = if (refreshMessage) {
        resolver.errorText(code.messageId, FALLBACK_MESSAGE, diagnostics)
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
    fallback: String = FALLBACK_MESSAGE,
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
