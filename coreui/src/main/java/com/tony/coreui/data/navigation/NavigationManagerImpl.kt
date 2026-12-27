package com.tony.coreui.data.navigation

import com.tony.coreui.presentation.navigation.NavigationCommand
import com.tony.coreui.presentation.navigation.NavigationIssue
import com.tony.coreui.presentation.navigation.NavigationOptions
import com.tony.coreui.presentation.navigation.ReliableNavigationManager
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineStart
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asSharedFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlin.time.Duration.Companion.seconds
import kotlin.time.TimeMark
import kotlin.time.TimeSource

/**
 * Keeps up to 32 requests in memory for 30 seconds, checked at enqueue and delivery.
 *
 * Retain one instance across host recreation. Process death discards pending work, so derive
 * mandatory transitions from persistent app state. Only the host confirms [currentRoute].
 * A legacy [navigationCommands] collector without an attached reliable host receives live
 * commands only. Do not mix the two hosting modes.
 */
class NavigationManagerImpl internal constructor(private val clock: TimeSource) : ReliableNavigationManager {

    constructor() : this(TimeSource.Monotonic)

    // Identity distinguishes consecutive identical commands, including repeated back presses.
    private class Request(val command: NavigationCommand, val created: TimeMark) {
        fun expired(): Boolean = created.elapsedNow() >= 30.seconds
    }

    private val host = Mutex()
    private val pending = MutableStateFlow<List<Request>>(emptyList())
    private val issues = MutableSharedFlow<NavigationIssue>(extraBufferCapacity = 32)
    override val diagnostics = issues.asSharedFlow()

    private val _navigationCommands = MutableSharedFlow<NavigationCommand>(extraBufferCapacity = 8)
    override val navigationCommands = _navigationCommands.asSharedFlow()

    private val _currentRoute = MutableStateFlow<String?>(null)
    override val currentRoute = _currentRoute.asStateFlow()

    /** The host checks for duplicates against the actual entry, including its arguments. */
    override fun navigate(route: String, options: NavigationOptions) {
        enqueue(NavigationCommand.Navigate(route, options))
    }

    /** Emits a [NavigationCommand.NavigateUp] command to pop the current back-stack entry. */
    override fun navigateUp() {
        enqueue(NavigationCommand.NavigateUp)
    }

    /**
     * Emits a [NavigationCommand.PopBackStack] command.
     *
     * @param route the destination to pop to, or `null` to pop only the top entry.
     * @param inclusive when `true`, the entry matching [route] is also removed.
     */
    override fun popBackStack(route: String?, inclusive: Boolean) {
        enqueue(NavigationCommand.PopBackStack(route, inclusive))
    }

    /**
     * Clears the back stack even if [route] is already visible.
     *
     * @param route the destination to navigate to.
     * @param popUpToRoute the route to pop the back stack to before navigating, or `null` to clear
     * to the graph start destination.
     * @param inclusive when `true`, the entry matching [popUpToRoute] is also removed.
     */
    override fun navigateAndClearBackStack(route: String, popUpToRoute: String?, inclusive: Boolean) {
        enqueue(
            NavigationCommand.NavigateAndClearBackStack(
                route = route,
                popUpToRoute = popUpToRoute,
                inclusive = inclusive
            )
        )
    }

    /**
     * Updates [currentRoute] to reflect a back-stack change observed by the navigation host.
     *
     * @param route the route of the now-current back-stack entry, or `null` when the stack is empty.
     */
    override fun onRouteChanged(route: String?) {
        _currentRoute.value = route
    }

    private fun enqueue(command: NavigationCommand) {
        val legacyOnly = !host.isLocked && _navigationCommands.subscriptionCount.value > 0
        if (legacyOnly) {
            if (!_navigationCommands.tryEmit(command)) issues.tryEmit(NavigationIssue.QUEUE_FULL)
            return
        }

        val request = Request(command, clock.markNow())
        while (true) {
            val before = pending.value
            val live = before.dropWhile(Request::expired)
            if (live.size >= 32) {
                issues.tryEmit(NavigationIssue.QUEUE_FULL)
                return
            }
            if (pending.compareAndSet(before, live + request)) {
                repeat(before.size - live.size) { issues.tryEmit(NavigationIssue.EXPIRED) }
                _navigationCommands.tryEmit(command)
                return
            }
        }
    }

    override suspend fun collectNavigationCommands(
        routes: Flow<String?>,
        handler: (NavigationCommand) -> Boolean
    ) {
        host.withLock {
            coroutineScope {
                launch(start = CoroutineStart.UNDISPATCHED) { routes.collect(::onRouteChanged) }
                pending.collect { requests ->
                    val request = requests.firstOrNull() ?: return@collect
                    try {
                        when {
                            request.expired() -> issues.tryEmit(NavigationIssue.EXPIRED)
                            !handler(request.command) -> issues.tryEmit(NavigationIssue.REJECTED)
                        }
                    } catch (cancelled: CancellationException) {
                        throw cancelled
                    } catch (_: IllegalArgumentException) {
                        issues.tryEmit(NavigationIssue.INVALID_COMMAND)
                    } catch (_: IllegalStateException) {
                        issues.tryEmit(NavigationIssue.INVALID_COMMAND)
                    } finally {
                        // Synchronous handling and acknowledgement cannot be split by suspension.
                        pending.update { it - request }
                    }
                }
            }
        }
    }
}
