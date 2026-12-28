package com.tony.coreui.sample.presentation.feature.library

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Card
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import com.tony.coreui.presentation.state.UIState
import com.tony.coreui.presentation.state.UIStatus
import com.tony.coreui.sample.R

@Composable
internal fun SectionsDemo(onDismiss: () -> Unit, model: SectionsDemoViewModel = viewModel()) {
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(stringResource(R.string.sections_title)) },
        text = {
            Column(
                modifier = Modifier.verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                SectionsContent(model)
            }
        },
        confirmButton = {
            TextButton(onClick = onDismiss) {
                Text(stringResource(R.string.sections_hide))
            }
        }
    )
}

@Composable
private fun SectionsContent(model: SectionsDemoViewModel) {
    val albums by model.albums.collectAsStateWithLifecycle()
    val artists by model.artists.collectAsStateWithLifecycle()

    LibrarySection(
        title = stringResource(R.string.sections_albums),
        tag = "albums",
        state = albums
    ) {
        val retry = albums.error != null
        TextButton(
            modifier = Modifier.testTag(if (retry) "albums_retry" else "albums_refresh"),
            onClick = { model.onEvent(SectionsEvent.RefreshAlbums) }
        ) {
            Text(stringResource(if (retry) R.string.sections_retry_albums else R.string.sections_refresh_albums))
        }
        TextButton(
            modifier = Modifier.testTag("albums_fail"),
            onClick = { model.onEvent(SectionsEvent.FailAlbums) }
        ) {
            Text(stringResource(R.string.sections_fail_albums))
        }
    }
    LibrarySection(
        title = stringResource(R.string.sections_artists),
        tag = "artists",
        state = artists
    ) {
        TextButton(
            modifier = Modifier.testTag("artists_refresh"),
            onClick = { model.onEvent(SectionsEvent.RefreshArtists) }
        ) {
            Text(stringResource(R.string.sections_refresh_artists))
        }
    }
}

@Composable
private fun LibrarySection(
    title: String,
    tag: String,
    state: UIState<List<String>>,
    actions: @Composable () -> Unit
) {
    Card(modifier = Modifier.fillMaxWidth()) {
        Column(
            modifier = Modifier.padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            Text(
                text = title,
                style = MaterialTheme.typography.titleMedium,
                modifier = Modifier.semantics { heading() }
            )
            if (state.status == UIStatus.LOADING) {
                LinearProgressIndicator(modifier = Modifier.fillMaxWidth().testTag("${tag}_loading"))
            }
            state.data?.let { items ->
                Text(text = items.joinToString("\n"), modifier = Modifier.testTag("${tag}_content"))
            }
            state.error?.let { error ->
                Text(
                    text = error.message,
                    color = MaterialTheme.colorScheme.error,
                    modifier = Modifier.testTag("${tag}_error")
                )
            }
            actions()
        }
    }
}
