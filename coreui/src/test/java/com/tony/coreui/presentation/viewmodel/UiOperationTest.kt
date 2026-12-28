package com.tony.coreui.presentation.viewmodel

import androidx.lifecycle.viewModelScope
import com.tony.coreui.domain.resource.Resource
import com.tony.coreui.presentation.state.UIStatus
import kotlinx.coroutines.*
import kotlinx.coroutines.test.*
import org.junit.After
import org.junit.Assert.*
import org.junit.Before
import org.junit.Test
import java.util.concurrent.TimeoutException
import kotlin.coroutines.ContinuationInterceptor

@OptIn(ExperimentalCoroutinesApi::class)
class UiOperationTest {
    private val main = StandardTestDispatcher()
    @Before fun setup() = Dispatchers.setMain(main)
    @After fun reset() = Dispatchers.resetMain()

    private class Model(
        private val received: MutableList<Any> = mutableListOf(),
        observer: UiOperationObserver? = null
    ) : BaseViewModel<Unit, Unit, Unit>() {
        val a = uiOperation<String>(observer = observer)
        val b = uiOperation<String>()
        val save = uiOperation<String>(UiRequestPolicy.SINGLE_FLIGHT, observer)
        override fun handleEvent(event: Unit) = Unit
        override fun mapErrorObject(errorObject: Any, retryAction: (() -> Unit)?) =
            super.mapErrorObject(errorObject, retryAction).also { received += errorObject }
    }

    @Test fun burstOfReplacementsPublishesOnlyFinalFilterAndCountsEveryOutcome() = runTest(main) {
        val outcomes = mutableListOf<UiOperationObserver.Outcome>()
        val model = Model { event, _ -> outcomes += event }
        val mapped = mutableListOf<Int>()
        repeat(100) { index ->
            model.a.load(
                fetch = { delay(10); Resource.Success(index) },
                map = { mapped += it; it.toString() }
            )
            runCurrent()
        }
        advanceUntilIdle()
        assertEquals(listOf(99), mapped)
        assertEquals("99", model.a.state.value.data)
        assertEquals(99, outcomes.count { it == UiOperationObserver.Outcome.REPLACED })
        assertEquals(1, outcomes.count { it == UiOperationObserver.Outcome.SUCCESS })
        assertEquals(100, outcomes.size)
    }

    @Test fun observerDoesNotChangeResultsOrExposePayloads() = runTest(main) {
        val outcomes = mutableListOf<UiOperationObserver.Outcome>()
        val model = Model { event, elapsed ->
            assertTrue(elapsed >= 0)
            outcomes += event
            error("broken reporter")
        }
        model.a.load({ delay(100); Resource.Success("old") }, { it })
        model.save.load({ delay(100); Resource.Success("save") }, { it })
        runCurrent()
        model.a.load({ Resource.Success("new") }, { it })
        model.save.load({ Resource.Success("duplicate") }, { it })
        model.save.cancel()
        advanceUntilIdle()
        assertEquals("new", model.a.state.value.data)
        assertEquals(UIStatus.IDLE, model.save.state.value.status)
        assertEquals(listOf("CANCELLED", "IGNORED", "REPLACED", "SUCCESS"), outcomes.map { it.name }.sorted())
    }

    @Test fun independentSectionsAndOwnersInEitherOrder() = runTest(main) {
        for (firstFails in listOf(true, false)) {
            val model = Model()
            val other = Model()
            model.a.load({ delay(if (firstFails) 1 else 10); Resource.Error() }, { "never" })
            model.b.load({ delay(if (firstFails) 10 else 1); Resource.Success("B") }, { it })
            runCurrent()
            assertEquals(UIStatus.LOADING, model.a.state.value.status)
            assertEquals(UIStatus.LOADING, model.b.state.value.status)
            advanceUntilIdle()
            assertEquals(UIStatus.ERROR, model.a.state.value.status)
            assertEquals("B", model.b.state.value.data)
            assertEquals(UIStatus.IDLE, model.uiState.value.status)
            assertEquals(UIStatus.IDLE, other.b.state.value.status)
        }
    }

    @Test fun retryReadsCurrentFilterAndOnlyChangesFailedSection() = runTest(main) {
        val model = Model()
        var filter = "old"
        fun read() = model.a.load({ Resource.Success(filter) }, { it })
        read()
        runCurrent()
        model.a.load({ Resource.Error() }, { "never" }, ::read)
        model.b.load({ Resource.Success("B") }, { error("private") })
        runCurrent()
        assertEquals("old", model.a.state.value.data)
        val second = model.b.state.value
        assertEquals(UIStatus.ERROR, second.status)
        assertFalse(second.error.toString().contains("private"))
        filter = "new"
        model.a.state.value.error!!.retryAction!!.invoke()
        runCurrent()
        assertEquals("new", model.a.state.value.data)
        assertSame(second, model.b.state.value)
    }

    @Test fun staleRetryCannotDisplaceNewerWorkOrSuccess() = runTest(main) {
        val model = Model()
        var retries = 0
        model.a.load({ Resource.Error() }, { "never" }, { retries++ })
        runCurrent()
        val retry = requireNotNull(model.a.state.value.error?.retryAction)
        model.a.load({ delay(20); Resource.Success("B") }, { it })
        runCurrent()
        retry()
        runCurrent()
        assertEquals(0, retries)
        model.a.cancel()
        runCurrent()
        retry()
        runCurrent()
        assertEquals(1, retries)
        model.a.load({ Resource.Success("C") }, { it })
        runCurrent()
        retry()
        runCurrent()
        assertEquals(1, retries)
        assertEquals("C", model.a.state.value.data)
    }

    @Test fun replacementAndCancellationRestoreLastSettledData() = runTest(main) {
        val model = Model()
        model.a.load({ Resource.Success("initial") }, { it })
        runCurrent()
        model.a.load({ withContext(NonCancellable) { delay(10) }; Resource.Error() }, { "old" })
        runCurrent()
        model.a.load({ delay(100); Resource.Success("new") }, { it })
        model.b.load({ delay(20); Resource.Success("B") }, { it })
        runCurrent()
        advanceTimeBy(15)
        assertEquals(UIStatus.LOADING, model.a.state.value.status)
        model.a.cancel()
        advanceUntilIdle()
        assertEquals("initial", model.a.state.value.data)
        assertEquals(UIStatus.SUCCESS, model.a.state.value.status)
        assertEquals("B", model.b.state.value.data)
    }

    @Test fun timeoutInsideFetchOrMappingIsAFailureWithRetry() = runTest(main) {
        val outcomes = mutableListOf<UiOperationObserver.Outcome>()
        val received = mutableListOf<Any>()
        val model = Model(received) { event, _ -> outcomes += event }
        var limit = 10L
        fun read() {
            model.a.load({ withTimeout(limit) { delay(20); Resource.Success("fresh") } }, { it }, ::read)
        }
        read()
        advanceUntilIdle()
        assertEquals(UIStatus.ERROR, model.a.state.value.status)
        assertTrue(received.single() is TimeoutException)
        limit = 30
        requireNotNull(model.a.state.value.error?.retryAction)()
        advanceUntilIdle()
        assertEquals("fresh", model.a.state.value.data)
        model.a.loadOn<String>({ Resource.Success("x") }, main) { withTimeout(10) { awaitCancellation() } }
        advanceUntilIdle()
        assertEquals(UIStatus.ERROR, model.a.state.value.status)
        assertEquals("fresh", model.a.state.value.data)
        assertEquals(
            listOf(
                UiOperationObserver.Outcome.FAILURE,
                UiOperationObserver.Outcome.SUCCESS,
                UiOperationObserver.Outcome.FAILURE
            ),
            outcomes
        )
    }

    @Test fun lateTimeoutOfReplacedOrCancelledRequestIsIgnored() = runTest(main) {
        val received = mutableListOf<Any>()
        val outcomes = mutableListOf<UiOperationObserver.Outcome>()
        val model = Model(received) { event, _ -> outcomes += event }
        suspend fun late(): Resource<String> = withContext(NonCancellable) {
            withTimeout(10) { awaitCancellation() }
        }
        model.a.load({ late() }, { it })
        runCurrent()
        model.a.load({ Resource.Success("new") }, { it })
        advanceUntilIdle()
        assertEquals("new", model.a.state.value.data)
        model.a.load({ late() }, { it })
        runCurrent()
        model.a.cancel()
        advanceUntilIdle()
        assertEquals(UIStatus.SUCCESS, model.a.state.value.status)
        model.a.load({ late() }, { it })
        runCurrent()
        model.viewModelScope.cancel()
        advanceUntilIdle()
        assertTrue(received.isEmpty())
        assertEquals(1, outcomes.count { it == UiOperationObserver.Outcome.REPLACED })
        assertEquals(2, outcomes.count { it == UiOperationObserver.Outcome.CANCELLED })
        assertEquals(0, outcomes.count { it == UiOperationObserver.Outcome.FAILURE })
    }

    @Test fun singleFlightReleasesAfterErrorAndCancellation() = runTest(main) {
        val model = Model()
        var starts = 0
        fun save() = model.save.load({ starts++; delay(10); Resource.Error() }, { "never" })
        save()
        save()
        advanceUntilIdle()
        assertEquals(1, starts)
        save()
        runCurrent()
        model.save.cancel()
        runCurrent()
        assertEquals(UIStatus.ERROR, model.save.state.value.status)
        save()
        advanceUntilIdle()
        assertEquals(3, starts)
    }

    @Test fun workerMappingIsOptInAndDisposalPreventsPublication() = runTest(main) {
        val worker = StandardTestDispatcher(testScheduler, "worker")
        val model = Model()
        var entered = false
        model.a.loadOn({ Resource.Success("A") }, worker) {
            assertSame(worker, currentCoroutineContext()[ContinuationInterceptor])
            entered = true
            withContext(NonCancellable) { delay(10) }
            it
        }
        runCurrent()
        assertTrue(entered)
        model.viewModelScope.cancel()
        advanceUntilIdle()
        assertEquals(UIStatus.IDLE, model.a.state.value.status)
        assertNull(model.a.state.value.data)
    }

    @Test fun staleWorkerCannotReplaceNewSuccessAndWorkerErrorsAreMapped() = runTest(main) {
        val worker = StandardTestDispatcher(testScheduler)
        val model = Model()
        model.a.loadOn({ Resource.Success("old") }, worker) {
            withContext(NonCancellable) { delay(10) }
            it
        }
        runCurrent()
        model.a.load({ Resource.Success("new") }, { it })
        model.b.loadOn({ Resource.Success("bad") }, worker) { error("private") }
        advanceUntilIdle()
        assertEquals("new", model.a.state.value.data)
        assertEquals(UIStatus.ERROR, model.b.state.value.status)
    }
}
