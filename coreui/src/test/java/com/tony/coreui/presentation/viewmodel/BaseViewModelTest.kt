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
