package com.lbthomas.healthcoach

import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import com.lbthomas.healthcoach.core.sync.SyncEngine
import com.lbthomas.healthcoach.core.sync.p2p.PeerServerManager
import com.lbthomas.healthcoach.features.settings.SettingsViewModel
import com.lbthomas.healthcoach.features.sync.SyncNotificationManager
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.withTimeoutOrNull
import org.koin.core.context.GlobalContext
import java.awt.Desktop
import java.awt.EventQueue
import kotlin.time.Duration.Companion.milliseconds

/**
 * The single shutdown sequence for the desktop app. Every way of quitting goes through
 * [requestShutdown]: the window's close button, Ctrl-Q on non-macOS desktops, and macOS Quit
 * (Cmd-Q, the app menu, the Dock) via [installMacQuitHandler].
 *
 * The sequence: run [onShutdownStarted] (saves the window state), sync the database if
 * "sync on close" is on, stop the peer-to-peer server, then call the finish action.
 */
internal class AppShutdown(
    private val settingsViewModel: SettingsViewModel,
    private val scope: CoroutineScope,
    private val onShutdownStarted: () -> Unit,
    private val exitApplication: () -> Unit,
) {
    /** True once shutdown has begun; the UI shows a progress overlay while it is. */
    var isShuttingDown by mutableStateOf(false)
        private set

    /** Progress text for the overlay. */
    var message by mutableStateOf("")
        private set

    /**
     * Starts shutting down, unless already doing so. [finish] ends the process; it defaults to
     * Compose's exitApplication.
     *
     * @return false if a shutdown was already in progress and this call was ignored.
     */
    fun requestShutdown(finish: () -> Unit = exitApplication): Boolean {
        if (isShuttingDown) return false
        isShuttingDown = true
        runCatching(onShutdownStarted)

        val currentSettings = settingsViewModel.settings.value
        val needsSync = currentSettings.sync.syncEnabled && currentSettings.sync.autoSyncOnClose
        val needsServerStop = currentSettings.sync.syncEnabled &&
            currentSettings.peerSync.isServerMode &&
            currentSettings.peerSync.localServerEnabled

        if (!needsSync && !needsServerStop) {
            settingsViewModel.shutdownServerAndDiscovery()
            finish()
            return true
        }

        scope.launch {
            if (needsSync) {
                showProgress("Syncing database before exit...")
                runCatching {
                    val syncEngine = GlobalContext.get().getOrNull<SyncEngine>()
                    withTimeoutOrNull(5000L.milliseconds) {
                        syncEngine?.sync(currentSettings.toSyncConfig())
                    }
                }
            }
            if (needsServerStop) {
                showProgress("Shutting down Peer-to-Peer server...")
                runCatching {
                    val peerServerManager = GlobalContext.get().getOrNull<PeerServerManager>()
                    withTimeoutOrNull(1000L.milliseconds) {
                        peerServerManager?.stop()
                    }
                }
            }
            delay(500L.milliseconds)
            settingsViewModel.shutdownServerAndDiscovery()
            finish()
        }
        return true
    }

    private suspend fun showProgress(text: String) {
        message = text
        SyncNotificationManager.postNotification(text)
    }

    /**
     * Routes macOS Quit (Cmd-Q, the app menu, the Dock, and logout or restart) through
     * [requestShutdown]. Without this, Quit exits the JVM directly and skips the shutdown steps.
     * Does nothing where the platform has no quit handler (Windows, most Linux desktops).
     *
     * @return a function that restores the default quit behavior.
     */
    fun installMacQuitHandler(): () -> Unit {
        val desktop = if (Desktop.isDesktopSupported()) Desktop.getDesktop() else null
        if (desktop?.isSupported(Desktop.Action.APP_QUIT_HANDLER) != true) return {}

        desktop.setQuitHandler { _, response ->
            EventQueue.invokeLater {
                // Let macOS finish quitting (including a logout or restart) once shutdown is done
                val started = requestShutdown(finish = { response.performQuit() })
                // A shutdown is already running and will exit the app itself
                if (!started) response.cancelQuit()
            }
        }
        return { desktop.setQuitHandler(null) }
    }
}
