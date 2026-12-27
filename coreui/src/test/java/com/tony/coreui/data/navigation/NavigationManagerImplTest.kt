package com.tony.coreui.data.navigation

import com.tony.coreui.presentation.navigation.NavigationCommand
import com.tony.coreui.presentation.navigation.NavigationIssue
import com.tony.coreui.presentation.navigation.NavigationOptions
import kotlinx.coroutines.cancelAndJoin
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.async
import kotlinx.coroutines.flow.emptyFlow
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.flow.take
import kotlinx.coroutines.flow.toList
import kotlinx.coroutines.launch
import kotlinx.coroutines.test.UnconfinedTestDispatcher
import kotlinx.coroutines.test.advanceUntilIdle
import kotlinx.coroutines.test.runTest
import kotlin.time.Duration.Companion.seconds
import kotlin.time.TestTimeSource
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

@OptIn(ExperimentalCoroutinesApi::class)
class NavigationManagerImplTest {

    @Test
    fun navigate_emitsLiveCommandButWaitsForHostConfirmation() = runTest {
        val manager = NavigationManagerImpl()
        val commands = async(UnconfinedTestDispatcher(testScheduler)) {
            manager.navigationCommands.take(1).toList()
        }

        manager.navigate(
            route = "details/42",
            options = NavigationOptions(launchSingleTop = true)
        )
        advanceUntilIdle()

        assertNull(manager.currentRoute.value)
        assertEquals(
            listOf(
                NavigationCommand.Navigate(
                    route = "details/42",
                    options = NavigationOptions(launchSingleTop = true)
                )
            ),
            commands.await()
        )
    }

    @Test
    fun popBackStack_emitsPopCommandWithoutChangingCurrentRoute() = runTest {
        val manager = NavigationManagerImpl()
        manager.onRouteChanged("home")
        val commands = async(UnconfinedTestDispatcher(testScheduler)) {
            manager.navigationCommands.take(1).toList()
        }

        manager.popBackStack(route = null, inclusive = false)
        advanceUntilIdle()

        assertEquals("home", manager.currentRoute.value)
        assertEquals(
            listOf(NavigationCommand.PopBackStack(route = null, inclusive = false)),
            commands.await()
        )
    }

    @Test
    fun onRouteChanged_acceptsNullRoute() {
        val manager = NavigationManagerImpl()

        manager.onRouteChanged(null)

        assertNull(manager.currentRoute.value)
    }

    @Test
    fun beforeAttachment_andBetweenHosts_areHandledOnceInOrder() = runTest {
        val manager = NavigationManagerImpl()
        val received = mutableListOf<String>()
        manager.navigate("album/42")
        manager.navigateUp()
        manager.navigateUp()
        assertNull(manager.currentRoute.value)
        val first = backgroundScope.launch(UnconfinedTestDispatcher(testScheduler)) {
            manager.collectNavigationCommands(flowOf("home")) { command ->
                received.add("first:$command")
            }
        }
        val second = backgroundScope.launch(UnconfinedTestDispatcher(testScheduler)) {
            manager.collectNavigationCommands(flowOf("restored")) { command ->
                received.add("second:$command")
            }
        }
        assertEquals("home", manager.currentRoute.value)
        assertEquals(
            listOf(
                "first:${NavigationCommand.Navigate("album/42")}",
                "first:${NavigationCommand.NavigateUp}",
                "first:${NavigationCommand.NavigateUp}"
            ),
            received
        )
        first.cancelAndJoin()
        assertEquals("restored", manager.currentRoute.value)
        manager.navigateUp()
        assertEquals("second:${NavigationCommand.NavigateUp}", received.last())
        second.cancelAndJoin()
        manager.popBackStack()
        backgroundScope.launch(UnconfinedTestDispatcher(testScheduler)) {
            manager.collectNavigationCommands(emptyFlow()) { command ->
                received.add("third:$command")
            }
        }
        assertEquals(5, received.size)
        assertEquals("third:${NavigationCommand.PopBackStack(null, false)}", received.last())
    }

    @Test
    fun queueIsBounded_andExpiredRequestsFreeCapacity() = runTest {
        val clock = TestTimeSource()
        val manager = NavigationManagerImpl(clock)
        val issues = mutableListOf<NavigationIssue>()
        backgroundScope.launch(UnconfinedTestDispatcher(testScheduler)) {
            manager.diagnostics.collect { issues.add(it) }
        }
        repeat(33) { manager.navigate("album/$it") }
        assertEquals(listOf(NavigationIssue.QUEUE_FULL), issues)
        clock += 30.seconds
        manager.navigate("fresh")
        val received = mutableListOf<NavigationCommand>()
        backgroundScope.launch(UnconfinedTestDispatcher(testScheduler)) {
            manager.collectNavigationCommands(emptyFlow()) { received.add(it) }
        }
        assertEquals(32, issues.count { it == NavigationIssue.EXPIRED })
        assertEquals(listOf(NavigationCommand.Navigate("fresh")), received)
    }

    @Test
    fun expiredAndRejectedCommands_doNotBlockLaterRequests() = runTest {
        val clock = TestTimeSource()
        val manager = NavigationManagerImpl(clock)
        val issues = mutableListOf<NavigationIssue>()
        backgroundScope.launch(UnconfinedTestDispatcher(testScheduler)) {
            manager.diagnostics.collect { issues.add(it) }
        }
        manager.navigate("expired")
        clock += 31.seconds
        val received = mutableListOf<NavigationCommand>()
        backgroundScope.launch(UnconfinedTestDispatcher(testScheduler)) {
            manager.collectNavigationCommands(flowOf("home")) {
                when (it) {
                    NavigationCommand.NavigateUp -> false
                    is NavigationCommand.PopBackStack -> throw IllegalArgumentException()
                    else -> received.add(it)
                }
            }
        }
        manager.navigateUp()
        manager.popBackStack()
        manager.navigateAndClearBackStack("home")
        assertEquals(
            listOf(NavigationIssue.EXPIRED, NavigationIssue.REJECTED, NavigationIssue.INVALID_COMMAND),
            issues
        )
        assertEquals(listOf(NavigationCommand.NavigateAndClearBackStack("home", null, true)), received)
    }

    @Test
    fun navigate_sameRouteCanStillEmitWhenExplicitlyAllowed() = runTest {
        val manager = NavigationManagerImpl()
        manager.onRouteChanged("home")
        val commands = async(UnconfinedTestDispatcher(testScheduler)) {
            manager.navigationCommands.take(1).toList()
        }

        manager.navigate(
            route = "home",
            options = NavigationOptions(allowRepeatOnSameRoute = true)
        )
        advanceUntilIdle()

        assertEquals("home", manager.currentRoute.value)
        assertEquals(
            listOf(
                NavigationCommand.Navigate(
                    route = "home",
                    options = NavigationOptions(allowRepeatOnSameRoute = true)
                )
            ),
            commands.await()
        )
    }
}
