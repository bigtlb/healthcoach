package com.lbthomas.healthcoach

import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.input.key.KeyEventType
import androidx.compose.ui.input.key.isAltPressed
import androidx.compose.ui.input.key.isCtrlPressed
import androidx.compose.ui.input.key.isMetaPressed
import androidx.compose.ui.input.key.isShiftPressed
import androidx.compose.ui.input.key.key
import androidx.compose.ui.input.key.onPreviewKeyEvent
import androidx.compose.ui.input.key.type
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.*
import com.lbthomas.healthcoach.core.di.appModule
import com.lbthomas.healthcoach.core.di.configurePlatformContext
import com.lbthomas.healthcoach.core.ui.configureDesktopFfmpegLibraryOverride
import com.lbthomas.healthcoach.features.settings.SettingsViewModel
import com.lbthomas.healthcoach.features.settings.data.SettingsStore
import healthcoach.shared.generated.resources.Res
import healthcoach.shared.generated.resources.scales_icon
import org.jetbrains.compose.resources.painterResource
import org.koin.core.context.GlobalContext
import org.koin.core.context.startKoin
import java.awt.Component
import java.awt.GraphicsConfiguration
import java.awt.GraphicsEnvironment
import java.awt.Toolkit
import java.awt.event.ComponentAdapter
import java.awt.event.ComponentEvent
import java.io.BufferedReader
import java.io.InputStreamReader
import kotlin.math.max

fun main() {
    configureDesktopFfmpegLibraryOverride()
    if (GlobalContext.getOrNull() == null) {
        startKoin {
            configurePlatformContext(null)
            modules(appModule)
        }
    }
    // Before application {}: it starts the window system, which reads this setting only once
    applyMacTitleBarAppearance(GlobalContext.get().get<SettingsStore>().settings.value.appearance.themeMode)
    val isMacOS = System.getProperty("os.name", "").lowercase().contains("mac")

    application {
        val settingsViewModel = GlobalContext.get().get<SettingsViewModel>()
        settingsViewModel.initializeServerIfEnabled()

        val settings = settingsViewModel.settings.value

        val windowState = rememberSavedWindowState(settings)
        val icon = painterResource(Res.drawable.scales_icon)

        if (isTraySupported) {
            Tray(
                icon = icon,
                tooltip = "HealthCoach",
            )
        }

        val appScope = rememberCoroutineScope()
        val shutdown = remember {
            AppShutdown(
                settingsViewModel = settingsViewModel,
                scope = appScope,
                // Catch a move or resize made just before quitting, before the delayed save runs
                onShutdownStarted = { saveWindowState(windowState, settingsViewModel) },
                exitApplication = ::exitApplication,
            )
        }
        DisposableEffect(shutdown) {
            val restoreDefaultQuit = shutdown.installMacQuitHandler()
            onDispose { restoreDefaultQuit() }
        }

        Window(
            onCloseRequest = { shutdown.requestShutdown() },
            title = "HealthCoach",
            icon = icon,
            state = windowState
        ) {
            SaveWindowStateOnChange(windowState, settingsViewModel)

            LaunchedEffect(window) {
                window.addWindowStateListener {
                    window.repaint()
                }
                window.addWindowFocusListener(object : java.awt.event.WindowFocusListener {
                    override fun windowGainedFocus(e: java.awt.event.WindowEvent?) {
                        window.repaint()
                    }

                    override fun windowLostFocus(e: java.awt.event.WindowEvent?) {}
                })
            }

            ReusableContentHost(active = !windowState.isMinimized) {
                ProvideDynamicDensity(window) {
                    Box(
                        modifier = Modifier
                            .fillMaxSize()
                            .onPreviewKeyEvent { keyEvent ->
                                val isQuitShortcut = !isMacOS &&
                                    keyEvent.type == KeyEventType.KeyDown &&
                                    keyEvent.key == Key.Q &&
                                    keyEvent.isCtrlPressed &&
                                    !keyEvent.isAltPressed &&
                                    !keyEvent.isShiftPressed &&
                                    !keyEvent.isMetaPressed
                                if (isQuitShortcut) {
                                    shutdown.requestShutdown()
                                    true
                                } else {
                                    false
                                }
                            }
                    ) {
                        App()

                        if (shutdown.isShuttingDown) {
                            Surface(
                                modifier = Modifier.fillMaxSize(),
                                color = MaterialTheme.colorScheme.scrim.copy(alpha = 0.45f)
                            ) {
                                Box(
                                    modifier = Modifier.fillMaxSize(),
                                    contentAlignment = Alignment.Center
                                ) {
                                    Card(
                                        shape = RoundedCornerShape(12.dp),
                                        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
                                        elevation = CardDefaults.cardElevation(defaultElevation = 8.dp)
                                    ) {
                                        Row(
                                            modifier = Modifier.padding(horizontal = 24.dp, vertical = 20.dp),
                                            verticalAlignment = Alignment.CenterVertically,
                                            horizontalArrangement = Arrangement.spacedBy(16.dp)
                                        ) {
                                            CircularProgressIndicator(
                                                modifier = Modifier.size(24.dp),
                                                strokeWidth = 2.5.dp
                                            )
                                            Text(
                                                text = shutdown.message.ifBlank { "Shutting down..." },
                                                style = MaterialTheme.typography.bodyLarge,
                                                fontWeight = FontWeight.Medium
                                            )
                                        }
                                    }
                                }
                            }
                        }
                    }
                }
            }
        }
    }
}

private object ScaleResolver {
    fun getScaleForComponent(component: Component?): Float {
        val config = component?.graphicsConfiguration ?: getDefaultConfiguration()
        return calculateConfigScale(config)
    }

    private fun getDefaultConfiguration(): GraphicsConfiguration {
        return GraphicsEnvironment.getLocalGraphicsEnvironment()
            .defaultScreenDevice
            .defaultConfiguration
    }

    fun calculateConfigScale(config: GraphicsConfiguration): Float {
        val transformScale = config.defaultTransform.scaleX.toFloat()
        val toolkitDpi = Toolkit.getDefaultToolkit().screenResolution
        val toolkitScale = toolkitDpi.toFloat() / 96.0f
        val xrdbScale = getXrdbScale()

        return if (transformScale > 1.0f) {
            transformScale
        } else {
            max(1.0f, max(toolkitScale, xrdbScale))
        }
    }

    private fun getXrdbScale(): Float {
        return try {
            val process = ProcessBuilder("xrdb", "-query").start()
            val output = BufferedReader(InputStreamReader(process.inputStream)).use { it.readText() }
            val dpiLine = output.lines().firstOrNull { it.startsWith("Xft.dpi:") }
            val dpi = dpiLine?.substringAfter(":")?.trim()?.toFloatOrNull() ?: 96.0f
            dpi / 96.0f
        } catch (_: Exception) {
            1.0f
        }
    }
}

@Composable
private fun rememberWindowScale(window: java.awt.Window): MutableState<Float> {
    val scaleState = remember { mutableStateOf(ScaleResolver.getScaleForComponent(window)) }

    DisposableEffect(window) {
        val listener = object : ComponentAdapter() {
            override fun componentMoved(e: ComponentEvent?) {
                updateScale()
            }

            override fun componentResized(e: ComponentEvent?) {
                updateScale()
            }

            private fun updateScale() {
                val newScale = ScaleResolver.getScaleForComponent(window)
                if (scaleState.value != newScale) {
                    scaleState.value = newScale
                }
            }
        }

        window.addComponentListener(listener)
        scaleState.value = ScaleResolver.getScaleForComponent(window)

        onDispose {
            window.removeComponentListener(listener)
        }
    }

    return scaleState
}

@Composable
private fun ProvideDynamicDensity(window: java.awt.Window, content: @Composable () -> Unit) {
    val detectedScale by rememberWindowScale(window)
    val currentDensity = LocalDensity.current

    val effectiveDensity = if (currentDensity.density <= 1.0f && detectedScale > 1.0f) {
        detectedScale
    } else {
        currentDensity.density
    }

    val customDensity = remember(effectiveDensity, currentDensity.fontScale) {
        Density(density = effectiveDensity, fontScale = currentDensity.fontScale)
    }

    CompositionLocalProvider(LocalDensity provides customDensity) {
        content()
    }
}
