package com.lbthomas.healthcoach

import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.snapshotFlow
import androidx.compose.ui.Alignment
import androidx.compose.ui.unit.DpSize
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.WindowPlacement
import androidx.compose.ui.window.WindowPosition
import androidx.compose.ui.window.WindowState
import androidx.compose.ui.window.rememberWindowState
import com.lbthomas.healthcoach.features.settings.SettingsViewModel
import com.lbthomas.healthcoach.features.settings.data.SettingsData
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.collectLatest
import java.awt.GraphicsEnvironment
import java.awt.Rectangle
import java.awt.Toolkit

// Wait this long after the last move or resize before writing settings.
private const val SAVE_DELAY_MS = 500L

// How much of the title bar must be on a display for the saved position to be kept.
private const val MIN_VISIBLE_TITLE_BAR_WIDTH = 100
private const val TITLE_BAR_HEIGHT = 30

/**
 * Creates the window state from saved settings. If the saved position would put the title bar
 * off every connected display (for example after unplugging a monitor), the window is centered
 * on the main display instead.
 *
 * A maximized window starts at the usable size of its display. The window is shown before it
 * is maximized (on macOS, and on some Linux desktops), so starting at the saved normal size
 * makes it visibly jump to full size. The saved normal size is still kept in settings for when
 * the window is un-maximized.
 */
@Composable
internal fun rememberSavedWindowState(settings: SettingsData): WindowState {
    val ui = settings.ui
    val screens = connectedScreens()
    val maximizedBounds = if (ui.windowMaximized) usableBoundsForPoint(ui.windowX, ui.windowY, screens) else null
    return when {
        maximizedBounds != null -> rememberWindowState(
            position = WindowPosition(maximizedBounds.x.dp, maximizedBounds.y.dp),
            size = DpSize(maximizedBounds.width.dp, maximizedBounds.height.dp),
            placement = WindowPlacement.Maximized,
        )
        else -> rememberWindowState(
            position = if (isTitleBarOnAnyScreen(ui.windowX, ui.windowY, ui.windowWidth, screens.map { it.bounds })) {
                WindowPosition(ui.windowX.dp, ui.windowY.dp)
            } else {
                WindowPosition(Alignment.Center)
            },
            size = DpSize(ui.windowWidth.dp, ui.windowHeight.dp),
            placement = if (ui.windowMaximized) WindowPlacement.Maximized else WindowPlacement.Floating,
        )
    }
}

/**
 * Saves the window's size, position and maximized state shortly after they change, so they
 * are kept however the app exits.
 *
 * Only a normal (floating) window's size and position are saved. While the window is
 * maximized only that flag is saved, so un-maximizing after a restart returns to the last
 * normal size. Full-screen and minimized states are not saved.
 */
@Composable
internal fun SaveWindowStateOnChange(windowState: WindowState, settingsViewModel: SettingsViewModel) {
    LaunchedEffect(windowState) {
        snapshotFlow { listOf(windowState.placement, windowState.isMinimized, windowState.position, windowState.size) }
            .collectLatest {
                delay(SAVE_DELAY_MS)
                saveWindowState(windowState, settingsViewModel)
            }
    }
}

/** Saves the current window state now. See [SaveWindowStateOnChange] for what is saved. */
internal fun saveWindowState(windowState: WindowState, settingsViewModel: SettingsViewModel) {
    if (windowState.isMinimized) return
    val saved = settingsViewModel.settings.value.ui
    when (windowState.placement) {
        WindowPlacement.Floating -> {
            val position = windowState.position
            if (!position.isSpecified) return
            settingsViewModel.setWindowState(
                x = position.x.value.toInt(),
                y = position.y.value.toInt(),
                width = windowState.size.width.value.toInt(),
                height = windowState.size.height.value.toInt(),
                maximized = false,
            )
        }
        WindowPlacement.Maximized -> settingsViewModel.setWindowState(
            x = saved.windowX,
            y = saved.windowY,
            width = saved.windowWidth,
            height = saved.windowHeight,
            maximized = true,
        )
        WindowPlacement.Fullscreen -> Unit
    }
}

/**
 * A connected display: its [bounds] in the shared desktop coordinate space, and its [usable]
 * area, which excludes the menu bar, Dock or taskbar.
 */
internal data class ScreenArea(val bounds: Rectangle, val usable: Rectangle)

/** Every connected display, main display first. */
private fun connectedScreens(): List<ScreenArea> = runCatching {
    val environment = GraphicsEnvironment.getLocalGraphicsEnvironment()
    val main = environment.defaultScreenDevice
    (listOf(main) + environment.screenDevices.filter { it != main }).map { device ->
        val config = device.defaultConfiguration
        val bounds = config.bounds
        val insets = Toolkit.getDefaultToolkit().getScreenInsets(config)
        ScreenArea(
            bounds = bounds,
            usable = Rectangle(
                bounds.x + insets.left,
                bounds.y + insets.top,
                bounds.width - insets.left - insets.right,
                bounds.height - insets.top - insets.bottom,
            ),
        )
    }
}.getOrDefault(emptyList())

/**
 * The usable area of the display containing ([x], [y]), or of the main display (the first in
 * [screens]) if none does. Null when there is no display information.
 */
internal fun usableBoundsForPoint(x: Int, y: Int, screens: List<ScreenArea>): Rectangle? =
    (screens.firstOrNull { it.bounds.contains(x, y) } ?: screens.firstOrNull())?.usable

/**
 * True if enough of a window's title bar, at ([x], [y]) with width [width], lies on one of
 * [screens] for the user to grab it. Displays may have negative coordinates (left of or above
 * the main display). With no display information, the saved position is trusted.
 */
internal fun isTitleBarOnAnyScreen(x: Int, y: Int, width: Int, screens: List<Rectangle>): Boolean {
    if (screens.isEmpty()) return true
    val titleBar = Rectangle(x, y, width, TITLE_BAR_HEIGHT)
    return screens.any { screen ->
        val visible = screen.intersection(titleBar)
        !visible.isEmpty && visible.width >= minOf(MIN_VISIBLE_TITLE_BAR_WIDTH, width)
    }
}
