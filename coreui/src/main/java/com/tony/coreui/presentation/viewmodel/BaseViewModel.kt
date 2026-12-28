package com.tony.coreui.presentation.viewmodel

import androidx.annotation.StringRes
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.tony.coreui.data.strings.CoreUiStringProvider
import com.tony.coreui.data.strings.StringResolver
import com.tony.coreui.domain.resource.Resource
import com.tony.coreui.domain.resource.ResourceError
import com.tony.coreui.presentation.error.DefaultUiErrorMapper
import com.tony.coreui.presentation.error.UiDiagnostics
import com.tony.coreui.presentation.error.UiErrorMapper
import com.tony.coreui.presentation.error.mappingFailure
import com.tony.coreui.presentation.error.refreshStrings
import com.tony.coreui.presentation.error.reportSafely
import com.tony.coreui.presentation.error.resolveOrFallback
import com.tony.coreui.presentation.navigation.NavigationManager
import com.tony.coreui.presentation.navigation.NavigationOptions
import com.tony.coreui.presentation.state.UIError
import com.tony.coreui.presentation.state.UIErrorDisplayMode
import com.tony.coreui.presentation.state.UIState
import com.tony.coreui.presentation.state.UIStatus
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineExceptionHandler
import kotlinx.coroutines.Job
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharedFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asSharedFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.job
import kotlinx.coroutines.launch

/**
 * Base `ViewModel` for screens built on top of the `coreui` presentation primitives.
 *
 * It centralizes:
 * - screen state exposure through [uiState]
 * - one-off effects through [uiEffect]
 * - categorized error mapping from [Resource] to [UIError]
 * - navigation delegation through [NavigationManager]
 *
 * Subclasses are expected to implement [handleEvent] and use the provided helpers to update UI
 * state consistently across screens.
 *
 * @param UI_TYPE type of the renderable screen model exposed through [uiState].
 * @param UI_EVENT type of events accepted through [onEvent].
 * @param UI_EFFECT type of one-off effects emitted through [uiEffect].
 * @param navigationManager optional navigation delegate used by the built-in navigation helpers.
 */
abstract class BaseViewModel<UI_TYPE, UI_EVENT, UI_EFFECT>(
    private val navigationManager: NavigationManager? = null,
    private val stringResolver: StringResolver = CoreUiStringProvider,
    private val uiErrorMapper: UiErrorMapper = DefaultUiErrorMapper(stringResolver)
) : ViewModel() {

    private val _uiState = MutableStateFlow(UIState<UI_TYPE>())
    val uiState: StateFlow<UIState<UI_TYPE>> = _uiState.asStateFlow()

    /**
     * Create once per section. The section uses this owner's mapping hooks and lifetime,
     * without calling handleError or writing to the screen-wide uiState.
     */
    protected fun <T> uiOperation(
        policy: UiRequestPolicy = UiRequestPolicy.LATEST_WINS,
        observer: UiOperationObserver? = null
    ): UiOperation<T> = UiOperation(
        viewModelScope, policy, observer, ::safeMapping,
        { diagnostics.reportSafely(UiDiagnostics.Event.REQUEST_FAILED) }
    )

    private val _uiEffect = MutableSharedFlow<UI_EFFECT>(extraBufferCapacity = 1)
    val uiEffect: SharedFlow<UI_EFFECT> = _uiEffect.asSharedFlow()

    protected open val logTag: String = this::class.java.simpleName
    protected open val logErrorMessage: String = "The ViewModel caught an error"

    /** Override to receive sanitized diagnostic events. No output is produced by default. */
    protected open val diagnostics: UiDiagnostics = UiDiagnostics.NONE

    // Both registration and publication run on viewModelScope's main dispatcher. Job identity is
    // the generation token, including when a cancelled fetch catches cancellation and returns.
    private val requests = mutableMapOf<String?, Job>()
    private var loadingOwner: Job? = null

    protected val exceptionHandler = CoroutineExceptionHandler { _, throwable ->
        if (throwable !is CancellationException) {
            viewModelScope.launch { handleError(throwable) }
        }
    }

    /**
     * Converts a string resource id into a localized string.
     *
     * Subclasses may override this method to plug a different resolution strategy in tests or
     * host-specific integrations.
     *
     * @param id string resource identifier.
     * @param args optional formatting arguments supplied to the string resource.
     * @return localized text or a readable fallback when resources are unavailable.
     */
    protected open fun resolveString(@StringRes id: Int, vararg args: Any): String =
        stringResolver.resolveOrFallback(id, diagnostics = diagnostics, args = args)

    /**
     * Re-resolves stock error copy after a locale change. Host text, visibility and retry actions
     * are preserved. Call after the injected string resolver has switched to the new locale.
     */
    fun refreshErrorStrings() {
        val state = _uiState.value
        val error = state.error ?: return
        val refreshed = error.refreshStrings(stringResolver, diagnostics)
        _uiState.compareAndSet(state, state.copy(error = refreshed))
    }

    /**
     * Maps an error payload to [UIError] and updates [uiState] accordingly.
     *
     * @param errorObject error payload to convert into presentation state.
     * @param retryAction optional retry action attached to the resulting [UIError].
     * @param processUiAfterError optional transformer that can derive replacement UI data from the
     * resolved [UIError].
     * @param processUIError optional post-processing step used to customize the resolved [UIError].
     */
    protected open fun handleError(
        errorObject: Any,
        retryAction: (() -> Unit)? = null,
        processUiAfterError: ((UIError) -> UI_TYPE?)? = null,
        processUIError: ((UIError) -> UIError)? = null
    ) {
        val errorUiState = safeMapping(errorObject, retryAction)
        val processedError = processUIError?.invoke(errorUiState) ?: errorUiState

        setErrorState(processedError, processUiAfterError)
        diagnostics.reportSafely(UiDiagnostics.Event.REQUEST_FAILED)
    }

    private fun safeMapping(errorObject: Any, retryAction: (() -> Unit)?): UIError =
        try {
            when (errorObject) {
                is CancellationException -> throw errorObject
                is Resource.Error -> processErrorResource(errorObject.data, retryAction)
                else -> mapErrorObject(errorObject, retryAction)
            }
        } catch (cancelled: CancellationException) {
            throw cancelled
        } catch (_: Exception) {
            mappingFailure(retryAction)
        }

    /**
     * Maps an arbitrary error payload to a [UIError].
     *
     * Subclasses can override this method to specialize only a subset of failure types while
     * still delegating the rest to the injected [uiErrorMapper].
     */
    protected open fun mapErrorObject(
        errorObject: Any,
        retryAction: (() -> Unit)? = null
    ): UIError = if (uiErrorMapper is DefaultUiErrorMapper) {
        uiErrorMapper.mapWithDiagnostics(errorObject, retryAction, diagnostics)
    } else {
        uiErrorMapper.map(errorObject, retryAction)
    }

    /**
     * Converts a [ResourceError] into a localized [UIError].
     *
     * @param resource categorized domain or data-layer error.
     * @param retryAction optional retry action attached to the resulting [UIError].
     * @return localized presentation error derived from [resource].
     */
    protected open fun processErrorResource(
        resource: ResourceError?,
        retryAction: (() -> Unit)? = null
    ): UIError = if (uiErrorMapper is DefaultUiErrorMapper) {
        uiErrorMapper.mapResourceWithDiagnostics(resource, retryAction, diagnostics)
    } else {
        uiErrorMapper.mapResourceError(resource, retryAction)
    }

    /**
     * Commits the provided [error] to [uiState] using the library defaults for error visibility.
     *
     * Hosts that want to set a presentation-ready error without going through [handleError] can
     * use this helper directly.
     */
    protected fun setErrorState(
        error: UIError,
        processUiAfterError: ((UIError) -> UI_TYPE?)? = null
    ) {
        val newData = try {
            processUiAfterError?.invoke(error)
        } catch (cancelled: CancellationException) {
            throw cancelled
        } catch (_: Exception) {
            // A failed host transformation could not render the error itself.
            setErrorState(error)
            return
        }
        _uiState.update { currentState ->
            currentState.copy(
                status = UIStatus.ERROR,
                error = error,
                data = newData ?: currentState.data,
                showErrorDialog =
                    processUiAfterError == null && error.displayMode == UIErrorDisplayMode.DIALOG
            )
        }
    }

    /**
     * Executes [dataFetchBlock], updates loading/success/error state and optionally invokes
     * [invokeOnCompletion] with the final success status. Unkeyed calls may include writes.
     * They run to completion, but only the latest can map and publish its result.
     *
     * @param retryAction optional retry action attached to the resulting error state.
     * @param dataFetchBlock suspend block that returns a [Resource] for the current request.
     * @param processSuccess mapper that converts a successful resource payload into [UI_TYPE].
     * @param updateUiAfterError optional transformer that can derive replacement UI data from the
     * resulting [UIError].
     * @param invokeOnCompletion optional callback invoked with `true` on success and `false` when
     * the operation fails, on the main dispatcher. A superseded call reports its fetch outcome
     * without updating the screen. Cancelled requests receive no callback.
     * @param skipLoading when `true`, prevents the automatic transition to [UIStatus.LOADING].
     */
    protected fun <RESOURCE> launchUiStateUpdate(
        retryAction: (() -> Unit)? = null,
        dataFetchBlock: suspend () -> Resource<RESOURCE>,
        processSuccess: (RESOURCE) -> UI_TYPE,
        updateUiAfterError: ((UIError) -> UI_TYPE?)? = null,
        invokeOnCompletion: ((success: Boolean) -> Unit)? = null,
        skipLoading: Boolean = false
    ) {
        runRequest(
            null, null, retryAction, dataFetchBlock, processSuccess,
            updateUiAfterError, invokeOnCompletion, skipLoading
        )
    }

    /**
     * Runs a load or submission independently of other operation keys. All keys publish to the
     * same screen state. Use [UiRequestPolicy.SINGLE_FLIGHT] to ignore duplicate submissions.
     *
     * @param operationKey stable logical operation name, independent of unkeyed requests.
     * @param policy how to handle an existing request for this key.
     * @param retryAction attached to both returned and thrown failures.
     * @param dataFetchBlock fetches the domain result in the ViewModel scope.
     * @param processSuccess maps the current result to renderable data.
     * @param updateUiAfterError derives replacement data once for a current failure.
     * @param invokeOnCompletion called once on main after success or failure. Ignored duplicates,
     * cancellations and superseded requests receive no callback. A callback exception produces
     * only a diagnostic event and never changes the published result.
     * @param skipLoading leave the current state visible while fetching.
     */
    protected fun <RESOURCE> launchUiStateUpdate(
        operationKey: String,
        policy: UiRequestPolicy = UiRequestPolicy.LATEST_WINS,
        retryAction: (() -> Unit)? = null,
        dataFetchBlock: suspend () -> Resource<RESOURCE>,
        processSuccess: (RESOURCE) -> UI_TYPE,
        updateUiAfterError: ((UIError) -> UI_TYPE?)? = null,
        invokeOnCompletion: ((success: Boolean) -> Unit)? = null,
        skipLoading: Boolean = false
    ) {
        runRequest(
            operationKey, policy, retryAction, dataFetchBlock, processSuccess,
            updateUiAfterError, invokeOnCompletion, skipLoading
        )
    }

    private fun <RESOURCE> runRequest(
        operationKey: String?,
        policy: UiRequestPolicy?,
        retryAction: (() -> Unit)?,
        dataFetchBlock: suspend () -> Resource<RESOURCE>,
        processSuccess: (RESOURCE) -> UI_TYPE,
        updateUiAfterError: ((UIError) -> UI_TYPE?)?,
        invokeOnCompletion: ((Boolean) -> Unit)?,
        skipLoading: Boolean
    ) {
        viewModelScope.launch {
            val previous = requests[operationKey]
            if (previous != null && policy == UiRequestPolicy.SINGLE_FLIGHT) return@launch
            val request = coroutineContext.job
            requests[operationKey] = request
            if (!skipLoading || previous != null && loadingOwner === previous) loadingOwner = request
            if (policy == UiRequestPolicy.LATEST_WINS) previous?.cancel()

            fun checkCurrent() {
                request.ensureActive()
                if (requests[operationKey] !== request) throw CancellationException()
            }

            val success = try {
                checkCurrent()
                if (!skipLoading) setLoadingState()
                val failure: Any? = try {
                    when (val result = dataFetchBlock()) {
                        is Resource.Success -> {
                            request.ensureActive()
                            if (requests[operationKey] === request) {
                                val data = processSuccess(result.data)
                                request.ensureActive()
                                if (requests[operationKey] === request) setSuccessState(data)
                            }
                            null
                        }
                        is Resource.Error -> result
                    }
                } catch (cancelled: CancellationException) {
                    throw cancelled
                } catch (error: Exception) {
                    error
                }

                request.ensureActive()
                if (failure != null && requests[operationKey] === request) {
                    checkCurrent()
                    handleError(
                        errorObject = failure,
                        retryAction = retryAction,
                        processUiAfterError = updateUiAfterError?.let { transform ->
                            { error ->
                                try {
                                    transform(error)
                                } catch (failure: Exception) {
                                    checkCurrent()
                                    throw failure
                                }.also { checkCurrent() }
                            }
                        },
                        processUIError = { error -> checkCurrent(); error }
                    )
                }
                failure == null
            } finally {
                if (requests[operationKey] === request) requests.remove(operationKey)
                if (loadingOwner === request) {
                    loadingOwner = null
                    if (_uiState.value.status == UIStatus.LOADING) setIdleState()
                }
            }

            try {
                invokeOnCompletion?.invoke(success)
            } catch (cancelled: CancellationException) {
                throw cancelled
            } catch (_: Exception) {
                diagnostics.reportSafely(UiDiagnostics.Event.COMPLETION_FAILED)
            }
        }
    }

    /**
     * Entry point for external UI events.
     *
     * @param event event emitted by the UI layer.
     */
    fun onEvent(event: UI_EVENT) {
        handleEvent(event)
    }

    /**
     * Handles a UI event emitted by the screen.
     *
     * @param event event emitted by the UI layer.
     */
    protected abstract fun handleEvent(event: UI_EVENT)

    /**
     * Emits a one-off presentation effect.
     *
     * @param effect effect instance to emit.
     */
    protected fun emitEffect(effect: UI_EFFECT) {
        _uiEffect.tryEmit(effect)
    }

    /**
     * Shows or hides the default error dialog.
     *
     * @param value `true` to show the dialog, `false` to hide it.
     * @return the latest UI data after the flag update.
     */
    fun showErrorPopup(value: Boolean): UI_TYPE? {
        _uiState.update { it.copy(showErrorDialog = value) }
        return uiState.value.data
    }

    /**
     * Hides the default error dialog exposed by [uiState].
     *
     * This convenience method is designed to be passed directly to presentation callbacks such as
     * `AppBaseScreen(onErrorDialogDismiss = viewModel::dismissErrorPopup)`.
     */
    fun dismissErrorPopup() {
        showErrorPopup(false)
    }

    /**
     * Replaces the current [UIState.data] value.
     *
     * @param newData new renderable data to expose.
     */
    protected fun updateUiData(newData: UI_TYPE?) {
        _uiState.update { it.copy(data = newData) }
    }

    /**
     * Applies a custom [UIState] transformation.
     *
     * @param transform state transformation applied atomically to the current value.
     */
    protected fun updateUiState(transform: (UIState<UI_TYPE>) -> UIState<UI_TYPE>) {
        _uiState.update(transform)
    }

    /**
     * Launches a coroutine tied to [viewModelScope] using the shared [exceptionHandler].
     *
     * @param block suspend work to execute.
     */
    protected inline fun executeAsync(crossinline block: suspend () -> Unit) {
        viewModelScope.launch(exceptionHandler) {
            block()
        }
    }

    /**
     * Marks the screen as loading and clears any current error.
     */
    protected fun setLoadingState() {
        _uiState.update {
            it.copy(
                status = UIStatus.LOADING,
                error = null,
                showErrorDialog = false
            )
        }
    }

    /**
     * Marks the screen as successful and optionally replaces its renderable data.
     *
     * @param newData optional renderable data to expose with the success state.
     */
    protected fun setSuccessState(newData: UI_TYPE? = uiState.value.data) {
        _uiState.update {
            it.copy(
                status = UIStatus.SUCCESS,
                data = newData,
                error = null,
                showErrorDialog = false
            )
        }
    }

    /**
     * Marks the screen as idle and optionally replaces its renderable data.
     *
     * @param newData optional renderable data to expose with the idle state.
     */
    protected fun setIdleState(newData: UI_TYPE? = uiState.value.data) {
        _uiState.update {
            it.copy(
                status = UIStatus.IDLE,
                data = newData,
                error = null,
                showErrorDialog = false
            )
        }
    }

    /**
     * Delegates a navigation request to the configured [navigationManager], if any.
     *
     * @param route logical destination identifier understood by the host navigator.
     * @param options framework-agnostic navigation options associated with the request.
     */
    fun navigateToRoute(route: String, options: NavigationOptions = NavigationOptions()) {
        navigationManager?.navigate(route, options)
    }

    /**
     * Delegates an upward navigation request to the configured [navigationManager], if any.
     */
    fun navigateUp() {
        navigationManager?.navigateUp()
    }

    /**
     * Delegates a back stack pop request to the configured [navigationManager], if any.
     *
     * @param route optional route that acts as the pop target.
     * @param inclusive whether [route], when provided, should also be removed.
     */
    fun popBackStack(route: String? = null, inclusive: Boolean = false) {
        navigationManager?.popBackStack(route, inclusive)
    }

    /**
     * Delegates a navigation-and-clear-back-stack request to the configured [navigationManager],
     * if any.
     *
     * @param route logical destination identifier understood by the host navigator.
     * @param popUpToRoute optional route used as the boundary for the clear-back-stack operation.
     * @param inclusive whether [popUpToRoute], when provided, should also be removed.
     */
    fun navigateAndClearBackstackTo(
        route: String,
        popUpToRoute: String? = null,
        inclusive: Boolean = true
    ) {
        navigationManager?.navigateAndClearBackStack(route, popUpToRoute, inclusive)
    }
}
