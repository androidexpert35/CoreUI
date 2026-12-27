package com.tony.coreui.presentation.navigation.compose

import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.repeatOnLifecycle
import androidx.navigation.NavGraph.Companion.findStartDestination
import androidx.navigation.NavHostController
import androidx.navigation.NavOptionsBuilder
import com.tony.coreui.presentation.navigation.NavigationCommand
import com.tony.coreui.presentation.navigation.NavigationManager
import com.tony.coreui.presentation.navigation.ReliableNavigationManager
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.onStart
import kotlinx.coroutines.launch

/**
 * Side-effect composable that connects a [NavigationManager] to a [NavHostController].
 *
 * A [ReliableNavigationManager] drains its queue only while resumed. Legacy managers retain
 * their live command stream. The standard bridge rejects extras. Install a custom collector
 * when commands carry application-specific metadata.
 *
 * Place this composable once at the top of the navigation host hierarchy; it produces no visible
 * UI output.
 *
 * @param navigationManager the manager whose command stream should be observed.
 * @param navController the controller that will execute the commands.
 */
@Composable
fun NavigationCommandBridge(
    navigationManager: NavigationManager,
    navController: NavHostController
) {
    val owner = LocalLifecycleOwner.current
    LaunchedEffect(navigationManager, navController, owner) {
        val routes = navController.currentBackStackEntryFlow
            .map { navController.currentDestination?.route }
            .onStart { emit(navController.currentDestination?.route) }
        val handle: (NavigationCommand) -> Boolean = { command ->
            try {
                navController.handleNavigationCommand(command)
            } finally {
                // Empty stacks have no entry to emit. Also confirm synchronous changes immediately.
                navigationManager.onRouteChanged(navController.currentDestination?.route)
            }
        }
        if (navigationManager is ReliableNavigationManager) {
            owner.lifecycle.repeatOnLifecycle(Lifecycle.State.RESUMED) {
                navigationManager.collectNavigationCommands(routes, handle)
            }
        } else {
            launch { routes.collect(navigationManager::onRouteChanged) }
            navigationManager.navigationCommands.collect { command ->
                // Legacy managers have no diagnostics channel. Keep the stream alive on bad input.
                try {
                    handle(command)
                } catch (cancelled: CancellationException) {
                    throw cancelled
                } catch (_: IllegalArgumentException) {
                    // Invalid destination.
                } catch (_: IllegalStateException) {
                    // Controller not ready.
                }
            }
        }
    }
}

/**
 * Translates a [NavigationCommand] into the corresponding [NavHostController] call.
 *
 * @receiver the controller on which the navigation action is performed.
 * @param command the command to execute.
 * @return true for handled forward requests (including suppressed duplicates), false for
 * unsupported extras, or the controller's own result for backwards navigation.
 */
fun NavHostController.handleNavigationCommand(command: NavigationCommand): Boolean =
    handleNavigationCommand(command) { null }

/**
 * Migrates individual forward destinations to AndroidX type-safe navigation in a custom bridge.
 * [adaptRoute] returns a serializable route object or null to keep the original string.
 * Pop targets continue to use registered route strings. Each object needs a matching native
 * destination in the graph and an application-provided Kotlin serialization plugin.
 */
fun NavHostController.handleNavigationCommand(
    command: NavigationCommand,
    adaptRoute: (String) -> Any?
): Boolean {
    return when (command) {
        is NavigationCommand.Navigate -> {
            if (command.options.extras.isNotEmpty()) return false
            val nativeRoute = adaptRoute(command.route)
            if (!command.options.allowRepeatOnSameRoute && command.options.popUpToRoute == null &&
                isCurrentEntry(command.route, nativeRoute)
            ) return true

            navigateForward(command.route, nativeRoute) {
                launchSingleTop = command.options.launchSingleTop
                restoreState = command.options.restoreState
                command.options.popUpToRoute?.let { route ->
                    popUpTo(route) {
                        inclusive = command.options.popUpToInclusive
                    }
                }
            }
            true
        }

        NavigationCommand.NavigateUp -> navigateUp()

        is NavigationCommand.PopBackStack -> {
            if (command.route == null) {
                popBackStack()
            } else {
                popBackStack(command.route, command.inclusive)
            }
        }

        is NavigationCommand.NavigateAndClearBackStack -> {
            navigateForward(command.route, adaptRoute(command.route)) {
                when {
                    command.popUpToRoute != null -> popUpTo(command.popUpToRoute) {
                        inclusive = command.inclusive
                    }
                    // The initial destination may already have been popped, or occur repeatedly.
                    command.inclusive -> popUpTo(graph.id) { inclusive = true }
                    else -> popUpTo(graph.findStartDestination().id)
                }
                launchSingleTop = true
            }
            true
        }
    }
}

private fun NavHostController.navigateForward(
    route: String,
    nativeRoute: Any?,
    options: NavOptionsBuilder.() -> Unit
) {
    if (nativeRoute == null) navigate(route, options) else navigate(nativeRoute, options)
}

private fun NavHostController.isCurrentEntry(route: String, nativeRoute: Any?): Boolean {
    val current = currentBackStackEntry ?: return false
    val match = try {
        if (nativeRoute == null) getBackStackEntry(route) else getBackStackEntry(nativeRoute)
    } catch (_: IllegalArgumentException) {
        return false
    }
    if (match !== current) return false
    if (nativeRoute != null) return true

    // AndroidX compares parsed, typed arguments but treats omitted query keys as wildcards.
    // A request without an optional filter must still leave a currently filtered screen.
    val pattern = current.destination.route ?: return false
    if ('?' !in pattern) return true
    val supplied = route.substringAfter('?', "").substringBefore('#')
        .split('&').map { it.substringBefore('=') }.toSet()
    val args = current.arguments ?: return true
    return pattern.substringAfter('?').split('&').all { part ->
        val key = part.substringBefore('=')
        val name = part.substringAfter('=').removeSurrounding("{", "}")
        val argument = current.destination.arguments[name]
        key in supplied || argument == null || !args.containsKey(name) ||
            argument.type.valueEquals(argument.type[args, name], argument.defaultValue)
    }
}
