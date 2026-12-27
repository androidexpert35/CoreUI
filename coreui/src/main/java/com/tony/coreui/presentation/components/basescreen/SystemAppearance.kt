package com.tony.coreui.presentation.components.basescreen

import android.app.Activity
import android.content.Context
import android.content.ContextWrapper
import android.os.Build
import android.view.Window
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.remember
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.platform.LocalView
import androidx.core.view.WindowCompat
import java.util.WeakHashMap

private tailrec fun Context.activityWindow(): Window? = when (this) {
    is Activity -> window
    is ContextWrapper -> baseContext.activityWindow()
    else -> null
}

private data class BarStyle(
    val statusColor: Int,
    val navigationColor: Int,
    val darkStatusIcons: Boolean,
    val darkNavigationIcons: Boolean
)

// Navigation transitions can dispose the outgoing screen after the incoming one takes over.
// The first entry is the host's snapshot. Other entries use identity even for identical styles.
private class BarOwner(var style: BarStyle)
private val barOwners = WeakHashMap<Window, MutableList<BarOwner>>()

/**
 * Synchronizes system bar colors and icon appearance with the active screen styling.
 *
 * This composable applies the requested colors to the host [android.view.Window] and updates icon
 * contrast for both system bars. When explicit icon preferences are not provided, the values are
 * inferred from the luminance of the corresponding bar colors. On Android 15 and later,
 * draw the desired backgrounds behind the system insets in the host. Only icon contrast is
 * managed there. The previous owner regains control when this composable leaves composition.
 *
 * @param statusBarColor color applied to the status bar.
 * @param navigationBarColor color applied to the navigation bar.
 * @param useLightStatusIcons when non-null, explicitly requests light or dark status bar icons.
 * @param useLightNavigationIcons when non-null, explicitly requests light or dark navigation bar
 * icons.
 */
@Composable
@Suppress("DEPRECATION")
fun SystemAppearance(
    statusBarColor: Color,
    navigationBarColor: Color = statusBarColor,
    useLightStatusIcons: Boolean? = null,
    useLightNavigationIcons: Boolean? = null
) {
    val view = LocalView.current
    if (view.isInEditMode) {
        return
    }

    val window = remember(view) { view.context.activityWindow() } ?: return
    val controller = remember(window) { WindowCompat.getInsetsController(window, window.decorView) }
    val requested = BarStyle(
        statusBarColor.toArgb(),
        navigationBarColor.toArgb(),
        useLightStatusIcons?.not() ?: (statusBarColor.luminance() > 0.5f),
        useLightNavigationIcons?.not() ?: (navigationBarColor.luminance() > 0.5f)
    )
    val owner = remember(window) { BarOwner(requested) }

    fun applyStyle(style: BarStyle) {
        if (Build.VERSION.SDK_INT < 35) {
            window.statusBarColor = style.statusColor
            window.navigationBarColor = style.navigationColor
        }
        controller.isAppearanceLightStatusBars = style.darkStatusIcons
        controller.isAppearanceLightNavigationBars = style.darkNavigationIcons
    }

    DisposableEffect(window) {
        val owners = barOwners.getOrPut(window) {
            val original = BarStyle(
                window.statusBarColor,
                window.navigationBarColor,
                controller.isAppearanceLightStatusBars,
                controller.isAppearanceLightNavigationBars
            )
            mutableListOf(BarOwner(original))
        }
        owners.add(owner)
        applyStyle(owner.style)
        onDispose {
            val active = owners.last() === owner
            owners.remove(owner)
            if (active) applyStyle(owners.last().style)
            if (owners.size == 1) barOwners.remove(window)
        }
    }
    SideEffect {
        if (owner.style != requested) {
            owner.style = requested
            if (barOwners[window]?.last() === owner) applyStyle(requested)
        }
    }
}
