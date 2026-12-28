package com.tony.coreui.sample.presentation.feature.library

import com.tony.coreui.domain.resource.Resource
import com.tony.coreui.domain.resource.ResourceError
import com.tony.coreui.presentation.viewmodel.BaseViewModel
import kotlinx.coroutines.delay

internal sealed interface SectionsEvent {
    data object RefreshAlbums : SectionsEvent
    data object RefreshArtists : SectionsEvent
    data object FailAlbums : SectionsEvent
}

internal class SectionsDemoViewModel : BaseViewModel<Unit, SectionsEvent, Unit>() {
    private val albumLoad = uiOperation<List<String>>()
    private val artistLoad = uiOperation<List<String>>()
    val albums = albumLoad.state
    val artists = artistLoad.state
    private var revision = 0

    init {
        refreshAlbums()
        refreshArtists()
    }

    override fun handleEvent(event: SectionsEvent) = when (event) {
        SectionsEvent.RefreshAlbums -> refreshAlbums()
        SectionsEvent.FailAlbums -> refreshAlbums(fail = true)
        SectionsEvent.RefreshArtists -> refreshArtists()
    }

    private fun refreshAlbums(fail: Boolean = false) {
        albumLoad.load(
            fetch = {
                delay(300)
                if (fail) Resource.Error(ResourceError.NetworkError(""))
                else Resource.Success(listOf("Night Sky", "Afterglow"))
            },
            map = { it },
            retry = { refreshAlbums() }
        )
    }

    private fun refreshArtists() {
        artistLoad.load(
            fetch = {
                delay(400)
                Resource.Success(listOf("Mira", "Dune"))
            },
            map = { if (++revision % 2 == 0) it.reversed() else it }
        )
    }
}
