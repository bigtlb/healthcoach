package com.lbthomas.healthcoach.features.settings.ui.tabs.sync

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.selection.SelectionContainer
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Error
import androidx.compose.material.icons.automirrored.filled.OpenInNew
import androidx.compose.material3.Icon
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.dp
import com.lbthomas.healthcoach.features.settings.ui.components.*
import androidx.compose.ui.unit.sp
import com.lbthomas.healthcoach.core.sync.FileUtils
import com.lbthomas.healthcoach.core.sync.SyncProviderType
import com.lbthomas.healthcoach.Database
import com.lbthomas.healthcoach.core.ui.VerticalScrollbarBox
import com.lbthomas.healthcoach.core.ui.openInDefaultEditor
import com.lbthomas.healthcoach.core.utils.formatEpochMillis
import com.lbthomas.healthcoach.features.settings.data.SettingsData
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.withContext

// The log viewer shows the end of the log file and re-reads it on this interval.
private const val LOG_TAIL_BYTES = 64L * 1024
private const val LOG_REFRESH_INTERVAL_MS = 2_000L

/**
 * @param databaseFilePath absolute path of the local database file, or null if unknown.
 * @param logFilePath absolute path of the application log file, or null when the platform
 *   writes none (Android logs to Logcat).
 */
@Composable
internal fun SyncDiagnosticsSubTab(
    settings: SettingsData,
    databaseFilePath: String? = null,
    logFilePath: String? = null,
) {
    Column(
        modifier = Modifier.fillMaxWidth(),
        verticalArrangement = Arrangement.spacedBy(SettingsDialogDefaults.SectionSpacing)
    ) {
        SettingsSection(title = "Audit & Diagnostics") {
            Surface(
                shape = MaterialTheme.shapes.small,
                color = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.4f),
                border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
                modifier = Modifier.fillMaxWidth()
            ) {
                Column(
                    modifier = Modifier.padding(12.dp),
                    verticalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    Text(
                        text = "Configured Provider: ${when (settings.sync.syncProvider) { SyncProviderType.GOOGLE_DRIVE -> "Google Drive (${settings.sync.googleDriveFolderName.ifBlank { "HealthCoach" }})"; SyncProviderType.PEER_TO_PEER -> "Peer-to-Peer LAN"; else -> "Local Folder (/com.lbthomas.healthcoach)" }}",
                        style = MaterialTheme.typography.bodySmall,
                        fontWeight = FontWeight.Medium
                    )
                    if (settings.sync.syncProvider == SyncProviderType.PEER_TO_PEER) {
                        Text(
                            text = "Local Node ID: ${settings.peerSync.instanceId}",
                            style = MaterialTheme.typography.bodySmall
                        )
                        Text(
                            text = "Local Device Name: ${settings.peerSync.deviceName.ifBlank { "Unassigned" }}",
                            style = MaterialTheme.typography.bodySmall
                        )
                        Text(
                            text = "Embedded Server: ${if (settings.peerSync.isServerMode && settings.peerSync.localServerEnabled) "Enabled (Port ${settings.peerSync.localServerPort})" else "Disabled"}",
                            style = MaterialTheme.typography.bodySmall
                        )
                        Text(
                            text = "Target Peer Server: ${if (settings.peerSync.serverToken.isNotBlank()) "${settings.peerSync.serverName.ifBlank { "Peer Server" }} (${settings.peerSync.serverHost}:${settings.peerSync.serverPort}) - Authenticated" else if (settings.peerSync.serverHost.isNotBlank()) "${settings.peerSync.serverHost}:${settings.peerSync.serverPort} - Not Paired" else "None"}",
                            style = MaterialTheme.typography.bodySmall
                        )
                    }
                    Text(
                        text = "Remote File: ${settings.sync.remoteFileName}",
                        style = MaterialTheme.typography.bodySmall
                    )
                    Text(
                        text = "Last Synced: ${settings.sync.lastSyncTime?.let { formatEpochMillis(it) } ?: "Never"}",
                        style = MaterialTheme.typography.bodySmall
                    )
                    Text(
                        text = "Remote Snapshot Hash: ${settings.sync.lastSyncHash ?: "None"}",
                        style = MaterialTheme.typography.bodySmall
                    )
                    Text(
                        text = "Last Sync Status: ${settings.sync.lastSyncStatus}",
                        style = MaterialTheme.typography.bodySmall,
                        fontWeight = FontWeight.Medium,
                        color = if (settings.sync.lastSyncFailed) MaterialTheme.colorScheme.error else MaterialTheme.colorScheme.onSurface
                    )
                    Text(
                        text = "Database Schema: Local ${settings.sync.lastLocalSchemaVersion ?: Database.Companion.Schema.version}, remote ${settings.sync.lastRemoteSchemaVersion?.toString() ?: "unknown"}",
                        style = MaterialTheme.typography.bodySmall,
                        fontWeight = FontWeight.Medium
                    )
                    if (databaseFilePath != null) {
                        // Selectable so the path can be copied
                        SelectionContainer {
                            Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                                Text(
                                    text = "Database Folder: ${databaseFilePath.substringBeforeLast('/', missingDelimiterValue = ".")}",
                                    style = MaterialTheme.typography.bodySmall
                                )
                                Text(
                                    text = "Database File: ${databaseFilePath.substringAfterLast('/')}",
                                    style = MaterialTheme.typography.bodySmall
                                )
                            }
                        }
                    }
                }
            }
        }

        if (settings.sync.lastSyncFailed || !settings.sync.lastSyncError.isNullOrBlank()) {
            SettingsSection(title = "Error Diagnostics") {
                Surface(
                    shape = MaterialTheme.shapes.small,
                    color = MaterialTheme.colorScheme.errorContainer.copy(alpha = 0.6f),
                    border = BorderStroke(1.dp, MaterialTheme.colorScheme.error.copy(alpha = 0.5f)),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Column(
                        modifier = Modifier.padding(12.dp),
                        verticalArrangement = Arrangement.spacedBy(6.dp)
                    ) {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Icon(
                                imageVector = Icons.Default.Error,
                                contentDescription = "Sync Error",
                                tint = MaterialTheme.colorScheme.error,
                                modifier = Modifier.size(20.dp)
                            )
                            Spacer(modifier = Modifier.width(8.dp))
                            Text(
                                text = "Detailed Error Report",
                                style = MaterialTheme.typography.titleSmall,
                                color = MaterialTheme.colorScheme.onErrorContainer,
                                fontWeight = FontWeight.Bold
                            )
                        }

                        Text(
                            text = "Failure Category: ${settings.sync.lastSyncStatus}",
                            style = MaterialTheme.typography.bodyMedium,
                            fontWeight = FontWeight.SemiBold,
                            color = MaterialTheme.colorScheme.onErrorContainer
                        )

                        Text(
                            text = "Error Message:\n${settings.sync.lastSyncError ?: "Unknown error occurred during sync."}",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onErrorContainer
                        )

                        Spacer(modifier = Modifier.height(4.dp))
                        Text(
                            text = "Troubleshooting & Log Advice:\n• Check provider directory access and network connection.\n• Inspect application logs for the full stack trace:\n  - Desktop: healthcoach.log (in settings directory)\n  - Android: LogCat (tag: HealthCoach)",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onErrorContainer.copy(alpha = 0.85f)
                        )
                    }
                }
            }
        }

        SettingsSection(title = "Application Logging") {
            Surface(
                shape = MaterialTheme.shapes.small,
                color = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.4f),
                border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
                modifier = Modifier.fillMaxWidth()
            ) {
                Column(
                    modifier = Modifier.padding(12.dp),
                    verticalArrangement = Arrangement.spacedBy(4.dp)
                ) {
                    Text(
                        text = "• Desktop (JVM): Logs to the console and to `healthcoach.log` in the app data directory. At startup, a log over 5 MB is renamed to `healthcoach.log.1` (replacing the previous one) and a new log is started.",
                        style = MaterialTheme.typography.bodySmall
                    )
                    Text(
                        text = "• Android: Logs to Android system LogCat (tag: HealthCoach / Kermit).",
                        style = MaterialTheme.typography.bodySmall
                    )
                    if (logFilePath != null) {
                        SelectionContainer {
                            Text(
                                text = "Log File: $logFilePath",
                                style = MaterialTheme.typography.bodySmall,
                                fontWeight = FontWeight.Medium
                            )
                        }
                    }
                }
            }
            if (logFilePath != null) {
                Spacer(modifier = Modifier.height(8.dp))
                LogFileViewer(logFilePath)
            }
        }
    }
}

/**
 * Shows the end of the log file in a scrolling, selectable panel that refreshes every
 * [LOG_REFRESH_INTERVAL_MS]. It follows new lines while scrolled to the bottom; scrolling up
 * pauses that until the user scrolls back down.
 */
@Composable
private fun LogFileViewer(logFilePath: String) {
    var logText by remember(logFilePath) { mutableStateOf<String?>(null) }
    var openError by remember(logFilePath) { mutableStateOf<String?>(null) }
    val scrollState = rememberScrollState()

    LaunchedEffect(logFilePath) {
        while (true) {
            logText = withContext(Dispatchers.Default) { FileUtils.readUtf8Tail(logFilePath, LOG_TAIL_BYTES) }
            delay(LOG_REFRESH_INTERVAL_MS)
        }
    }

    // When the content grows, stay at the bottom if the view was already at the bottom.
    LaunchedEffect(scrollState) {
        var previousMax = 0
        snapshotFlow { scrollState.maxValue }.collect { newMax ->
            val wasAtBottom = scrollState.value >= previousMax - 8
            previousMax = newMax
            if (wasAtBottom) scrollState.scrollTo(newMax)
        }
    }

    Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Text(
                text = "Recent Log Output",
                style = MaterialTheme.typography.titleSmall,
                modifier = Modifier.weight(1f)
            )
            OutlinedButton(
                onClick = {
                    openError = openInDefaultEditor(logFilePath).exceptionOrNull()?.let {
                        "Could not open the log file: ${it.message ?: it::class.simpleName}"
                    }
                },
                enabled = logText != null
            ) {
                Icon(
                    imageVector = Icons.AutoMirrored.Filled.OpenInNew,
                    contentDescription = null,
                    modifier = Modifier.size(16.dp)
                )
                Spacer(modifier = Modifier.width(6.dp))
                Text("Open in Editor", style = MaterialTheme.typography.bodySmall)
            }
        }
        openError?.let {
            Text(text = it, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.error)
        }
        Surface(
            shape = MaterialTheme.shapes.small,
            color = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.6f),
            border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
            modifier = Modifier.fillMaxWidth().height(320.dp)
        ) {
            VerticalScrollbarBox(state = scrollState, modifier = Modifier.fillMaxSize()) {
                SelectionContainer {
                    Text(
                        text = when (val text = logText) {
                            null -> "The log file has not been created yet."
                            "" -> "The log file is empty."
                            else -> text
                        },
                        fontFamily = FontFamily.Monospace,
                        fontSize = 11.sp,
                        lineHeight = 15.sp,
                        modifier = Modifier
                            .fillMaxWidth()
                            .verticalScroll(scrollState)
                            .padding(start = 8.dp, top = 8.dp, end = 16.dp, bottom = 8.dp)
                    )
                }
            }
        }
    }
}

@Preview
@Composable
private fun SyncDiagnosticsSubTabPreview() {
    Surface(modifier = Modifier.fillMaxWidth().padding(16.dp)) {
        SyncDiagnosticsSubTab(settings = SettingsData())
    }
}
