package com.tony.coreui.data.navigation

import com.tony.coreui.presentation.navigation.NavigationCommand
import com.tony.coreui.presentation.navigation.NavigationIssue
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.CoroutineStart
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.async
import kotlinx.coroutines.cancelAndJoin
import kotlinx.coroutines.flow.emptyFlow
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.flow.toList
import kotlinx.coroutines.launch
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest
import kotlin.time.Duration.Companion.seconds
import kotlin.time.TestTimeSource
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotSame
import org.junit.Assert.assertNull
import org.junit.Assert.assertSame
import org.junit.Assert.assertTrue
import org.junit.Test

@OptIn(ExperimentalCoroutinesApi::class)
class NavigationSessionOwnerTest {

    @Test
    fun rotationKeepsDetachedCommandsButProcessRecreationStartsEmpty() = runTest {
        val owner = NavigationSessionOwner()
        val manager = owner.replaceSession {}
        val delivered = mutableListOf<NavigationCommand>()
        val first = launch {
            manager.collectNavigationCommands(flowOf("home"), delivered::add)
        }
        runCurrent()
        assertEquals("home", manager.currentRoute.value)
        first.cancelAndJoin()

        manager.navigate("detail/1")
        assertSame(manager, owner.manager.value)
        val rotated = launch {
            manager.collectNavigationCommands(flowOf("home"), delivered::add)
        }
        runCurrent()
        assertEquals(listOf(NavigationCommand.Navigate("detail/1")), delivered)
        rotated.cancelAndJoin()

        manager.navigateUp()
        val recreated = NavigationSessionOwner()
        assertNull(recreated.manager.value)
        val restored = recreated.replaceSession {}
        assertNull(restored.currentRoute.value)
        val host = launch { restored.collectNavigationCommands(emptyFlow(), delivered::add) }
        runCurrent()
        assertEquals(1, delivered.size)
        host.cancelAndJoin()
    }

    @Test
    fun logoutSerializesImmediateLoginAndLateProducerCannotReachEitherHost() = runTest {
        val owner = NavigationSessionOwner()
        val old = owner.replaceSession {}
        old.navigate("private")
        old.onRouteChanged("old")
        val reset = CompletableDeferred<Unit>()
        val logout = launch { owner.endSession { reset.await() } }
        val login = async { owner.replaceSession {} }
        runCurrent()
        assertNull(owner.manager.value)
        assertNull(old.currentRoute.value)
        assertTrue(login.isActive)
        reset.complete(Unit)
        logout.join()
        val fresh = login.await()
        assertNotSame(old, fresh)
        assertNull(fresh.currentRoute.value)

        val delivered = mutableListOf<NavigationCommand>()
        val staleHost = launch {
            old.collectNavigationCommands(flowOf("stale"), delivered::add)
        }
        val host = launch {
            fresh.collectNavigationCommands(flowOf("login"), delivered::add)
        }
        runCurrent()
        old.navigate("late")
        old.navigateUp()
        old.popBackStack()
        old.navigateAndClearBackStack("private")
        old.onRouteChanged("stale")
        fresh.navigate("home")
        runCurrent()
        assertTrue(staleHost.isCompleted)
        assertNull(old.currentRoute.value)
        assertEquals("login", fresh.currentRoute.value)
        assertEquals(listOf(NavigationCommand.Navigate("home")), delivered)
        host.cancelAndJoin()
    }

    @Test
    fun switchDuringDeliveryWaitsForHandlerAndDiscardsRemainingQueue() = runTest {
        val owner = NavigationSessionOwner()
        val old = owner.replaceSession {}
        val events = mutableListOf<String>()
        old.navigate("first")
        old.navigate("second")
        val host = launch {
            old.collectNavigationCommands(flowOf("private")) { command ->
                events.add((command as NavigationCommand.Navigate).route)
                this@runTest.launch(start = CoroutineStart.UNDISPATCHED) {
                    owner.replaceSession {
                        assertNull(owner.manager.value)
                        assertNull(old.currentRoute.value)
                        events.add("reset")
                    }
                    events.add("published")
                }
                events.add("handler finished")
                true
            }
        }
        runCurrent()
        assertTrue(host.isCompleted)
        assertEquals(listOf("first", "handler finished", "reset", "published"), events)
        assertNotSame(old, owner.manager.value)
    }

    @Test
    fun resetFailureDoesNotPublishOrReactivateAManager() = runTest {
        val owner = NavigationSessionOwner()
        val old = owner.replaceSession {}
        val failure = IllegalStateException()
        val result = runCatching { owner.replaceSession { throw failure } }
        assertSame(failure, result.exceptionOrNull())
        assertNull(owner.manager.value)
        old.onRouteChanged("late")
        assertNull(old.currentRoute.value)
    }

    @Test
    fun fullAndExpiredQueueStillUsesExistingLimitsAndResetStartsFresh() = runTest {
        val time = TestTimeSource()
        val owner = NavigationSessionOwner(time)
        val old = owner.replaceSession {}
        val issues = mutableListOf<NavigationIssue>()
        val observer = launch { old.diagnostics.toList(issues) }
        runCurrent()
        old.navigate("expired")
        time += 30.seconds
        repeat(33) { old.navigate("detail/$it") }
        runCurrent()
        assertEquals(listOf(NavigationIssue.EXPIRED, NavigationIssue.QUEUE_FULL), issues)
        observer.cancelAndJoin()

        val fresh = owner.replaceSession {}
        fresh.navigateUp()
        val delivered = mutableListOf<NavigationCommand>()
        val host = launch { fresh.collectNavigationCommands(emptyFlow(), delivered::add) }
        runCurrent()
        assertEquals(listOf(NavigationCommand.NavigateUp), delivered)
        host.cancelAndJoin()
    }
}
