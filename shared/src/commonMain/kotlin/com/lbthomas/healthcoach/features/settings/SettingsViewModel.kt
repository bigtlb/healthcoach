package com.lbthomas.healthcoach.features.settings

import app.cash.sqldelight.db.SqlDriver
import com.lbthomas.healthcoach.Database
import com.lbthomas.healthcoach.core.database.DriverFactory
import com.lbthomas.healthcoach.core.database.createDatabaseForDriver
import com.lbthomas.healthcoach.core.database.importFoodCatalogSeed
import com.lbthomas.healthcoach.core.database.notifyDatabaseQueriesChanged
import com.lbthomas.healthcoach.core.enums.FontSizePreference
import com.lbthomas.healthcoach.core.enums.GraphTimeFrame
import com.lbthomas.healthcoach.core.enums.SelectedPage
import com.lbthomas.healthcoach.core.enums.ShareImageType
import com.lbthomas.healthcoach.core.enums.ThemeMode
import com.lbthomas.healthcoach.core.enums.WeightUnit
import com.lbthomas.healthcoach.core.logging.LoggingConfig
import com.lbthomas.healthcoach.core.sync.StorageAdapterFactory
import com.lbthomas.healthcoach.core.sync.SyncConfig
import com.lbthomas.healthcoach.core.sync.SyncEngine
import com.lbthomas.healthcoach.core.sync.SyncProviderType
import com.lbthomas.healthcoach.core.sync.adapters.GoogleDriveFolderInfo
import com.lbthomas.healthcoach.core.sync.adapters.GoogleDriveStorageAdapter
import com.lbthomas.healthcoach.core.sync.auth.GoogleDriveFolderSelection
import com.lbthomas.healthcoach.core.sync.auth.GoogleOAuthManager
import com.lbthomas.healthcoach.core.sync.p2p.DiscoveredPeer
import com.lbthomas.healthcoach.core.sync.p2p.PairInitRequest
import com.lbthomas.healthcoach.core.sync.p2p.PairRequest
import com.lbthomas.healthcoach.core.sync.p2p.PairResponse
import com.lbthomas.healthcoach.core.sync.p2p.PeerDiscoveryAdvertiser
import com.lbthomas.healthcoach.core.sync.p2p.PeerDiscoveryBrowser
import com.lbthomas.healthcoach.core.sync.p2p.PeerServerManager
import com.lbthomas.healthcoach.core.sync.p2p.PeerServerStatus
import com.lbthomas.healthcoach.core.sync.p2p.PeerStatusResponse
import com.lbthomas.healthcoach.features.foodjournal.data.DefaultFoodData
import com.lbthomas.healthcoach.features.foodjournal.data.OnlineFoodSearcher
import com.lbthomas.healthcoach.features.settings.data.SettingsData
import com.lbthomas.healthcoach.features.settings.data.SettingsStore
import io.ktor.client.HttpClient
import io.ktor.client.call.body
import io.ktor.client.engine.cio.CIO
import io.ktor.client.plugins.contentnegotiation.ContentNegotiation
import io.ktor.client.request.get
import io.ktor.client.request.header
import io.ktor.client.request.post
import io.ktor.client.request.setBody
import io.ktor.http.ContentType
import io.ktor.http.HttpHeaders
import io.ktor.http.HttpStatusCode
import io.ktor.http.contentType
import io.ktor.serialization.kotlinx.json.json
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import kotlinx.serialization.json.Json

class SettingsViewModel {
    val settings: StateFlow<SettingsData>
    val persistence: SettingsStore?
    val peerServerManager: PeerServerManager?
    val discoveryAdvertiser: PeerDiscoveryAdvertiser?
    val discoveryBrowser: PeerDiscoveryBrowser?
    val syncEngine: SyncEngine?
    val driverFactory: DriverFactory?
    val sqlDriver: SqlDriver?
    val onlineSearchSessionCounts: StateFlow<Map<String, Int>>

    private val viewModelScope = CoroutineScope(Dispatchers.Default)

    val serverStatus: StateFlow<PeerServerStatus>
        get() = peerServerManager?.serverStatus ?: MutableStateFlow(PeerServerStatus()).asStateFlow()

    val discoveredPeers: StateFlow<List<DiscoveredPeer>>
        get() = discoveryBrowser?.discoveredPeers ?: MutableStateFlow(emptyList<DiscoveredPeer>()).asStateFlow()

    constructor(
        persistence: SettingsStore,
        peerServerManager: PeerServerManager? = null,
        discoveryAdvertiser: PeerDiscoveryAdvertiser? = null,
        discoveryBrowser: PeerDiscoveryBrowser? = null,
        syncEngine: SyncEngine? = null,
        driverFactory: DriverFactory? = null,
        sqlDriver: SqlDriver? = null,
        onlineFoodSearcher: OnlineFoodSearcher? = null
    ) {
        this.persistence = persistence
        this.settings = persistence.settings
        this.peerServerManager = peerServerManager
        this.discoveryAdvertiser = discoveryAdvertiser
        this.discoveryBrowser = discoveryBrowser
        this.syncEngine = syncEngine
        this.driverFactory = driverFactory
        this.sqlDriver = sqlDriver
        this.onlineSearchSessionCounts = onlineFoodSearcher?.sessionRequestCounts
            ?: MutableStateFlow(emptyMap<String, Int>()).asStateFlow()
        clearGoogleDriveCacheAfterSettingsMigration()
        setupDynamicPeerObservation()
    }

    constructor(
        settings: StateFlow<SettingsData>,
        peerServerManager: PeerServerManager? = null,
        discoveryAdvertiser: PeerDiscoveryAdvertiser? = null,
        discoveryBrowser: PeerDiscoveryBrowser? = null,
        syncEngine: SyncEngine? = null,
        driverFactory: DriverFactory? = null,
        sqlDriver: SqlDriver? = null,
        onlineFoodSearcher: OnlineFoodSearcher? = null
    ) {
        this.persistence = null
        this.settings = settings
        this.peerServerManager = peerServerManager
        this.discoveryAdvertiser = discoveryAdvertiser
        this.discoveryBrowser = discoveryBrowser
        this.syncEngine = syncEngine
        this.driverFactory = driverFactory
        this.sqlDriver = sqlDriver
        this.onlineSearchSessionCounts = onlineFoodSearcher?.sessionRequestCounts
            ?: MutableStateFlow(emptyMap<String, Int>()).asStateFlow()
        clearGoogleDriveCacheAfterSettingsMigration()
        setupDynamicPeerObservation()
    }

    private fun clearGoogleDriveCacheAfterSettingsMigration() {
        if (settings.value.sync.googleDriveMigrationNoticePending) {
            syncEngine?.clearLocalSyncCache(SyncProviderType.GOOGLE_DRIVE)
        }
    }

    private fun setupDynamicPeerObservation() {
        discoveryBrowser?.let { browser ->
            viewModelScope.launch {
                browser.discoveredPeers.collect { peers ->
                    val targetInstanceId = settings.value.peerSync.serverInstanceId
                    if (!targetInstanceId.isNullOrBlank()) {
                        val matching = peers.firstOrNull { it.instanceId == targetInstanceId }
                        if (matching != null && matching.host.isNotBlank() && matching.port > 0) {
                            val currentHost = settings.value.peerSync.serverHost
                            val currentPort = settings.value.peerSync.serverPort
                            if (matching.host != currentHost || matching.port != currentPort) {
                                LoggingConfig.clientLogger.i("Dynamic peer resolution updated server address from $currentHost:$currentPort to ${matching.host}:${matching.port} for target '$targetInstanceId'")
                                updateSettings {
                                    it.copy(
                                        peerSync = it.peerSync.copy(
                                            serverHost = matching.host,
                                            serverPort = matching.port,
                                            serverName = matching.name.ifBlank { it.peerSync.serverName }
                                        )
                                    )
                                }
                            }
                        }
                    }
                }
            }
        }
    }

    fun updateSettings(transform: (SettingsData) -> SettingsData) {
        if (persistence != null) {
            persistence.updateSettings(transform)
        } else if (settings is MutableStateFlow<SettingsData>) {
            settings.value = transform(settings.value)
        }
    }

    fun clearOnlineSearchAuditHistory() {
        updateSettings { it.copy(onlineSearch = it.onlineSearch.copy(auditEntries = emptyList())) }
    }

    fun setSelectedPage(page: SelectedPage) {
        updateSettings { it.copy(ui = it.ui.copy(selectedPage = page)) }
    }

    fun setSelectedGraphTimeFrame(timeFrame: GraphTimeFrame) {
        updateSettings { it.copy(ui = it.ui.copy(selectedGraphTimeFrame = timeFrame)) }
    }

    fun setThemeMode(themeMode: ThemeMode) {
        updateSettings { it.copy(appearance = it.appearance.copy(themeMode = themeMode)) }
    }

    fun setAppTheme(themeId: String) {
        updateSettings { it.copy(appearance = it.appearance.copy(appTheme = themeId)) }
    }

    fun setUiScale(scale: Float) {
        updateSettings { it.copy(accessibility = it.accessibility.copy(uiScale = scale)) }
    }

    fun setBodyTextSize(size: FontSizePreference) {
        updateSettings { it.copy(appearance = it.appearance.copy(bodyTextSize = size)) }
    }

    fun setLabelTextSize(size: FontSizePreference) {
        updateSettings { it.copy(appearance = it.appearance.copy(labelTextSize = size)) }
    }

    fun setWeightUnit(unit: WeightUnit) {
        updateSettings { it.copy(weight = it.weight.copy(unit = unit)) }
    }

    fun setWindowState(x: Int, y: Int, width: Int, height: Int, maximized: Boolean) {
        updateSettings {
            it.copy(
                ui = it.ui.copy(
                    windowX = x,
                    windowY = y,
                    windowWidth = width,
                    windowHeight = height,
                    windowMaximized = maximized
                )
            )
        }
    }

    fun setAdaptiveDisplay(adaptiveDisplay: Boolean) {
        updateSettings { it.copy(appearance = it.appearance.copy(adaptiveDisplay = adaptiveDisplay)) }
    }

    fun setSplitterPosition(position: Float) {
        updateSettings { it.copy(ui = it.ui.copy(splitterPosition = position)) }
    }

    fun setDailyNutritionExpanded(expanded: Boolean) {
        updateSettings { it.copy(ui = it.ui.copy(dailyNutritionExpanded = expanded)) }
    }

    fun setShowWeightInGraph(show: Boolean) {
        updateSettings { it.copy(weight = it.weight.copy(showInGraph = show)) }
    }

    fun setShowBloodPressureInGraph(show: Boolean) {
        updateSettings { it.copy(bloodPressure = it.bloodPressure.copy(showInGraph = show)) }
    }

    fun setShowPulseInGraph(show: Boolean) {
        updateSettings { it.copy(bloodPressure = it.bloodPressure.copy(showPulseInGraph = show)) }
    }

    fun setShowFoodJournalInGraph(show: Boolean) {
        updateSettings { it.copy(foodJournal = it.foodJournal.copy(showInGraph = show)) }
    }

    // Sharing settings
    fun setShareTimeFrame(timeFrame: GraphTimeFrame) {
        updateSettings { it.copy(sharing = it.sharing.copy(selectedTimeFrame = timeFrame)) }
    }

    fun setShowAbsoluteWeight(show: Boolean) {
        updateSettings { it.copy(sharing = it.sharing.copy(showAbsoluteWeight = show)) }
    }

    fun setShareImageType(imageType: ShareImageType) {
        updateSettings { it.copy(sharing = it.sharing.copy(imageType = imageType)) }
    }

    fun setMastodonInstance(instance: String) {
        updateSettings { it.copy(sharing = it.sharing.copy(mastodonInstance = instance)) }
    }

    fun updateSharingSettings(
        timeFrame: GraphTimeFrame? = null,
        showAbsoluteWeight: Boolean? = null,
        imageType: ShareImageType? = null,
        mastodonInstance: String? = null
    ) {
        updateSettings {
            it.copy(
                sharing = it.sharing.copy(
                    selectedTimeFrame = timeFrame ?: it.sharing.selectedTimeFrame,
                    showAbsoluteWeight = showAbsoluteWeight ?: it.sharing.showAbsoluteWeight,
                    imageType = imageType ?: it.sharing.imageType,
                    mastodonInstance = mastodonInstance ?: it.sharing.mastodonInstance
                )
            )
        }
    }

    fun isPeerServerEligible(settingsData: SettingsData = settings.value): Boolean {
        return settingsData.sync.syncEnabled &&
            settingsData.sync.syncProvider == SyncProviderType.PEER_TO_PEER &&
            settingsData.peerSync.isServerMode &&
            settingsData.peerSync.localServerEnabled
    }

    fun setSyncEnabled(enabled: Boolean) {
        updateSettings { it.copy(sync = it.sync.copy(syncEnabled = enabled)) }
        val current = settings.value
        if (isPeerServerEligible(current)) {
            viewModelScope.launch {
                val res = peerServerManager?.start(current.peerSync.localServerPort)
                val boundPort = res?.getOrNull() ?: current.peerSync.localServerPort
                discoveryAdvertiser?.startAdvertising(
                    instanceId = current.peerSync.instanceId,
                    deviceName = current.peerSync.deviceName,
                    port = boundPort
                )
            }
        } else {
            viewModelScope.launch {
                discoveryAdvertiser?.stopAdvertising()
                peerServerManager?.stop()
            }
        }
    }

    fun setSyncProvider(provider: SyncProviderType) {
        updateSettings { it.copy(sync = it.sync.copy(syncProvider = provider)) }
        val current = settings.value
        if (isPeerServerEligible(current)) {
            viewModelScope.launch {
                val res = peerServerManager?.start(current.peerSync.localServerPort)
                val boundPort = res?.getOrNull() ?: current.peerSync.localServerPort
                discoveryAdvertiser?.startAdvertising(
                    instanceId = current.peerSync.instanceId,
                    deviceName = current.peerSync.deviceName,
                    port = boundPort
                )
            }
        } else {
            viewModelScope.launch {
                discoveryAdvertiser?.stopAdvertising()
                peerServerManager?.stop()
            }
        }
    }

    fun setLocalSyncPath(path: String) {
        val previous = settings.value.sync.localSyncPath
        if (previous != path) {
            syncEngine?.clearLocalSyncCache(SyncProviderType.LOCAL_FOLDER)
        }
        updateSettings { it.copy(sync = it.sync.copy(localSyncPath = path)) }
    }

    fun setGoogleSession(
        email: String,
        accessToken: String = "",
        refreshToken: String = "",
        tokenStatus: String = "Active",
        expiresAt: Long? = null,
        refreshTokenExpiresAt: Long? = null
    ) {
        val prevEmail = settings.value.sync.googleAccountEmail
        val sessionEmail = email.ifBlank { prevEmail }
        val accountChanged = prevEmail.isNotBlank() && sessionEmail.isNotBlank() && prevEmail != sessionEmail
        if (accountChanged) {
            syncEngine?.clearLocalSyncCache(SyncProviderType.GOOGLE_DRIVE)
        }
        updateSettings {
            it.copy(
                sync = it.sync.copy(
                    googleAccountEmail = sessionEmail,
                    googleAccessToken = accessToken,
                    googleRefreshToken = refreshToken,
                    googleTokenStatus = tokenStatus,
                    googleTokenExpiresAt = expiresAt,
                    googleRefreshTokenExpiresAt = if (refreshToken.isNotBlank()) refreshTokenExpiresAt else null,
                    googleDriveFolderId = if (accountChanged) "" else it.sync.googleDriveFolderId,
                    googleDriveFolderName = if (accountChanged) SyncConfig.DEFAULT_GOOGLE_DRIVE_FOLDER_NAME else it.sync.googleDriveFolderName
                )
            )
        }
    }

    fun clearGoogleSession() {
        syncEngine?.clearLocalSyncCache(SyncProviderType.GOOGLE_DRIVE)
        updateSettings {
            it.copy(
                sync = it.sync.copy(
                    googleAccessToken = "",
                    googleRefreshToken = "",
                    googleAccountEmail = "",
                    googleTokenStatus = "Revoked",
                    googleTokenExpiresAt = null,
                    googleRefreshTokenExpiresAt = null
                )
            )
        }
    }

    fun dismissGoogleDriveMigrationNotice() {
        updateSettings {
            it.copy(sync = it.sync.copy(googleDriveMigrationNoticePending = false))
        }
    }

    fun setGoogleTokenExpiresAt(expiresAt: Long?) {
        updateSettings { it.copy(sync = it.sync.copy(googleTokenExpiresAt = expiresAt)) }
    }

    fun setGoogleRefreshTokenExpiresAt(expiresAt: Long?) {
        updateSettings { it.copy(sync = it.sync.copy(googleRefreshTokenExpiresAt = expiresAt)) }
    }

    fun setGoogleTokenStatus(status: String) {
        updateSettings { it.copy(sync = it.sync.copy(googleTokenStatus = status)) }
    }

    fun setGoogleAccessToken(token: String) {
        updateSettings { it.copy(sync = it.sync.copy(googleAccessToken = token)) }
    }

    fun setGoogleAccountEmail(email: String) {
        val prevEmail = settings.value.sync.googleAccountEmail
        if (prevEmail.isNotBlank() && prevEmail != email) {
            syncEngine?.clearLocalSyncCache(SyncProviderType.GOOGLE_DRIVE)
        }
        updateSettings { it.copy(sync = it.sync.copy(googleAccountEmail = email)) }
    }

    fun setGoogleDriveFolder(folder: GoogleDriveFolderInfo) {
        val current = settings.value.sync
        if (current.googleDriveFolderId != folder.id || current.googleDriveFolderName != folder.name) {
            syncEngine?.clearLocalSyncCache(SyncProviderType.GOOGLE_DRIVE)
        }
        updateSettings {
            it.copy(
                sync = it.sync.copy(
                    googleDriveFolderId = folder.id,
                    googleDriveFolderName = folder.name.ifBlank { SyncConfig.DEFAULT_GOOGLE_DRIVE_FOLDER_NAME }
                )
            )
        }
    }

    suspend fun selectGoogleDriveFolder(): Result<GoogleDriveFolderSelection> =
        GoogleOAuthManager.selectDriveFolder()

    suspend fun createOrUseDefaultGoogleDriveFolder(): Result<GoogleDriveFolderInfo> {
        val sync = settings.value.sync
        if (sync.googleAccessToken.isBlank()) {
            return Result.failure(IllegalStateException("Authorize Google Drive before creating its sync folder."))
        }
        val adapter = GoogleDriveStorageAdapter(
            clientId = GoogleOAuthManager.getResolvedClientId(),
            accountEmail = sync.googleAccountEmail,
            accessToken = sync.googleAccessToken,
            refreshToken = sync.googleRefreshToken,
            googleDriveFolderName = SyncConfig.DEFAULT_GOOGLE_DRIVE_FOLDER_NAME
        )
        return adapter.ensureVisibleFolder()
    }

    fun setAutoSyncOnClose(enabled: Boolean) {
        updateSettings { it.copy(sync = it.sync.copy(autoSyncOnClose = enabled)) }
    }

    fun setAutoSyncIntervalMinutes(minutes: Int) {
        updateSettings { it.copy(sync = it.sync.copy(autoSyncIntervalMinutes = minutes)) }
    }

    fun setPeerServerEnabled(enabled: Boolean) {
        updateSettings { it.copy(peerSync = it.peerSync.copy(localServerEnabled = enabled)) }
        val current = settings.value
        if (isPeerServerEligible(current)) {
            viewModelScope.launch {
                val res = peerServerManager?.start(current.peerSync.localServerPort)
                val boundPort = res?.getOrNull() ?: current.peerSync.localServerPort
                discoveryAdvertiser?.startAdvertising(
                    instanceId = current.peerSync.instanceId,
                    deviceName = current.peerSync.deviceName,
                    port = boundPort
                )
            }
        } else {
            viewModelScope.launch {
                discoveryAdvertiser?.stopAdvertising()
                peerServerManager?.stop()
            }
        }
    }

    fun setPeerIsServerMode(isServer: Boolean) {
        updateSettings { it.copy(peerSync = it.peerSync.copy(isServerMode = isServer)) }
        val current = settings.value
        if (isPeerServerEligible(current)) {
            viewModelScope.launch {
                val res = peerServerManager?.start(current.peerSync.localServerPort)
                val boundPort = res?.getOrNull() ?: current.peerSync.localServerPort
                discoveryAdvertiser?.startAdvertising(
                    instanceId = current.peerSync.instanceId,
                    deviceName = current.peerSync.deviceName,
                    port = boundPort
                )
            }
        } else {
            viewModelScope.launch {
                discoveryAdvertiser?.stopAdvertising()
                peerServerManager?.stop()
            }
        }
    }

    fun setPeerServerPort(port: Int) {
        updateSettings { it.copy(peerSync = it.peerSync.copy(localServerPort = port)) }
        val current = settings.value
        if (isPeerServerEligible(current)) {
            viewModelScope.launch {
                val res = peerServerManager?.restart(port)
                val boundPort = res?.getOrNull() ?: port
                discoveryAdvertiser?.startAdvertising(
                    instanceId = current.peerSync.instanceId,
                    deviceName = current.peerSync.deviceName,
                    port = boundPort
                )
            }
        }
    }

    fun setPeerServerPin(pin: String) {
        updateSettings { it.copy(peerSync = it.peerSync.copy(localServerPin = pin)) }
    }

    fun setDeviceName(deviceName: String) {
        updateSettings { it.copy(peerSync = it.peerSync.copy(deviceName = deviceName)) }
        val current = settings.value
        if (isPeerServerEligible(current)) {
            val port = peerServerManager?.serverStatus?.value?.port ?: current.peerSync.localServerPort
            discoveryAdvertiser?.startAdvertising(
                instanceId = current.peerSync.instanceId,
                deviceName = deviceName,
                port = port
            )
        }
    }

    fun startDiscovery() {
        discoveryBrowser?.startBrowsing(settings.value.peerSync.instanceId)
    }

    fun stopDiscovery() {
        discoveryBrowser?.stopBrowsing()
    }

    fun refreshDiscovery() {
        discoveryBrowser?.stopBrowsing()
        discoveryBrowser?.clearPeers()
        discoveryBrowser?.startBrowsing(settings.value.peerSync.instanceId)
    }

    fun setPeerClientTarget(
        instanceId: String?,
        host: String,
        port: Int,
        token: String,
        name: String
    ) {
        val prev = settings.value.peerSync
        if (prev.serverHost != host || prev.serverPort != port || prev.serverToken != token) {
            syncEngine?.clearLocalSyncCache(SyncProviderType.PEER_TO_PEER)
        }
        updateSettings {
            it.copy(
                peerSync = it.peerSync.copy(
                    serverInstanceId = instanceId,
                    serverHost = host,
                    serverPort = port,
                    serverToken = token,
                    serverName = name
                )
            )
        }
    }

    fun disconnectPeerClient() {
        setPeerClientTarget(null, "", SyncConfig.DEFAULT_P2P_PORT, "", "")
    }

    fun clearServerHistory() {
        peerServerManager?.clearAllSessions()
        updateSettings { it.copy(peerSync = it.peerSync.copy(localServerHistory = emptyList())) }
    }

    suspend fun requestPairingPin(
        host: String,
        port: Int
    ): Result<Unit> {
        val current = settings.value
        val client = HttpClient(CIO) {
            install(ContentNegotiation) {
                json(Json {
                    ignoreUnknownKeys = true
                    encodeDefaults = true
                    prettyPrint = false
                })
            }
        }

        return try {
            val response = client.post("http://${host.trim()}:$port/api/v1/auth/request-pin") {
                contentType(ContentType.Application.Json)
                setBody(
                    PairInitRequest(
                        clientInstanceId = current.peerSync.instanceId,
                        clientName = current.peerSync.deviceName.ifBlank { "HealthCoach Client" }
                    )
                )
            }
            if (response.status == HttpStatusCode.OK) {
                Result.success(Unit)
            } else {
                Result.failure(IllegalStateException("Server returned HTTP ${response.status} when requesting PIN"))
            }
        } catch (e: Exception) {
            LoggingConfig.clientLogger.e("Request pairing PIN failed: ${e.message}", e)
            Result.failure(e)
        } finally {
            client.close()
        }
    }

    suspend fun pairWithPeer(
        host: String,
        port: Int,
        pin: String
    ): Result<PairResponse> {
        val current = settings.value
        val client = HttpClient(CIO) {
            install(ContentNegotiation) {
                json(Json {
                    ignoreUnknownKeys = true
                    encodeDefaults = true
                    prettyPrint = false
                })
            }
        }

        return try {
            val response = client.post("http://${host.trim()}:$port/api/v1/auth/pair") {
                contentType(ContentType.Application.Json)
                setBody(
                    PairRequest(
                        clientInstanceId = current.peerSync.instanceId,
                        clientName = current.peerSync.deviceName.ifBlank { "HealthCoach Client" },
                        pin = pin
                    )
                )
            }

            if (response.status == HttpStatusCode.OK) {
                val pairResp = response.body<PairResponse>()
                setPeerClientTarget(
                    instanceId = pairResp.serverInstanceId,
                    host = host.trim(),
                    port = port,
                    token = pairResp.token,
                    name = pairResp.serverName
                )
                Result.success(pairResp)
            } else if (response.status == HttpStatusCode.Unauthorized) {
                Result.failure(IllegalStateException("Invalid PIN entered for server"))
            } else {
                Result.failure(IllegalStateException("Pairing failed (HTTP ${response.status})"))
            }
        } catch (e: Exception) {
            LoggingConfig.clientLogger.e("Pairing request failed: ${e.message}", e)
            Result.failure(e)
        } finally {
            client.close()
        }
    }

    suspend fun testPeerConnection(
        host: String = settings.value.peerSync.serverHost,
        port: Int = settings.value.peerSync.serverPort,
        token: String = settings.value.peerSync.serverToken,
        targetInstanceId: String? = settings.value.peerSync.serverInstanceId
    ): Result<PeerStatusResponse> {
        val initialResult = performTestConnection(host, port, token)
        if (initialResult.isSuccess) {
            return initialResult
        }

        // Fallback: If initial connection failed and we have a target server instance ID, attempt dynamic mDNS resolution
        if (!targetInstanceId.isNullOrBlank() && discoveryBrowser != null) {
            LoggingConfig.clientLogger.i("Initial test connection to $host:$port failed. Probing via mDNS for server instance '$targetInstanceId'...")
            val resolvedPeer = discoveryBrowser.resolvePeer(targetInstanceId, timeoutMillis = 3000L)
            if (resolvedPeer != null && resolvedPeer.host.isNotBlank() && resolvedPeer.port > 0) {
                if (resolvedPeer.host != host || resolvedPeer.port != port) {
                    LoggingConfig.clientLogger.i("Discovered server at ${resolvedPeer.host}:${resolvedPeer.port}. Updating settings and retrying connection test...")
                    updateSettings {
                        it.copy(
                            peerSync = it.peerSync.copy(
                                serverHost = resolvedPeer.host,
                                serverPort = resolvedPeer.port,
                                serverName = resolvedPeer.name.ifBlank { it.peerSync.serverName }
                            )
                        )
                    }
                    return performTestConnection(resolvedPeer.host, resolvedPeer.port, token)
                }
            }
        }

        return initialResult
    }

    private suspend fun performTestConnection(
        host: String,
        port: Int,
        token: String
    ): Result<PeerStatusResponse> {
        if (host.isBlank() || port <= 0) {
            return Result.failure(IllegalArgumentException("Server host and port must be specified"))
        }
        val client = HttpClient(CIO) {
            install(ContentNegotiation) {
                json(Json {
                    ignoreUnknownKeys = true
                    encodeDefaults = true
                    prettyPrint = false
                })
            }
        }
        return try {
            val response = client.get("http://${host.trim()}:$port/api/v1/status") {
                if (token.isNotBlank()) {
                    header(HttpHeaders.Authorization, "Bearer $token")
                }
            }
            if (response.status == HttpStatusCode.OK) {
                val statusResponse = response.body<PeerStatusResponse>()
                Result.success(statusResponse)
            } else {
                Result.failure(IllegalStateException("Server returned HTTP ${response.status}"))
            }
        } catch (e: Exception) {
            Result.failure(e)
        } finally {
            client.close()
        }
    }

    fun initializeServerIfEnabled() {
        val current = settings.value
        if (isPeerServerEligible(current)) {
            viewModelScope.launch {
                val res = peerServerManager?.start(current.peerSync.localServerPort)
                val boundPort = res?.getOrNull() ?: current.peerSync.localServerPort
                discoveryAdvertiser?.startAdvertising(
                    instanceId = current.peerSync.instanceId,
                    deviceName = current.peerSync.deviceName,
                    port = boundPort
                )
            }
        }
    }

    fun shutdownServerAndDiscovery() {
        viewModelScope.launch {
            discoveryAdvertiser?.stopAdvertising()
            discoveryBrowser?.stopBrowsing()
            peerServerManager?.stop()
        }
    }

    suspend fun reapplyBundledFoodCatalog(): Result<Unit> {
        val factory = driverFactory
            ?: return Result.failure(IllegalStateException("The database driver is not available."))
        val targetDriver = sqlDriver
            ?: return Result.failure(IllegalStateException("The database connection is not available."))

        return try {
            withContext(Dispatchers.IO) {
                val seedDriver = factory.createFoodCatalogSeedDriver(factory.getFoodCatalogSeedDatabasePath())
                try {
                    importFoodCatalogSeed(
                        database = Database(targetDriver),
                        driver = targetDriver,
                        seedDriver = seedDriver,
                        force = true
                    )
                    targetDriver.notifyDatabaseQueriesChanged()
                } finally {
                    seedDriver.close()
                }
            }
            Result.success(Unit)
        } catch (e: Exception) {
            Result.failure(e)
        }
    }

    /**
     * Resets local database by clearing metric entries, resetting sync cache/metadata,
     * and resetting user settings to defaults.
     *
     * @param resetFoodDefinitions if true, clears all custom food items and units and restores
     * only default common foods. If false (default), preserves user-defined foods and units.
     */
    suspend fun resetDatabaseAndSettings(resetFoodDefinitions: Boolean = false): Result<Unit> {
        return try {
            withContext(Dispatchers.IO) {
                if (driverFactory != null) {
                    val driver = driverFactory.createDriver()
                    try {
                        driver.execute(null, "DELETE FROM weightEntry", 0, null)
                        driver.execute(null, "DELETE FROM bloodPressureEntry", 0, null)
                        driver.execute(null, "DELETE FROM mealEntry", 0, null)
                        if (resetFoodDefinitions) {
                            driver.execute(null, "DELETE FROM foodNutrient", 0, null)
                            driver.execute(null, "DELETE FROM foodCode", 0, null)
                            driver.execute(null, "DELETE FROM foodCodeConflict", 0, null)
                            driver.execute(null, "DELETE FROM foodPortion WHERE basisPortionId IS NOT NULL", 0, null)
                            driver.execute(null, "DELETE FROM foodPortion", 0, null)
                            driver.execute(null, "DELETE FROM foodItem", 0, null)
                            driver.execute(null, "DELETE FROM foodUnit", 0, null)
                            driver.execute(null, "DELETE FROM foodCatalogSeedMetadata", 0, null)
                        }
                        driver.execute(null, "DELETE FROM profileSetting", 0, null)

                        val db = createDatabaseForDriver(driver, driverFactory)
                        DefaultFoodData.ensureDefaultFoodData(db)
                        driver.notifyDatabaseQueriesChanged()
                    } finally {
                        try { driver.close() } catch (_: Exception) {}
                    }
                }
            }

            sqlDriver?.notifyDatabaseQueriesChanged()

            // Clear local sync staging and cache files
            syncEngine?.clearLocalSyncCache()

            // Reset settings store
            persistence?.resetSettings() ?: run {
                if (settings is MutableStateFlow<SettingsData>) {
                    settings.value = SettingsData()
                }
            }

            LoggingConfig.clientLogger.i("Database and settings have been reset to defaults.")
            Result.success(Unit)
        } catch (e: Exception) {
            LoggingConfig.clientLogger.e("Failed to reset database and settings: ${e.message}", e)
            Result.failure(e)
        }
    }

    /**
     * Resets the remote sync destination file for a specific provider.
     */
    suspend fun resetRemoteDestination(
        providerType: SyncProviderType? = null,
        localFolderOverride: String? = null
    ): Result<Unit> {
        val targetType = providerType ?: settings.value.sync.syncProvider
        if (targetType == SyncProviderType.PEER_TO_PEER) {
            return Result.failure(IllegalStateException("Peer to Peer storage cannot be remotely reset."))
        }

        val baseConfig = settings.value.toSyncConfig().copy(
            providerType = targetType,
            localFolderPath = localFolderOverride ?: settings.value.sync.localSyncPath
        )
        val adapter = StorageAdapterFactory.createAdapter(baseConfig)

        return try {
            if (syncEngine != null) {
                syncEngine.resetRemoteDestination(adapter)
            } else {
                val deleteSuccess = adapter.deleteFile()
                if (deleteSuccess) Result.success(Unit) else Result.failure(Exception("Failed to delete remote destination file"))
            }
        } finally {
            try {
                adapter.close()
            } catch (e: Exception) {
                LoggingConfig.clientLogger.w("Failed to close sync adapter after remote reset: ${e.message}")
            }
        }
    }

}
