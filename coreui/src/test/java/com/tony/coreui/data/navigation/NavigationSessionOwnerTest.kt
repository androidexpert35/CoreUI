package com.tony.coreui.data.navigation

import com.tony.coreui.presentation.navigation.NavigationCommand
import com.tony.coreui.presentation.navigation.NavigationIssue
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.CoroutineStart
import kotlinx.coroutines.Dispatchers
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
    fun concurrentRouteProducerCannotReviveRetiredManager() = runTest {
        val owner = NavigationSessionOwner()
        val old = owner.replaceSession {}
        val started = CompletableDeferred<Unit>()
        val retired = CompletableDeferred<Unit>()
        val writer = launch(Dispatchers.Default) {
            old.onRouteChanged("before")
            started.complete(Unit)
            repeat(1_000) { old.onRouteChanged("race/$it") }
            retired.await()
            repeat(100) {
                old.onRouteChanged("late/$it")
                assertNull(old.currentRoute.value)
            }
        }
        started.await()
        val fresh = owner.replaceSession {}
        fresh.onRouteChanged("fresh")
        retired.complete(Unit)
        writer.join()
        assertNull(old.currentRoute.value)
        assertEquals("fresh", fresh.currentRoute.value)
    }

    @Test
    fun repeatedHostChangesDeliverEachQueuedCommandOnce() = runTest {
        val owner = NavigationSessionOwner()
        val manager = owner.replaceSession {}
        val delivered = mutableListOf<NavigationCommand>()
        repeat(100) { index ->
            manager.navigate("detail/$index")
            val host = launch {
                manager.collectNavigationCommands(flowOf("home"), delivered::add)
            }
            runCurrent()
            host.cancelAndJoin()
        }
        owner.endSession {}
        assertEquals(List(100) { NavigationCommand.Navigate("detail/$it") }, delivered)
        assertNull(manager.currentRoute.value)
    }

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
    fun cancellationDuringCollectorShutdownCannotLetQueuedLoginSkipCleanup() = runTest {
        val owner = NavigationSessionOwner()
        val old = owner.replaceSession {}
        val host = launch { old.collectNavigationCommands(flowOf("private")) { true } }
        runCurrent()
        val releaseCleanup = CompletableDeferred<Unit>()
        val events = mutableListOf<String>()
        val logout = launch(start = CoroutineStart.UNDISPATCHED) {
            owner.endSession {
                events.add("cleanup")
                releaseCleanup.await()
                events.add("clean")
            }
        }
        val login = async(start = CoroutineStart.UNDISPATCHED) {
            owner.replaceSession { events.add("login") }
        }
        logout.cancel()
        runCurrent()
        assertTrue(host.isCompleted)
        assertNull(owner.manager.value)
        assertTrue(login.isActive)
        assertEquals(listOf("cleanup"), events)
        releaseCleanup.complete(Unit)
        val fresh = login.await()
        assertSame(fresh, owner.manager.value)
        assertEquals(listOf("cleanup", "clean", "login"), events)
    }

    @Test
    fun resetFailureDoesNotPublishOrReactivateAManager() = runTest {
        val owner = NavigationSessionOwner()
        val old = owner.replaceSession {}
        val failure = IllegalStateException()
        val result = runCatching { owner.replaceSession { throw failure } }
        // Coroutine stack-trace recovery may copy the exception with the original as cause.
        val thrown = result.exceptionOrNull()
        assertTrue(thrown is IllegalStateException && (thrown === failure || thrown.cause === failure))
        val login = runCatching { owner.replaceSession {} }
        assertTrue(login.exceptionOrNull() is IllegalStateException)
        assertNull(owner.manager.value)
        old.onRouteChanged("late")
        assertNull(old.currentRoute.value)
        var retried = false
        owner.endSession { retried = true }
        assertTrue(retried)
        assertNotSame(old, owner.replaceSession {})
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
