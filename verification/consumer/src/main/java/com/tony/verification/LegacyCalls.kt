package com.tony.verification

import com.tony.coreui.domain.resource.Resource
import com.tony.coreui.presentation.error.DefaultUiErrorMapper
import com.tony.coreui.presentation.navigation.NavigationCommand
import com.tony.coreui.presentation.navigation.NavigationManager
import com.tony.coreui.presentation.navigation.NavigationOptions
import com.tony.coreui.presentation.viewmodel.BaseViewModel
import com.tony.coreui.presentation.viewmodel.UiRequestPolicy
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.MutableStateFlow

/** Compilation against the published artifact checks Kotlin defaults and parameter names. */
internal class LegacyCalls : BaseViewModel<String, Unit, Unit>() {
    override fun handleEvent(event: Unit) = Unit

    fun load(fetch: suspend () -> Resource<String>) {
        launchUiStateUpdate(dataFetchBlock = fetch, processSuccess = { it })
        launchUiStateUpdate(
            operationKey = "refresh",
            dataFetchBlock = fetch,
            processSuccess = { it }
        )
        launchUiStateUpdate(
            retryAction = {},
            dataFetchBlock = fetch,
            processSuccess = { it },
            updateUiAfterError = { null },
            invokeOnCompletion = {},
            skipLoading = true
        )
        launchUiStateUpdate(
            operationKey = "submit",
            policy = UiRequestPolicy.SINGLE_FLIGHT,
            retryAction = {},
            dataFetchBlock = fetch,
            processSuccess = { it },
            updateUiAfterError = { null },
            invokeOnCompletion = {},
            skipLoading = true
        )
    }

    val mapper = DefaultUiErrorMapper { "Invalid input" }
}

internal class LegacyNavigationManager : NavigationManager {
    override val navigationCommands = MutableSharedFlow<NavigationCommand>()
    override val currentRoute = MutableStateFlow<String?>(null)

    override fun navigate(route: String, options: NavigationOptions) = Unit
    override fun navigateUp() = Unit
    override fun popBackStack(route: String?, inclusive: Boolean) = Unit
    override fun navigateAndClearBackStack(route: String, popUpToRoute: String?, inclusive: Boolean) = Unit
    override fun onRouteChanged(route: String?) = Unit
}
