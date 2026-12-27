package com.tony.coreui.presentation.components.basescreen

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties

/**
 * Displays a generic Material 3 dialog used by the library for confirmation and error flows.
 *
 * This composable provides a consistent dialog surface with an optional icon and up to three
 * actions: dismiss, retry, and confirm. Button rows are only rendered for the actions whose text
 * and callback are both supplied. Dismissal runs before the chosen action so a synchronous
 * failure from that action can open a fresh dialog.
 *
 * @param onDismissRequest callback invoked when the dialog should be dismissed.
 * @param title primary dialog title.
 * @param message supporting message displayed below [title].
 * @param confirmButtonText label used for the primary confirmation action.
 * @param onConfirm callback invoked when the primary action is selected.
 * @param modifier [Modifier] applied to the dialog card container.
 * @param icon optional icon shown above the title.
 * @param dismissButtonText optional label for the dismiss or cancel action.
 * @param onCancel optional callback invoked when the dismiss action is selected.
 * @param retryButtonText optional label for the retry action.
 * @param onRetry optional callback invoked when the retry action is selected.
 * @param properties [DialogProperties] used to customize platform dialog behavior.
 */
@Composable
fun BaseDialog(
    onDismissRequest: () -> Unit,
    title: String,
    message: String,
    confirmButtonText: String,
    onConfirm: () -> Unit,
    modifier: Modifier = Modifier,
    icon: ImageVector? = null,
    dismissButtonText: String? = null,
    onCancel: (() -> Unit)? = null,
    retryButtonText: String? = null,
    onRetry: (() -> Unit)? = null,
    properties: DialogProperties = DialogProperties()
) {
    Dialog(
        onDismissRequest = onDismissRequest,
        properties = properties
    ) {
        Card(
            modifier = modifier
                .fillMaxWidth()
                .padding(20.dp),
            shape = MaterialTheme.shapes.extraLarge,
            colors = CardDefaults.cardColors(
                containerColor = MaterialTheme.colorScheme.surfaceContainer
            ),
            elevation = CardDefaults.cardElevation(defaultElevation = 12.dp)
        ) {
            Column(
                modifier = Modifier
                    .verticalScroll(rememberScrollState())
                    .padding(horizontal = 24.dp, vertical = 28.dp),
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.spacedBy(16.dp)
            ) {
                icon?.let {
                    Box(
                        modifier = Modifier.size(72.dp),
                        contentAlignment = Alignment.Center
                    ) {
                        Icon(
                            imageVector = it,
                            contentDescription = null,
                            tint = MaterialTheme.colorScheme.primary,
                            modifier = Modifier.size(36.dp)
                        )
                    }
                }

                Text(
                    text = title,
                    modifier = Modifier.semantics { heading() },
                    style = MaterialTheme.typography.headlineSmall,
                    color = MaterialTheme.colorScheme.onSurface,
                    textAlign = TextAlign.Center
                )

                Text(
                    text = message,
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    textAlign = TextAlign.Center
                )

                FlowRow(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(8.dp, Alignment.End),
                    verticalArrangement = Arrangement.spacedBy(8.dp),
                    itemVerticalAlignment = Alignment.CenterVertically
                ) {
                    if (dismissButtonText != null && onCancel != null) {
                        OutlinedButton(
                            onClick = {
                                onDismissRequest()
                                onCancel()
                            }
                        ) {
                            Text(text = dismissButtonText)
                        }
                    }

                    if (retryButtonText != null && onRetry != null) {
                        TextButton(
                            onClick = {
                                onDismissRequest()
                                onRetry()
                            }
                        ) {
                            Text(text = retryButtonText)
                        }
                    }

                    FilledTonalButton(
                        onClick = {
                            onDismissRequest()
                            onConfirm()
                        }
                    ) {
                        Text(text = confirmButtonText)
                    }
                }
            }
        }
    }
}
