package com.lbthomas.healthcoach.core.sync

import com.lbthomas.healthcoach.core.sync.adapters.GoogleDriveStorageAdapter
import com.lbthomas.healthcoach.core.sync.adapters.LocalFolderAdapter
import com.lbthomas.healthcoach.core.sync.adapters.PeerToPeerStorageAdapter
import com.lbthomas.healthcoach.core.sync.auth.GoogleOAuthManager
import com.lbthomas.healthcoach.core.sync.p2p.PeerDiscoveryBrowser

/**
 * Factory for creating configured [RemoteStorageAdapter] instances.
 */
object StorageAdapterFactory {
    fun createAdapter(
        config: SyncConfig,
        discoveryBrowser: PeerDiscoveryBrowser? = null,
        onServerAddressUpdated: ((newHost: String, newPort: Int) -> Unit)? = null
    ): RemoteStorageAdapter {
        return when (config.providerType) {
            SyncProviderType.LOCAL_FOLDER -> {
                LocalFolderAdapter(
                    basePath = config.localFolderPath,
                    subFolder = SyncConfig.LOCAL_APP_SUBFOLDER
                )
            }
            SyncProviderType.GOOGLE_DRIVE -> {
                GoogleDriveStorageAdapter(
                    customBasePath = config.localFolderPath.ifBlank { null },
                    clientId = GoogleOAuthManager.getResolvedClientId(),
                    accountEmail = config.googleAccountEmail,
                    accessToken = config.googleAccessToken,
                    refreshToken = config.googleRefreshToken,
                    googleDriveFolderId = config.googleDriveFolderId,
                    googleDriveFolderName = config.googleDriveFolderName
                )
            }
            SyncProviderType.PEER_TO_PEER -> {
                PeerToPeerStorageAdapter(
                    serverHost = config.peerServerHost,
                    serverPort = config.peerServerPort,
                    serverToken = config.peerServerToken,
                    serverName = config.peerServerName,
                    clientInstanceId = config.clientInstanceId,
                    clientDeviceName = config.clientDeviceName,
                    serverInstanceId = config.peerServerInstanceId,
                    discoveryBrowser = discoveryBrowser,
                    onServerAddressUpdated = onServerAddressUpdated
                )
            }
        }
    }
}
