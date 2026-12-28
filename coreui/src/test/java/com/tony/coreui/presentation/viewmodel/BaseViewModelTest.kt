package com.tony.coreui.presentation.viewmodel

import androidx.annotation.PluralsRes
import androidx.annotation.StringRes
import com.tony.coreui.R
import com.tony.coreui.data.strings.StringResolver
import com.tony.coreui.domain.resource.Resource
import com.tony.coreui.domain.resource.ResourceError
import com.tony.coreui.presentation.error.DefaultUiErrorMapper
import com.tony.coreui.presentation.error.UiDiagnostics
import com.tony.coreui.presentation.error.UiErrorCode
import com.tony.coreui.presentation.error.UiErrorMapper
import com.tony.coreui.presentation.state.UIError
import com.tony.coreui.presentation.state.UIErrorDisplayMode
import com.tony.coreui.presentation.state.UIStatus
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.delay
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.advanceTimeBy
import kotlinx.coroutines.test.advanceUntilIdle
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest
import kotlinx.coroutines.test.setMain
import kotlinx.coroutines.withContext
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertSame
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test

@OptIn(ExperimentalCoroutinesApi::class)
class BaseViewModelTest {

    private val dispatcher = StandardTestDispatcher()

    @Before
    fun setUp() {
        Dispatchers.setMain(dispatcher)
    }

    @After
    fun tearDown() {
        Dispatchers.resetMain()
    }

    @Test
    fun resourceErrorsUseInjectedStringResolverByDefault() = runTest(dispatcher) {
        val viewModel = TestViewModel(
            stringResolver = FakeStringResolver(
                values = mapOf(
                    R.string.coreui_error_network_title to "Custom network title",
                    R.string.coreui_error_network_message to "Custom network message"
                )
            )
        )

        viewModel.triggerError(Resource.Error(ResourceError.NetworkError(message = "")))

        val state = viewModel.uiState.value
        assertEquals(UIStatus.ERROR, state.status)
        assertEquals("Custom network title", state.error?.title)
        assertEquals("Custom network message", state.error?.message)
        assertTrue(state.showErrorDialog)
    }

    @Test
    fun customMapperCanSuppressBuiltInDialogRendering() = runTest(dispatcher) {
        val viewModel = TestViewModel(
            uiErrorMapper = object : UiErrorMapper {
                override fun map(errorObject: Any, retryAction: (() -> Unit)?): UIError {
                    return UIError(
                        title = "Full screen",
                        message = "Render me elsewhere",
                        displayMode = UIErrorDisplayMode.FULL_SCREEN,
                        retryAction = retryAction
                    )
                }

                override fun mapResourceError(
                    resource: ResourceError?,
                    retryAction: (() -> Unit)?
                ): UIError = map(resource ?: ResourceError.UnknownError, retryAction)
            }
        )

        viewModel.triggerError(IllegalStateException("boom"))

        val state = viewModel.uiState.value
        assertEquals(UIStatus.ERROR, state.status)
        assertEquals(UIErrorDisplayMode.FULL_SCREEN, state.error?.displayMode)
        assertFalse(state.showErrorDialog)
    }

    @Test
    fun completionRunsOnceOnMainAfterPublicationAndKeepsFailureHooks() = runTest(dispatcher) {
        val main = Thread.currentThread()
        val model = TestViewModel()
        val outcomes = mutableListOf<Boolean>()
        val retry: () -> Unit = {}
        var transformed = 0
        val fetches = listOf<suspend () -> Resource<String>>(
            { Resource.Success("loaded") },
            { Resource.Error() },
            { throw IllegalStateException("private") }
        )
        for (fetch in fetches) {
            model.load(
                retry = retry,
                transform = { transformed++; "fallback" },
                completion = { success ->
                    outcomes += success
                    assertSame(main, Thread.currentThread())
                    val state = model.uiState.value
                    assertEquals(if (success) UIStatus.SUCCESS else UIStatus.ERROR, state.status)
                    assertEquals(if (success) "loaded" else "fallback", state.data)
                    if (!success) assertSame(retry, state.error?.retryAction)
                },
                fetch = fetch
            )
            runCurrent()
        }
        assertEquals(listOf(true, false, false), outcomes)
        assertEquals(2, transformed)
        assertEquals(List(2) { UiDiagnostics.Event.REQUEST_FAILED }, model.events)
    }

    @Test
    fun throwingCallbackCannotConvertSuccessToFailureOrCallItselfAgain() = runTest(dispatcher) {
        val model = TestViewModel()
        val outcomes = mutableListOf<Boolean>()
        model.load(completion = {
            outcomes += it
            error("private")
        }) { Resource.Success("ok") }
        runCurrent()
        assertEquals(listOf(true), outcomes)
        assertEquals(UIStatus.SUCCESS, model.uiState.value.status)
        assertEquals(listOf(UiDiagnostics.Event.COMPLETION_FAILED), model.events)
    }

    @Test
    fun cancellationClearsOwnedLoadingWithoutErrorOrCompletion() = runTest(dispatcher) {
        val model = TestViewModel()
        var completed = false
        model.load(completion = { completed = true }) { throw CancellationException() }
        runCurrent()
        assertFalse(completed)
        assertEquals(UIStatus.IDLE, model.uiState.value.status)
        assertNull(model.uiState.value.error)
        assertTrue(model.events.isEmpty())
    }

    @Test
    fun unkeyedRefreshDoesNotCancelAWriteOrAllowItsLateResultToReplaceData() = runTest(dispatcher) {
        val model = TestViewModel()
        val outcomes = mutableListOf<Boolean>()
        var saved = false
        model.load(completion = { outcomes += it }) {
            delay(100)
            saved = true
            Resource.Success("stale")
        }
        runCurrent()
        model.load(completion = { outcomes += it }) { Resource.Success("new") }
        advanceUntilIdle()
        assertTrue(saved)
        assertEquals(listOf(true, true), outcomes)
        assertEquals("new", model.uiState.value.data)
    }

    @Test
    fun cancelledErrorTransformCannotPublishFallbackOrComplete() = runTest(dispatcher) {
        val model = TestViewModel()
        lateinit var job: kotlinx.coroutines.Job
        var completed = false
        model.load(
            transform = {
                job.cancel()
                error("failed after cancellation")
            },
            completion = { completed = true }
        ) {
            job = kotlinx.coroutines.currentCoroutineContext()[kotlinx.coroutines.Job]!!
            Resource.Error()
        }
        runCurrent()
        assertEquals(UIStatus.IDLE, model.uiState.value.status)
        assertNull(model.uiState.value.error)
        assertFalse(completed)
        assertTrue(model.events.isEmpty())
    }

    @Test
    fun brokenReporterAndErrorTransformCannotSkipCompletionOrLoseExistingData() = runTest(dispatcher) {
        val model = TestViewModel(sink = UiDiagnostics { error("broken reporter") })
        val outcomes = mutableListOf<Boolean>()
        model.load { Resource.Success("existing") }
        runCurrent()
        model.load(
            transform = { error("broken transform") },
            completion = {
                outcomes += it
                error("broken callback")
            }
        ) { Resource.Error() }
        advanceUntilIdle()
        assertEquals(listOf(false), outcomes)
        assertEquals(UIStatus.ERROR, model.uiState.value.status)
        assertTrue(model.uiState.value.showErrorDialog)
        assertEquals("existing", model.uiState.value.data)
    }

    @Test
    fun uncooperativeOldSuccessOrFailureCannotOverwriteNewSuccess() = runTest(dispatcher) {
        for (old in listOf(Resource.Success("old"), Resource.Error())) {
            val model = TestViewModel()
            val outcomes = mutableListOf<Boolean>()
            model.load(key = "search", completion = { outcomes += it }) {
                withContext(NonCancellable) { delay(100) }
                old
            }
            runCurrent()
            model.load(key = "search", completion = { outcomes += it }) {
                delay(1)
                Resource.Success("new")
            }
            advanceUntilIdle()
            assertEquals(listOf(true), outcomes)
            assertEquals("new", model.uiState.value.data)
            assertEquals(UIStatus.SUCCESS, model.uiState.value.status)
            assertFalse(model.uiState.value.showErrorDialog)
            assertTrue(model.events.isEmpty())
        }
    }

    @Test
    fun staleFetchCannotClearCurrentLoadingOrHideNewError() = runTest(dispatcher) {
        val model = TestViewModel()
        model.load {
            withContext(NonCancellable) { delay(10) }
            throw IllegalStateException("old")
        }
        runCurrent()
        model.load {
            withContext(NonCancellable) { delay(100) }
            Resource.Success("old")
        }
        runCurrent()
        model.load {
            delay(50)
            Resource.Error()
        }
        advanceTimeBy(20)
        assertEquals(UIStatus.LOADING, model.uiState.value.status)
        assertNull(model.uiState.value.error)
        advanceUntilIdle()
        assertTrue(model.uiState.value.showErrorDialog)
        assertEquals(UIStatus.ERROR, model.uiState.value.status)
        assertEquals(listOf(UiDiagnostics.Event.REQUEST_FAILED), model.events)
    }

    @Test
    fun singleFlightIgnoresDuplicatesAndReleasesKeyWhileOtherKeysRun() = runTest(dispatcher) {
        val model = TestViewModel()
        var starts = 0
        var completions = 0
        fun submit() = model.load(
            key = "submit",
            policy = UiRequestPolicy.SINGLE_FLIGHT,
            completion = { completions++ }
        ) {
            starts++
            delay(100)
            Resource.Success("saved")
        }
        submit()
        submit()
        model.load(key = "search") { Resource.Success("found") }
        runCurrent()
        assertEquals("found", model.uiState.value.data)
        advanceUntilIdle()
        assertEquals("saved", model.uiState.value.data)
        assertEquals(1, starts)
        assertEquals(1, completions)
        submit()
        advanceUntilIdle()
        assertEquals(2, starts)
        assertEquals(2, completions)
    }

    @Test
    fun defaultsDiscardUntrustedPayloadsEvenFromMetadataAndDiagnostics() = runTest(dispatcher) {
        val model = TestViewModel()
        val marker = "uri://private?token=marker"
        val failures = listOf(
            ResourceError.LogicError(marker, marker),
            ResourceError.ValidationError(marker, marker),
            ResourceError.DatabaseError(marker),
            ResourceError.StorageError(marker),
            ResourceError.NetworkError(marker),
            ResourceError.ServiceError(marker, marker)
        )
        for (input in failures.map { Resource.Error(it) } + listOf(Exception(marker), marker)) {
            model.triggerError(input)
            val error = requireNotNull(model.uiState.value.error)
            assertTrue(error.type is UiErrorCode)
            assertFalse(error.toString().contains(marker))
        }
        assertFalse(model.events.toString().contains(marker))
    }

    @Test
    fun localeRefreshKeepsApprovedValidationAndDismissal() = runTest(dispatcher) {
        val values = mutableMapOf(R.string.coreui_error_validation_title to "Invalid input")
        val resolver = FakeStringResolver(values)
        val mapper = DefaultUiErrorMapper(resolver) { "Enter a name" }
        val model = TestViewModel(resolver, mapper)
        model.triggerError(Resource.Error(ResourceError.ValidationError("private")))
        model.dismissErrorPopup()
        values[R.string.coreui_error_validation_title] = "Dati non validi"
        model.refreshErrorStrings()
        assertEquals("Dati non validi", model.uiState.value.error?.title)
        assertEquals("Enter a name", model.uiState.value.error?.message)
        assertFalse(model.uiState.value.showErrorDialog)
    }

    @Test
    fun uninitializedResolverUsesReadableTextInsteadOfNumericIds() {
        val error = DefaultUiErrorMapper().map(IllegalStateException("private"))
        assertTrue(error.title.any(Char::isLetter))
        assertTrue(error.message.any(Char::isLetter))
        assertFalse(error.toString().contains("private"))
    }

    @Test
    fun failedValidationApprovalUsesStockTextAndCompletesOnce() = runTest(dispatcher) {
        val resolver = FakeStringResolver()
        val mapper = DefaultUiErrorMapper(resolver) { error("private approval failure") }
        val validation = ResourceError.ValidationError("private input")
        val stock = DefaultUiErrorMapper(resolver).mapResourceError(validation)
        assertEquals(stock, mapper.map(validation))
        val model = TestViewModel(uiErrorMapper = mapper)
        val outcomes = mutableListOf<Boolean>()
        val retry = {}
        model.load(retry = retry, completion = { outcomes += it }) { Resource.Error(validation) }
        runCurrent()
        assertEquals(stock.copy(retryAction = retry), model.uiState.value.error)
        assertEquals(UIStatus.ERROR, model.uiState.value.status)
        assertEquals(listOf(false), outcomes)
        assertEquals(listOf(UiDiagnostics.Event.REQUEST_FAILED), model.events)
    }

    @Test
    fun throwingMapperPreservesDataAndRetryAndReleasesSingleFlight() = runTest(dispatcher) {
        var calls = 0
        val mapper = object : UiErrorMapper {
            override fun map(errorObject: Any, retryAction: (() -> Unit)?): UIError {
                calls++
                error("private mapper failure")
            }

            override fun mapResourceError(resource: ResourceError?, retryAction: (() -> Unit)?): UIError =
                map(Unit, retryAction)
        }
        val model = TestViewModel(uiErrorMapper = mapper)
        val outcomes = mutableListOf<Boolean>()
        val retry = { model.load("save", UiRequestPolicy.SINGLE_FLIGHT) { Resource.Success("saved") } }
        val failures: List<suspend () -> Resource<String>> = listOf(
            { Resource.Error() },
            { error("private fetch failure") }
        )
        for (fetch in failures) {
            model.load { Resource.Success("existing") }
            runCurrent()
            model.load("save", UiRequestPolicy.SINGLE_FLIGHT, retry, completion = { outcomes += it }, fetch = fetch)
            runCurrent()
            val state = model.uiState.value
            assertEquals(UIStatus.ERROR, state.status)
            assertEquals("existing", state.data)
            assertTrue(state.showErrorDialog)
            val failure = requireNotNull(state.error)
            assertEquals(UiErrorCode.UNEXPECTED, failure.type)
            assertFalse(failure.toString().contains("private"))
            assertSame(retry, failure.retryAction)
            failure.retryAction?.invoke()
            runCurrent()
            assertEquals("saved", model.uiState.value.data)
        }
        assertEquals(2, calls)
        assertEquals(listOf(false, false), outcomes)
        assertEquals(List(2) { UiDiagnostics.Event.REQUEST_FAILED }, model.events)
    }

    @Test
    fun sharedMapperReportsMissingStringsOnlyToCurrentOwnerAndCanRelocalize() {
        var unavailable = true
        val resolver = object : StringResolver by FakeStringResolver() {
            override fun get(id: Int, vararg formatArgs: Any): String {
                if (unavailable) error("private resolver failure")
                return "localized"
            }
        }
        val mapper = DefaultUiErrorMapper(resolver)
        val first = TestViewModel(resolver, mapper)
        val second = TestViewModel(resolver, mapper)
        first.triggerError(Resource.Error())
        assertTrue(second.events.isEmpty())
        second.triggerError(IllegalArgumentException())
        for (model in listOf(first, second)) {
            assertEquals(listOf(UiDiagnostics.Event.STRING_UNAVAILABLE,
                UiDiagnostics.Event.STRING_UNAVAILABLE, UiDiagnostics.Event.REQUEST_FAILED), model.events)
            assertFalse(model.uiState.value.error.toString().contains("private"))
        }
        first.refreshErrorStrings()
        assertEquals(5, first.events.size)
        unavailable = false
        first.refreshErrorStrings()
        assertEquals("localized", first.uiState.value.error?.message)
        assertEquals("localized", first.uiState.value.error?.title)
        assertEquals(5, first.events.size)
    }

    @Test
    fun oneMissingTranslationKeepsTheOtherAndReportsOncePerLookup() {
        var missing = R.string.coreui_error_network_title
        val resolver = object : StringResolver by FakeStringResolver() {
            override fun get(id: Int, vararg formatArgs: Any): String {
                if (id == missing) error("private resolver failure")
                return "translated-$id"
            }
        }
        val model = TestViewModel(resolver)
        model.triggerError(Resource.Error(ResourceError.NetworkError("private input")))
        val initial = requireNotNull(model.uiState.value.error)
        assertEquals("translated-${R.string.coreui_error_network_message}", initial.message)
        assertEquals("Something went wrong", initial.title)
        assertEquals(listOf(UiDiagnostics.Event.STRING_UNAVAILABLE, UiDiagnostics.Event.REQUEST_FAILED), model.events)

        model.events.clear()
        missing = R.string.coreui_error_network_message
        model.refreshErrorStrings()
        val refreshed = requireNotNull(model.uiState.value.error)
        assertEquals("translated-${R.string.coreui_error_network_title}", refreshed.title)
        assertEquals("The operation could not be completed.", refreshed.message)
        assertEquals(listOf(UiDiagnostics.Event.STRING_UNAVAILABLE), model.events)
    }

    @Test
    fun cancellationDuringApprovalOrResolutionSkipsPublicationAndCompletion() = runTest(dispatcher) {
        val resolver = object : StringResolver by FakeStringResolver() {
            override fun get(id: Int, vararg formatArgs: Any): String = throw CancellationException()
        }
        for (mapper in listOf(DefaultUiErrorMapper(resolver),
            DefaultUiErrorMapper(FakeStringResolver()) { throw CancellationException() })) {
            val model = TestViewModel(uiErrorMapper = mapper)
            var completed = false
            model.load(completion = { completed = true }) {
                Resource.Error(ResourceError.ValidationError("input"))
            }
            runCurrent()
            assertFalse(completed)
            assertEquals(UIStatus.IDLE, model.uiState.value.status)
            assertTrue(model.events.isEmpty())
        }
    }

    @Test
    fun olderUnkeyedFailureReportsOutcomeEvenWhenLatestIsCancelled() = runTest(dispatcher) {
        for (cancel in listOf(false, true)) {
            val model = TestViewModel()
            val outcomes = mutableListOf<Boolean>()
            model.load(completion = { outcomes += it }) { delay(10); Resource.Error() }
            runCurrent()
            model.load(completion = { outcomes += it }) {
                if (cancel) throw CancellationException()
                Resource.Success("new")
            }
            advanceUntilIdle()
            assertEquals(if (cancel) listOf(false) else listOf(true, false), outcomes)
            assertEquals(if (cancel) UIStatus.IDLE else UIStatus.SUCCESS, model.uiState.value.status)
            assertEquals(if (cancel) null else "new", model.uiState.value.data)
            assertTrue(model.events.isEmpty())
        }
    }

    @Test
    fun distinctKeysStillPublishIntoOneScreenInCompletionOrder() = runTest(dispatcher) {
        val model = TestViewModel()
        model.load("a") { delay(10); Resource.Success("A") }
        model.load("b") { Resource.Error() }
        runCurrent()
        assertEquals(UIStatus.ERROR, model.uiState.value.status)
        advanceUntilIdle()
        assertEquals(UIStatus.SUCCESS, model.uiState.value.status)
        assertEquals("A", model.uiState.value.data)
        assertNull(model.uiState.value.error)
    }

    private class TestViewModel(
        stringResolver: StringResolver = FakeStringResolver(),
        uiErrorMapper: UiErrorMapper = DefaultUiErrorMapper(stringResolver),
        sink: UiDiagnostics? = null
    ) : BaseViewModel<String, Unit, Unit>(
        stringResolver = stringResolver,
        uiErrorMapper = uiErrorMapper
    ) {
        override fun handleEvent(event: Unit) = Unit

        val events = mutableListOf<UiDiagnostics.Event>()
        override val diagnostics = sink ?: UiDiagnostics { events += it }

        fun load(
            key: String? = null,
            policy: UiRequestPolicy = UiRequestPolicy.LATEST_WINS,
            retry: (() -> Unit)? = null,
            transform: ((UIError) -> String?)? = null,
            completion: ((Boolean) -> Unit)? = null,
            fetch: suspend () -> Resource<String>
        ) {
            if (key == null) {
                launchUiStateUpdate(retry, fetch, { it }, transform, completion)
            } else {
                launchUiStateUpdate(key, policy, retry, fetch, { it }, transform, completion)
            }
        }

        fun triggerError(errorObject: Any) {
            handleError(errorObject)
        }
    }

    private class FakeStringResolver(
        private val values: Map<Int, String> = emptyMap()
    ) : StringResolver {
        override fun get(@StringRes id: Int, vararg formatArgs: Any): String {
            return values[id] ?: "value-$id"
        }

        override fun getPlural(
            @PluralsRes id: Int,
            quantity: Int,
            vararg formatArgs: Any
        ): String = values[id] ?: "plural-$id-$quantity"
    }
}
