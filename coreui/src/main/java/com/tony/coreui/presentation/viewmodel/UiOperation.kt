package com.tony.coreui.presentation.viewmodel

import com.tony.coreui.domain.resource.Resource
import com.tony.coreui.presentation.state.UIError
import com.tony.coreui.presentation.state.UIErrorDisplayMode
import com.tony.coreui.presentation.state.UIState
import com.tony.coreui.presentation.state.UIStatus
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.TimeoutCancellationException
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.job
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.util.concurrent.TimeoutException
import kotlin.time.TimeSource

/** Optional synchronous metrics. No inputs, identifiers, payloads or exceptions are sent. */
fun interface UiOperationObserver {
    enum class Outcome { SUCCESS, FAILURE, CANCELLED, REPLACED, IGNORED }

    /** Elapsed time includes scheduling of the transform. Ignored calls report zero. */
    fun onFinish(outcome: Outcome, elapsedNanos: Long)
}

/**
 * One independently refreshable section created by [BaseViewModel.uiOperation].
 * Keep the handle private and expose only [state]. All ownership changes run on the
 * ViewModel dispatcher. Cancelling a refresh restores its last settled snapshot.
 * A withTimeout that expires in the fetch or mapping is a failure, reported to the error
 * mapper as [java.util.concurrent.TimeoutException].
 */
class UiOperation<T> internal constructor(
    private val scope: CoroutineScope,
    private val policy: UiRequestPolicy,
    private val observer: UiOperationObserver?,
    private val failure: (Any, (() -> Unit)?) -> UIError,
    private val reportFailure: () -> Unit
) {
    private val mutable = MutableStateFlow(UIState<T>())
    val state: StateFlow<UIState<T>> = mutable.asStateFlow()
    private var running: Job? = null
    private var settled = mutable.value
    private var retryOwner: Any? = null

    /** Run a main-safe fetch and a lightweight mapping. Retry should read current inputs. */
    fun <R> load(fetch: suspend () -> Resource<R>, map: (R) -> T, retry: (() -> Unit)? = null) {
        start(fetch, retry) { map(it) }
    }

    /** Move only the pure transformation to [dispatcher]. The repository owns blocking I/O. */
    fun <R> loadOn(
        fetch: suspend () -> Resource<R>,
        dispatcher: CoroutineDispatcher = Dispatchers.Default,
        retry: (() -> Unit)? = null,
        map: suspend (R) -> T
    ) {
        start(fetch, retry) { value -> withContext(dispatcher) { map(value) } }
    }

    /** Invalidate the current request even when its fetch ignores cancellation. */
    fun cancel() {
        scope.launch {
            val current = running ?: return@launch
            running = null
            mutable.value = settled
            current.cancel()
        }
    }

    private fun <R> start(fetch: suspend () -> Resource<R>, retry: (() -> Unit)?, map: suspend (R) -> T) {
        scope.launch {
            val previous = running
            if (previous != null && policy == UiRequestPolicy.SINGLE_FLIGHT) {
                notifyObserver(UiOperationObserver.Outcome.IGNORED, 0)
                return@launch
            }
            val start = if (observer != null) TimeSource.Monotonic.markNow() else null
            var outcome = UiOperationObserver.Outcome.CANCELLED
            val request = coroutineContext.job
            running = request
            fun checkOwner() {
                request.ensureActive()
                if (running !== request) throw CancellationException()
            }
            try {
                previous?.cancel(Replaced())
                checkOwner()
                mutable.value = UIState(status = UIStatus.LOADING, data = settled.data)
                checkOwner()
                var problem: Any? = null
                val data = try {
                    val resource = fetch()
                    checkOwner()
                    when (resource) {
                        is Resource.Success -> map(resource.data)
                        is Resource.Error -> {
                            problem = resource
                            null
                        }
                    }
                } catch (timeout: TimeoutCancellationException) {
                    // An expired app deadline is a failure. A real cancellation still wins.
                    checkOwner()
                    problem = TimeoutException("Operation timed out").apply { initCause(timeout) }
                    null
                } catch (cancelled: CancellationException) {
                    throw cancelled
                } catch (error: Exception) {
                    problem = error
                    null
                }
                checkOwner()
                val token = if (problem != null && retry != null) Any() else null
                val next = if (problem == null) {
                    UIState<T>(status = UIStatus.SUCCESS, data = data)
                } else {
                    val error = failure(problem, retry?.let { action ->
                        {
                            scope.launch {
                                if (running == null && retryOwner === token) action()
                            }
                        }
                    })
                    UIState(
                        status = UIStatus.ERROR,
                        data = settled.data,
                        error = error,
                        showErrorDialog = error.displayMode == UIErrorDisplayMode.DIALOG
                    )
                }
                checkOwner()
                retryOwner = token
                settled = next
                running = null
                outcome = if (problem == null) UiOperationObserver.Outcome.SUCCESS
                    else UiOperationObserver.Outcome.FAILURE
                mutable.value = next
                if (problem != null) reportFailure()
            } catch (replaced: Replaced) {
                outcome = UiOperationObserver.Outcome.REPLACED
                throw replaced
            } finally {
                if (running === request) {
                    running = null
                    mutable.value = settled
                }
                if (start != null) notifyObserver(outcome, start.elapsedNow().inWholeNanoseconds)
            }
        }
    }

    private class Replaced : CancellationException()

    private fun notifyObserver(outcome: UiOperationObserver.Outcome, nanos: Long) {
        try {
            observer?.onFinish(outcome, nanos)
        } catch (_: Exception) {
            // A metrics sink must never alter request state.
        }
    }
}
