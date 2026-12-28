package com.tony.coreui.data.navigation

import com.tony.coreui.presentation.navigation.NavigationCommand
import com.tony.coreui.presentation.navigation.NavigationOptions
import com.tony.coreui.presentation.navigation.ReliableNavigationManager
import kotlinx.coroutines.Job
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.job
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import kotlin.coroutines.coroutineContext
import kotlin.time.TimeSource

/**
 * Retain one owner per host across rotation. Give each producer the manager for its own
 * session, never a lookup of the latest manager. Use the reliable bridge exclusively.
 *
 * Run transitions from a scope that outlives the old host and its producers. A transition
 * waits for any in-flight handler, so never block a handler waiting for the transition.
 */
class NavigationSessionOwner internal constructor(private val clock: TimeSource) {

    constructor() : this(TimeSource.Monotonic)

    private val transitions = Mutex()
    private val current = MutableStateFlow<SessionManager?>(null)
    private var resetRequired = false

    /** Null before first login, during reset, after logout or if reset fails. */
    val manager: StateFlow<ReliableNavigationManager?> = current.asStateFlow()

    /**
     * Retire the previous manager, then run [resetHost] to stop app producers, detach the
     * previous host and discard its stack. Publish a new manager only after reset succeeds.
     * On first login with a clean host, pass an empty reset. Cleanup is non-cancellable
     * once started. If it throws, replacements fail until [endSession] retries successfully.
     */
    suspend fun replaceSession(resetHost: suspend () -> Unit): ReliableNavigationManager =
        transitions.withLock {
            check(!resetRequired) { "Retry failed host cleanup with endSession before login" }
            reset(resetHost)
            SessionManager(NavigationManagerImpl(clock)).also { current.value = it }
        }

    /** Retire the current session and run the same app cleanup as [replaceSession]. */
    suspend fun endSession(resetHost: suspend () -> Unit) {
        transitions.withLock { reset(resetHost) }
    }

    private suspend fun reset(resetHost: suspend () -> Unit) {
        coroutineContext.ensureActive()
        resetRequired = true
        withContext(NonCancellable) {
            val previous = current.value
            current.value = null
            previous?.stop()
            resetHost()
            resetRequired = false
        }
        coroutineContext.ensureActive()
    }

    private class SessionManager(manager: NavigationManagerImpl) : ReliableNavigationManager {
        override val navigationCommands = manager.navigationCommands
        override val currentRoute = manager.currentRoute
        override val diagnostics = manager.diagnostics

        private val host = Mutex()
        private val routeLock = Any()

        @Volatile
        private var active: NavigationManagerImpl? = manager

        @Volatile
        private var collector: Job? = null

        override suspend fun collectNavigationCommands(
            routes: Flow<String?>,
            handler: (NavigationCommand) -> Boolean
        ) {
            host.withLock {
                coroutineScope {
                    // Register before reading active. Either stop sees this job or we see null.
                    collector = coroutineContext.job
                    try {
                        active?.collectNavigationCommands(routes, handler)
                    } finally {
                        collector = null
                    }
                }
            }
        }

        suspend fun stop() {
            val previous = synchronized(routeLock) { active.also { active = null } }
            collector?.cancel()
            // Includes route collection and any synchronous command already in progress.
            host.withLock { previous?.onRouteChanged(null) }
        }

        override fun navigate(route: String, options: NavigationOptions) {
            active?.navigate(route, options)
        }

        override fun navigateUp() {
            active?.navigateUp()
        }

        override fun popBackStack(route: String?, inclusive: Boolean) {
            active?.popBackStack(route, inclusive)
        }

        override fun navigateAndClearBackStack(route: String, popUpToRoute: String?, inclusive: Boolean) {
            active?.navigateAndClearBackStack(route, popUpToRoute, inclusive)
        }

        override fun onRouteChanged(route: String?) {
            synchronized(routeLock) { active?.onRouteChanged(route) }
        }
    }
}
