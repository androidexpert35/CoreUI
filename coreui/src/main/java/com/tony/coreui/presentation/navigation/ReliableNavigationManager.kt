package com.tony.coreui.presentation.navigation

import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.SharedFlow

/**
 * Delivers pending commands to one host at a time, including those requested before attachment.
 *
 * Scope one manager to one host. Use [collectNavigationCommands] instead of collecting the
 * compatibility stream [navigationCommands] in a custom bridge. Supply a flow that reports
 * the current destination at attachment and every subsequent back-stack change.
 */
interface ReliableNavigationManager : NavigationManager {
    /** Replay-free, best-effort failure notifications. No route, arguments or exception data. */
    val diagnostics: SharedFlow<NavigationIssue>

    /**
     * Executes commands in order until cancelled. A second host waits for the first to detach.
     * [handler] runs synchronously on the collector's context. Return true for a handled command
     * (including an intentional no-op), false for a rejection. Rejections are never retried.
     */
    suspend fun collectNavigationCommands(
        routes: Flow<String?>,
        handler: (NavigationCommand) -> Boolean
    )
}
