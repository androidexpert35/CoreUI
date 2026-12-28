package com.tony.verification

import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import com.tony.coreui.data.navigation.NavigationManagerImpl
import com.tony.coreui.presentation.components.basescreen.AppBaseScreen
import com.tony.coreui.presentation.navigation.compose.CoreUiNavigator
import com.tony.coreui.presentation.navigation.graph.destination
import com.tony.coreui.presentation.navigation.graph.destinationNode
import com.tony.coreui.presentation.navigation.graph.rootNode
import com.tony.coreui.presentation.navigation.route.route
import com.tony.coreui.presentation.viewmodel.BaseViewModel

/** Exercises public signatures using only what the published metadata provides. */
internal class Consumer : BaseViewModel<String, Unit, Unit>() {
    private val section = uiOperation<String>()
    val sectionState = section.state

    fun refresh() = section.loadOn(
        fetch = { com.tony.coreui.domain.resource.Resource.Success("demo") }
    ) { it.uppercase() }

    override fun handleEvent(event: Unit) = Unit
}

@Composable
internal fun ConsumerScreen(model: Consumer, manager: NavigationManagerImpl) {
    val home = destinationNode(route("home"))
    CoreUiNavigator(manager, rootNode(home)) {
        destination(home) {
            AppBaseScreen(uiState = model.uiState.collectAsState().value) { }
        }
    }
}
