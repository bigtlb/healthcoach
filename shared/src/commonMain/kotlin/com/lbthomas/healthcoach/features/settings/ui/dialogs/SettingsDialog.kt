package com.lbthomas.healthcoach.features.settings.ui.dialogs

import androidx.compose.foundation.focusable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Favorite
import androidx.compose.material.icons.filled.Cloud
import androidx.compose.material.icons.filled.Info
import androidx.compose.material.icons.filled.Palette
import androidx.compose.material.icons.filled.Scale
import androidx.compose.material.icons.filled.Sync
import androidx.compose.material.icons.filled.Visibility
import androidx.compose.material3.AlertDialogDefaults
import androidx.compose.material3.BasicAlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.NavigationRailItem
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.VerticalDivider
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.graphics.RectangleShape
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.DialogProperties
import com.lbthomas.healthcoach.core.di.previewAppModule
import com.lbthomas.healthcoach.core.ui.VerticalScrollbarBox
import com.lbthomas.healthcoach.core.ui.onDialogKeyEvents
import com.lbthomas.healthcoach.features.settings.SettingsViewModel
import com.lbthomas.healthcoach.features.settings.ui.tabs.AboutTabContent
import com.lbthomas.healthcoach.features.settings.ui.tabs.AccessibilityDropdown
import com.lbthomas.healthcoach.features.settings.ui.tabs.AccessibilityTabContent
import com.lbthomas.healthcoach.features.settings.ui.tabs.AppearanceTabContent
import com.lbthomas.healthcoach.features.settings.ui.tabs.BloodPressureTabContent
import com.lbthomas.healthcoach.features.settings.ui.tabs.OnlineTabContent
import com.lbthomas.healthcoach.features.settings.ui.tabs.WeightTabContent
import com.lbthomas.healthcoach.features.settings.ui.tabs.sync.SyncTabContent
import kotlinx.coroutines.yield
import org.koin.compose.KoinApplication
import org.koin.compose.koinInject
import org.koin.dsl.koinConfiguration

internal enum class SettingsTab(val title: String, val icon: ImageVector) {
    APPEARANCE("Theme", Icons.Default.Palette),
    ACCESSIBILITY("Display", Icons.Default.Visibility),
    WEIGHT("Weight", Icons.Default.Scale),
    BLOOD_PRESSURE("BP", Icons.Default.Favorite),
    ONLINE("Online", Icons.Default.Cloud),
    SYNC("Sync", Icons.Default.Sync),
    ABOUT("About", Icons.Default.Info)
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun SettingsDialog(
    settingsViewModel: SettingsViewModel,
    isWide: Boolean = false,
    onDismiss: () -> Unit
) {
    val settings by settingsViewModel.settings.collectAsState()
    val focusRequester = remember { FocusRequester() }
    val sidebarScrollState = rememberScrollState()
    var selectedTab by remember { mutableStateOf(SettingsTab.ABOUT) }
    var expandedAccessibilityDropdown by remember { mutableStateOf<AccessibilityDropdown?>(null) }

    LaunchedEffect(Unit) {
        yield()
        focusRequester.requestFocus()
    }

    BasicAlertDialog(
        onDismissRequest = onDismiss,
        properties = DialogProperties(usePlatformDefaultWidth = false),
        modifier = (
            if (isWide) {
                Modifier.width(800.dp)
            } else {
                Modifier.fillMaxSize()
            }
        )
            .focusRequester(focusRequester)
            .focusable()
            .testTag("settings_dialog")
            .onDialogKeyEvents(
                onConfirm = onDismiss,
                onDismiss = onDismiss,
                onDismissDropdown = {
                    if (selectedTab == SettingsTab.ACCESSIBILITY && expandedAccessibilityDropdown != null) {
                        expandedAccessibilityDropdown = null
                        true
                    } else {
                        false
                    }
                }
            ),
    ) {
        Surface(
            shape = if (isWide) AlertDialogDefaults.shape else RectangleShape,
            color = AlertDialogDefaults.containerColor,
            tonalElevation = if (isWide) AlertDialogDefaults.TonalElevation else 0.dp,
            modifier = if (isWide) Modifier else Modifier.fillMaxSize()
        ) {
            BoxWithConstraints(modifier = Modifier.fillMaxWidth()) {
                val isCompact = maxWidth < 600.dp
                val sidebarWidth = if (isCompact) 68.dp else 88.dp
                val contentHorizontalPadding = if (isCompact) 12.dp else 24.dp
                val contentVerticalPadding = if (isCompact) 12.dp else 16.dp
                val dialogMinHeight = if (isCompact) 420.dp else 480.dp
                val dialogMaxHeight = if (isCompact) 600.dp else 850.dp

                Column(
                    modifier = if (isWide) {
                        Modifier
                            .fillMaxWidth()
                            .heightIn(min = dialogMinHeight, max = dialogMaxHeight)
                    } else {
                        Modifier.fillMaxSize()
                    }
                ) {
                    // Header
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = contentHorizontalPadding, vertical = 14.dp),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Text(
                            text = "Settings",
                            style = MaterialTheme.typography.headlineSmall,
                            fontWeight = FontWeight.SemiBold
                        )
                    }

                    HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)

                    // Master-Detail Body
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .weight(1f)
                    ) {
                        // Compact Master Sidebar (navigation rail items with label)
                        Surface(
                            modifier = Modifier
                                .width(sidebarWidth)
                                .fillMaxHeight(),
                            color = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.35f)
                        ) {
                            VerticalScrollbarBox(
                                state = sidebarScrollState,
                                modifier = Modifier.fillMaxSize()
                            ) {
                                Column(
                                    modifier = Modifier
                                        .fillMaxSize()
                                        .padding(vertical = 8.dp, horizontal = 2.dp)
                                        .verticalScroll(sidebarScrollState),
                                    horizontalAlignment = Alignment.CenterHorizontally,
                                    verticalArrangement = Arrangement.spacedBy(4.dp)
                                ) {
                                    SettingsTab.entries.forEach { tab ->
                                        val isSelected = selectedTab == tab
                                        NavigationRailItem(
                                            selected = isSelected,
                                            onClick = {
                                                selectedTab = tab
                                                expandedAccessibilityDropdown = null
                                            },
                                            icon = {
                                                Icon(
                                                    imageVector = tab.icon,
                                                    contentDescription = tab.title,
                                                    modifier = Modifier.size(20.dp)
                                                )
                                            },
                                            label = {
                                                Text(
                                                    text = tab.title,
                                                    style = MaterialTheme.typography.labelSmall,
                                                    fontWeight = if (isSelected) FontWeight.SemiBold else FontWeight.Normal,
                                                    maxLines = 1
                                                )
                                            },
                                            alwaysShowLabel = true
                                        )
                                    }
                                }
                            }
                        }

                        VerticalDivider(color = MaterialTheme.colorScheme.outlineVariant)

                        // Detail Pane
                        Box(
                            modifier = Modifier
                                .weight(1f)
                                .fillMaxHeight()
                                .padding(horizontal = contentHorizontalPadding, vertical = contentVerticalPadding),
                            contentAlignment = Alignment.TopCenter
                        ) {
                            Box(
                                modifier = Modifier
                                    .fillMaxHeight()
                                    .widthIn(max = 600.dp)
                                    .fillMaxWidth(),
                                contentAlignment = Alignment.TopCenter
                            ) {
                                when (selectedTab) {
                                    SettingsTab.APPEARANCE -> AppearanceTabContent(settings, settingsViewModel)
                                    SettingsTab.ACCESSIBILITY -> AccessibilityTabContent(
                                        settings = settings,
                                        settingsViewModel = settingsViewModel,
                                        expandedDropdown = expandedAccessibilityDropdown,
                                        onExpandedDropdownChange = { expandedAccessibilityDropdown = it }
                                    )
                                    SettingsTab.WEIGHT -> WeightTabContent(settings, settingsViewModel)
                                    SettingsTab.BLOOD_PRESSURE -> BloodPressureTabContent(settings, settingsViewModel)
                                    SettingsTab.ONLINE -> OnlineTabContent(settings, settingsViewModel)
                                    SettingsTab.SYNC -> SyncTabContent(settings, settingsViewModel)
                                    SettingsTab.ABOUT -> AboutTabContent(settingsViewModel)
                                }
                            }
                        }
                    }

                    HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)

                    // Footer
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = contentHorizontalPadding, vertical = 10.dp),
                        horizontalArrangement = Arrangement.End,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Button(onClick = onDismiss) {
                            Text("Close")
                        }
                    }
                }
            }
        }
    }
}

@Preview(widthDp = 800, heightDp = 700)
@Composable
private fun SettingsDialogPreview() {
    KoinApplication(
        configuration = koinConfiguration(declaration = { modules(previewAppModule) }),
        content = {
            val settingsViewModel: SettingsViewModel = koinInject()
            SettingsDialog(
                settingsViewModel = settingsViewModel,
                isWide = false,
                onDismiss = {}
            )
        }
    )
}

@Preview(widthDp = 1050, heightDp = 1000)
@Composable
private fun SettingsDialogWidePreview() {
    KoinApplication(
        configuration = koinConfiguration(declaration = { modules(previewAppModule) }),
        content = {
            val settingsViewModel: SettingsViewModel = koinInject()
            SettingsDialog(
                settingsViewModel = settingsViewModel,
                isWide = true,
                onDismiss = {}
            )
        }
    )
}
