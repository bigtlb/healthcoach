package com.lbthomas.healthcoach.features.settings.ui.tabs

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalUriHandler
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.withStyle
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.dp
import com.lbthomas.healthcoach.core.utils.currentEpochMillis
import com.lbthomas.healthcoach.core.ui.VerticalScrollbarBox
import com.lbthomas.healthcoach.features.foodjournal.data.USDA_DEMO_KEY
import com.lbthomas.healthcoach.features.settings.SettingsViewModel
import com.lbthomas.healthcoach.features.settings.data.SettingsData
import com.lbthomas.healthcoach.features.settings.data.requestCountsForLastHour
import com.lbthomas.healthcoach.features.settings.ui.components.SettingSwitchRow
import com.lbthomas.healthcoach.features.settings.ui.components.SettingsDialogDefaults
import com.lbthomas.healthcoach.features.settings.ui.components.SettingsSection
import kotlinx.coroutines.delay
import org.koin.compose.KoinApplication
import org.koin.compose.koinInject
import org.koin.dsl.koinConfiguration

@Composable
internal fun OnlineTabContent(settings: SettingsData, settingsViewModel: SettingsViewModel) {
    val sessionCounts by settingsViewModel.onlineSearchSessionCounts.collectAsState()
    val scrollState = rememberScrollState()
    val uriHandler = LocalUriHandler.current
    var nowMillis by remember { mutableStateOf(currentEpochMillis()) }
    LaunchedEffect(Unit) {
        while (true) {
            delay(COUNT_REFRESH_INTERVAL_MILLIS)
            nowMillis = currentEpochMillis()
        }
    }
    val currentDay = (nowMillis / MILLIS_PER_DAY).toString()
    val dailyCounts = settings.onlineSearch.dailyRequestCounts
        .filterValues { it.day == currentDay }
        .mapValues { it.value.requestCount }
    val hourlyCounts = settings.onlineSearch.requestCountsForLastHour(nowMillis)
    val hosts = (sessionCounts.keys + dailyCounts.keys + hourlyCounts.keys).toSortedSet()

    VerticalScrollbarBox(state = scrollState, modifier = Modifier.fillMaxSize()) {
        Column(
            modifier = Modifier.fillMaxSize().verticalScroll(scrollState),
            verticalArrangement = Arrangement.spacedBy(SettingsDialogDefaults.SectionSpacing)
        ) {
            SettingsSection(title = "Online Food Search") {
                SettingSwitchRow(
                    text = "Allow online food searches",
                    checked = settings.onlineSearch.enabled,
                    onCheckedChange = { enabled ->
                        settingsViewModel.updateSettings {
                            it.copy(onlineSearch = it.onlineSearch.copy(enabled = enabled))
                        }
                    }
                )
                Text(
                    text = "Online lookups run only when you tap the cloud button.\nFood data remains in your local library.",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
                SettingSwitchRow(
                    text = "Open Food Facts",
                    checked = settings.onlineSearch.openFoodFactsEnabled,
                    onCheckedChange = { enabled ->
                        settingsViewModel.updateSettings {
                            it.copy(onlineSearch = it.onlineSearch.copy(openFoodFactsEnabled = enabled))
                        }
                    }
                )
                TextButton(onClick = { uriHandler.openUri(OPEN_FOOD_FACTS_URL) }) {
                    Text("Open Food Facts website")
                }
                SettingSwitchRow(
                    text = "USDA FoodData Central",
                    checked = settings.onlineSearch.usdaEnabled,
                    onCheckedChange = { enabled ->
                        settingsViewModel.updateSettings {
                            it.copy(onlineSearch = it.onlineSearch.copy(usdaEnabled = enabled))
                        }
                    }
                )
                TextButton(onClick = { uriHandler.openUri(USDA_FOOD_DATA_CENTRAL_URL) }) {
                    Text("USDA FoodData Central website")
                }
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text(
                        text = buildAnnotatedString {
                            append("When ")
                            withStyle(SpanStyle(fontWeight = FontWeight.Bold)) {
                                append("USDA")
                            }
                            append(" API Key is left blank ")
                            withStyle(SpanStyle(fontWeight = FontWeight.Bold)) {
                                append("DEMO_KEY")
                            }
                            append(" is used to provide a small number of calls per IP address.")
                        },
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                    Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
                        RateLimitRow("DEMO Key Hourly limit:", "30 per hour")
                        RateLimitRow("DEMO Key Daily limit:", "50 per hour")
                    }
                    RateLimitRow("With your API Key:", "1000 per hour")
                }
                OutlinedTextField(
                    value = settings.onlineSearch.usdaApiKey,
                    onValueChange = { apiKey ->
                        settingsViewModel.updateSettings {
                            it.copy(onlineSearch = it.onlineSearch.copy(usdaApiKey = apiKey))
                        }
                    },
                    label = { Text("USDA API key") },
                    placeholder = { Text(USDA_DEMO_KEY) },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth().padding(end = 32.dp)
                )
                Text(
                    text = "Request a free key from the link below, then paste it here.",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
                TextButton(onClick = { uriHandler.openUri(USDA_API_KEY_SIGNUP_URL) }) {
                    Text("Request a USDA API key")
                }
            }

            Card(
                modifier = Modifier.fillMaxWidth(),
                colors = CardDefaults.cardColors(
                    containerColor = MaterialTheme.colorScheme.secondaryContainer.copy(alpha = 0.4f)
                ),
                shape = MaterialTheme.shapes.small
            ) {
                Column(
                    modifier = Modifier.fillMaxWidth().padding(10.dp),
                    verticalArrangement = Arrangement.spacedBy(SettingsDialogDefaults.ItemSpacing)
                ) {
                    SettingSwitchRow(
                        text = "Detailed search logging",
                        checked = settings.onlineSearch.detailedSearchLogging,
                        onCheckedChange = { enabled ->
                            settingsViewModel.updateSettings {
                                it.copy(onlineSearch = it.onlineSearch.copy(detailedSearchLogging = enabled))
                            }
                        }
                    )
                    Text(
                        text = "When off, logs include response size and result count instead of the full response body.",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
            }

            SettingsSection(title = "API Request Counts") {
                if (hosts.isEmpty()) {
                    Text("No online requests yet.", style = MaterialTheme.typography.bodyMedium)
                } else {
                    hosts.forEach { host ->
                        Text(
                            text = "$host — session: ${sessionCounts[host] ?: 0}, last hour: ${hourlyCounts[host] ?: 0}, today: ${dailyCounts[host] ?: 0}",
                            style = MaterialTheme.typography.bodyMedium
                        )
                    }
                }
            }

            SettingsSection(title = "Recent Search Activity") {
                if (settings.onlineSearch.auditEntries.isEmpty()) {
                    Text("No recent online searches.", style = MaterialTheme.typography.bodyMedium)
                } else {
                    settings.onlineSearch.auditEntries.forEach { entry ->
                        Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
                            val status = entry.responseStatus?.let { "HTTP $it" } ?: "No response"
                            Text(
                                text = "${entry.action} '${entry.query}' — ${entry.host} — $status — ${entry.itemCount} items",
                                style = MaterialTheme.typography.bodySmall
                            )
                            entry.responseReason?.let { reason ->
                                Text(
                                    text = reason,
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.error
                                )
                            }
                        }
                    }
                    OutlinedButton(onClick = settingsViewModel::clearOnlineSearchAuditHistory) {
                        Text("Clear recent activity")
                    }
                }
            }
        }
    }
}

@Composable
private fun RateLimitRow(label: String, value: String) {
    Row(
        modifier = Modifier.fillMaxWidth(),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Text(
            text = label,
            modifier = Modifier.weight(1f),
            style = MaterialTheme.typography.bodySmall,
            fontWeight = FontWeight.Bold,
            color = MaterialTheme.colorScheme.onSurfaceVariant
        )
        Text(
            text = value,
            modifier = Modifier.weight(1f),
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant
        )
    }
}

private const val MILLIS_PER_DAY = 86_400_000L
private const val COUNT_REFRESH_INTERVAL_MILLIS = 60_000L
private const val OPEN_FOOD_FACTS_URL = "https://world.openfoodfacts.org/"
private const val USDA_FOOD_DATA_CENTRAL_URL = "https://fdc.nal.usda.gov/"
private const val USDA_API_KEY_SIGNUP_URL = "https://api.data.gov/signup/"

@Preview
@Composable
private fun OnlineTabPreview() {
    KoinApplication(
        configuration = koinConfiguration(declaration = { modules(com.lbthomas.healthcoach.core.di.previewAppModule) }),
        content = {
            val settingsViewModel: SettingsViewModel = koinInject()
            val settings by settingsViewModel.settings.collectAsState()
            Surface(modifier = Modifier.fillMaxSize().padding(16.dp)) {
                OnlineTabContent(settings, settingsViewModel)
            }
        }
    )
}