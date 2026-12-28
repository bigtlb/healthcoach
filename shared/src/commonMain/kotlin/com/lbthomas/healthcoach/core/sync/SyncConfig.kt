package com.lbthomas.healthcoach.core.sync

import kotlinx.serialization.Serializable

/**
 * Supported storage providers for synchronization.
 */
@Serializable
enum class SyncProviderType {
    LOCAL_FOLDER,
    GOOGLE_DRIVE,
    PEER_TO_PEER
}

/**
 * Configuration parameters for synchronization storage providers.
 */
@Serializable
data class SyncConfig(
    val providerType: SyncProviderType = SyncProviderType.LOCAL_FOLDER,
    val remoteFileName: String = DEFAULT_REMOTE_DB_NAME,
    val localFolderPath: String = "",
    val googleAccountEmail: String = "",
    val googleAccessToken: String = "",
    val googleRefreshToken: String = "",
    val googleDriveFolderId: String = "",
    val googleDriveFolderName: String = DEFAULT_GOOGLE_DRIVE_FOLDER_NAME,
    val peerServerHost: String = "",
    val peerServerPort: Int = DEFAULT_P2P_PORT,
    val peerServerToken: String = "",
    val peerServerName: String = "",
    val peerServerInstanceId: String = "",
    val clientInstanceId: String = "",
    val clientDeviceName: String = ""
) {
    companion object {
        const val DEFAULT_REMOTE_DB_NAME = "healthcoach.db"
        const val DEFAULT_P2P_PORT = 8765
        const val LOCAL_APP_SUBFOLDER = "com.lbthomas.healthcoach"
        const val DEFAULT_GOOGLE_DRIVE_FOLDER_NAME = "HealthCoach"
    }
}
