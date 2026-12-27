package com.tony.coreui.presentation.components.basescreen

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawingPadding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import com.tony.coreui.R

/**
 * Displays a full-screen error surface for fatal states or unrecoverable fallback flows.
 *
 * The default layout centers a Material 3 card containing an error icon, title, description, and
 * up to three optional actions. Buttons are rendered only when both their label and callback are
 * provided.
 *
 * @param title short headline describing the failure.
 * @param description user-facing explanation of the current error state.
 * @param modifier [Modifier] applied to the outer full-screen [Surface].
 * @param primaryButtonText optional label for the primary recovery action.
 * @param onPrimaryButtonClick optional callback invoked for the primary recovery action.
 * @param secondaryButtonText optional label for the secondary action.
 * @param onSecondaryButtonClick optional callback invoked for the secondary action.
 * @param tertiaryButtonText optional label for the tertiary action.
 * @param onTertiaryButtonClick optional callback invoked for the tertiary action.
 */
@Composable
fun ErrorScreen(
    title: String,
    description: String,
    modifier: Modifier = Modifier,
    primaryButtonText: String? = null,
    onPrimaryButtonClick: (() -> Unit)? = null,
    secondaryButtonText: String? = null,
    onSecondaryButtonClick: (() -> Unit)? = null,
    tertiaryButtonText: String? = null,
    onTertiaryButtonClick: (() -> Unit)? = null
) {
    Surface(
        modifier = modifier.fillMaxSize(),
        color = MaterialTheme.colorScheme.background
    ) {
        Box(
            modifier = Modifier
                .fillMaxSize()
                .safeDrawingPadding()
                .padding(24.dp),
            contentAlignment = Alignment.Center
        ) {
            Card(
                modifier = Modifier.fillMaxWidth(),
                colors = CardDefaults.cardColors(
                    containerColor = MaterialTheme.colorScheme.surfaceContainer
                ),
                elevation = CardDefaults.cardElevation(defaultElevation = 10.dp)
            ) {
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .verticalScroll(rememberScrollState())
                        .padding(horizontal = 24.dp, vertical = 28.dp),
                    verticalArrangement = Arrangement.Center,
                    horizontalAlignment = Alignment.CenterHorizontally
                ) {
                    Box(
                        modifier = Modifier
                            .height(72.dp)
                            .fillMaxWidth(),
                        contentAlignment = Alignment.Center
                    ) {
                        Icon(
                            painter = painterResource(R.drawable.coreui_error_outline),
                            contentDescription = null,
                            modifier = Modifier.height(48.dp),
                            tint = MaterialTheme.colorScheme.error
                        )
                    }

                    Spacer(modifier = Modifier.height(8.dp))

                    Text(
                        text = title,
                        modifier = Modifier.semantics { heading() },
                        style = MaterialTheme.typography.headlineSmall,
                        textAlign = TextAlign.Center,
                        color = MaterialTheme.colorScheme.onSurface
                    )

                    Spacer(modifier = Modifier.height(8.dp))

                    Text(
                        text = description,
                        style = MaterialTheme.typography.bodyLarge,
                        textAlign = TextAlign.Center,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )

                    Spacer(modifier = Modifier.height(24.dp))

                    if (!primaryButtonText.isNullOrEmpty() && onPrimaryButtonClick != null) {
                        FilledTonalButton(
                            onClick = onPrimaryButtonClick,
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            Text(text = primaryButtonText)
                        }
                        Spacer(modifier = Modifier.height(8.dp))
                    }

                    if (!secondaryButtonText.isNullOrEmpty() && onSecondaryButtonClick != null) {
                        OutlinedButton(
                            onClick = onSecondaryButtonClick,
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            Text(text = secondaryButtonText)
                        }
                        Spacer(modifier = Modifier.height(8.dp))
                    }

                    if (!tertiaryButtonText.isNullOrEmpty() && onTertiaryButtonClick != null) {
                        OutlinedButton(
                            onClick = onTertiaryButtonClick,
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            Text(text = tertiaryButtonText)
                        }
                    }
                }
            }
        }
    }
}
