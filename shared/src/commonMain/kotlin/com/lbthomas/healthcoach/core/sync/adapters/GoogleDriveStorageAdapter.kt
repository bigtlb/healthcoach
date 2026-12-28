package com.lbthomas.healthcoach.core.sync.adapters

import co.touchlab.kermit.Logger
import com.lbthomas.healthcoach.core.sync.FileMetadata
import com.lbthomas.healthcoach.core.sync.FileUtils
import com.lbthomas.healthcoach.core.sync.RemoteStorageAdapter
import com.lbthomas.healthcoach.core.sync.SyncConfig
import com.lbthomas.healthcoach.core.sync.SyncProviderType
import com.lbthomas.healthcoach.core.sync.auth.AuthRequirement
import com.lbthomas.healthcoach.core.sync.auth.AuthState
import com.lbthomas.healthcoach.core.sync.auth.GoogleOAuthManager
import com.lbthomas.healthcoach.core.sync.auth.ProviderCredentials
import com.lbthomas.healthcoach.core.sync.auth.RequiresAuth
import com.lbthomas.healthcoach.core.utils.generateUuid
import io.ktor.client.*
import io.ktor.client.call.*
import io.ktor.client.engine.cio.*
import io.ktor.client.plugins.contentnegotiation.*
import io.ktor.client.request.*
import io.ktor.client.statement.*
import io.ktor.http.*
import io.ktor.serialization.kotlinx.json.*
import io.ktor.utils.io.*
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlin.time.Instant
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json
import java.io.File
import java.io.FileOutputStream

@Serializable
private data class GoogleDriveFileListResponse(
    val files: List<GoogleDriveFileItem> = emptyList()
)

@Serializable
private data class GoogleDriveFileItem(
    val id: String = "",
    val name: String = "",
    val mimeType: String? = null,
    val parents: List<String>? = null,
    val trashed: Boolean? = null,
    val size: String? = null,
    val modifiedTime: String? = null,
    val md5Checksum: String? = null,
    val appProperties: Map<String, String>? = null
)

@Serializable
private data class GoogleDriveCreateFileRequest(
    val name: String,
    val parents: List<String>,
    val appProperties: Map<String, String>? = null
)

@Serializable
private data class GoogleDriveCreateFolderRequest(
    val name: String,
    val mimeType: String = "application/vnd.google-apps.folder"
)

@Serializable
private data class GoogleDriveUpdateMetadataRequest(
    val name: String? = null,
    val appProperties: Map<String, String>? = null
)

@Serializable
private data class GoogleDriveCopyFileRequest(
    val name: String,
    val parents: List<String>
)

data class GoogleDriveFolderInfo(
    val id: String,
    val name: String
)

/**
 * Storage adapter targeting the user's selected visible Google Drive folder.
 */
class GoogleDriveStorageAdapter(
    val customBasePath: String? = null,
    val clientId: String = GoogleOAuthManager.getResolvedClientId(),
    val accountEmail: String = "",
    val accessToken: String = "",
    val refreshToken: String = "",
    val scopes: List<String> = listOf(SCOPE_DRIVE_FILE),
    val googleDriveFolderId: String = "",
    val googleDriveFolderName: String = SyncConfig.DEFAULT_GOOGLE_DRIVE_FOLDER_NAME,
    private val httpClient: HttpClient? = null
) : RemoteStorageAdapter, RequiresAuth {

    override val providerType: SyncProviderType = SyncProviderType.GOOGLE_DRIVE
    override var lastOperationError: String? = null
        private set

    private var activeAccessToken: String = accessToken
    private var resolvedVisibleFolderInfo: GoogleDriveFolderInfo? = null

    private val _authState = MutableStateFlow<AuthState>(
        if (accessToken.isNotBlank() || refreshToken.isNotBlank()) {
            AuthState.Authenticated(accessToken.ifBlank { refreshToken })
        } else {
            AuthState.Unauthenticated
        }
    )
    override val authState: StateFlow<AuthState> = _authState.asStateFlow()

    override val requirement: AuthRequirement = AuthRequirement.OAuthClient(
        clientId = clientId,
        scopes = scopes
    )

    override val securityNotice: String =
        "HealthCoach stores its sync database in the visible My Drive folder '$googleDriveFolderName'. Google Picker grants access to the folder you choose; HealthCoach does not browse unrelated Drive files."

    private val clientDelegate = lazy {
        httpClient ?: HttpClient(CIO) {
            install(ContentNegotiation) {
                json(Json {
                    ignoreUnknownKeys = true
                    encodeDefaults = true
                    prettyPrint = false
                    isLenient = true
                })
            }
        }
    }
    private val client: HttpClient
        get() = clientDelegate.value

    override fun close() {
        if (httpClient == null && clientDelegate.isInitialized()) {
            clientDelegate.value.close()
        }
    }

    /**
     * The resolved target directory used by file-backed tests and local fallback storage.
     */
    val targetDirectory: String
        get() {
            if (!customBasePath.isNullOrBlank()) {
                val cleanFolderName = googleDriveFolderName.trimStart('/', '\\')
                    .ifBlank { SyncConfig.DEFAULT_GOOGLE_DRIVE_FOLDER_NAME }
                return FileUtils.joinPath(customBasePath, cleanFolderName)
            }
            return resolveGoogleDriveAppDirectory(googleDriveFolderName)
        }

    override suspend fun authenticate(credentials: ProviderCredentials): Result<String> {
        return try {
            val token = credentials.token.ifBlank { "gdt_${generateUuid()}" }
            activeAccessToken = token
            _authState.value = AuthState.Authenticated(token)
            if (!customBasePath.isNullOrBlank()) {
                FileUtils.ensureDirectoryExists(targetDirectory)
            }
            Result.success(token)
        } catch (e: Exception) {
            val msg = e.message ?: "Google Drive authentication failed"
            _authState.value = AuthState.Error(msg)
            Result.failure(e)
        }
    }

    suspend fun ensureVisibleFolder(): Result<GoogleDriveFolderInfo> {
        return try {
            if (!customBasePath.isNullOrBlank()) {
                FileUtils.ensureDirectoryExists(targetDirectory)
                Result.success(GoogleDriveFolderInfo(googleDriveFolderId.ifBlank { "local:$googleDriveFolderName" }, googleDriveFolderName))
            } else {
                Result.success(resolveVisibleFolder())
            }
        } catch (e: Exception) {
            Result.failure(e)
        }
    }

    private suspend fun resolveVisibleFolder(): GoogleDriveFolderInfo {
        resolvedVisibleFolderInfo?.let { return it }
        if (googleDriveFolderId.isNotBlank()) {
            val response = executeWithAuthRetry { token ->
                client.get("$API_BASE_URL/$googleDriveFolderId") {
                    header(HttpHeaders.Authorization, "Bearer $token")
                    parameter("fields", "id,name,mimeType,trashed")
                }
            }
            if (response.status != HttpStatusCode.OK) {
                throw IllegalStateException(lastOperationError ?: "Unable to access the selected Google Drive folder. Re-authorize Drive access and choose the folder again.")
            }
            val folder = response.body<GoogleDriveFileItem>()
            if (folder.mimeType != GOOGLE_FOLDER_MIME_TYPE || folder.trashed == true) {
                throw IllegalStateException("The selected Google Drive destination is no longer a folder. Choose a folder again.")
            }
            return GoogleDriveFolderInfo(folder.id, folder.name).also { resolvedVisibleFolderInfo = it }
        }

        val folderName = googleDriveFolderName.ifBlank { SyncConfig.DEFAULT_GOOGLE_DRIVE_FOLDER_NAME }
        val existing = findVisibleFile(folderName, ROOT_FOLDER_ID)
        if (existing != null && existing.mimeType == GOOGLE_FOLDER_MIME_TYPE) {
            return GoogleDriveFolderInfo(existing.id, existing.name).also { resolvedVisibleFolderInfo = it }
        }
        val response = executeWithAuthRetry { token ->
            client.post(API_BASE_URL) {
                header(HttpHeaders.Authorization, "Bearer $token")
                contentType(ContentType.Application.Json)
                parameter("fields", "id,name,mimeType")
                setBody(GoogleDriveCreateFolderRequest(folderName))
            }
        }
        if (response.status != HttpStatusCode.OK && response.status != HttpStatusCode.Created) {
            throw IllegalStateException(lastOperationError ?: "Unable to create the '$folderName' folder in Google Drive (${response.status}).")
        }
        val createdFolder = response.body<GoogleDriveFileItem>()
        if (createdFolder.id.isBlank()) throw IllegalStateException("Google Drive created the folder without returning its ID.")
        Logger.i("GoogleDriveStorageAdapter: Created visible My Drive folder '$folderName'")
        return GoogleDriveFolderInfo(createdFolder.id, createdFolder.name.ifBlank { folderName })
            .also { resolvedVisibleFolderInfo = it }
    }

    private suspend fun findVisibleFile(name: String, parentId: String): GoogleDriveFileItem? {
        val query = "name = '${escapeDriveQuery(name)}' and '$parentId' in parents and trashed = false"
        val response = executeWithAuthRetry { token ->
            client.get(API_BASE_URL) {
                header(HttpHeaders.Authorization, "Bearer $token")
                parameter("spaces", "drive")
                parameter("q", query)
                parameter("pageSize", 100)
                parameter("fields", "files(id,name,mimeType,parents,size,modifiedTime,md5Checksum,appProperties)")
            }
        }
        if (response.status != HttpStatusCode.OK) {
            throw IllegalStateException(lastOperationError ?: "Google Drive folder lookup failed (${response.status}).")
        }
        return response.body<GoogleDriveFileListResponse>().files.firstOrNull()
    }

    private suspend fun findSyncFile(fileName: String): GoogleDriveFileItem? {
        val gzFileName = if (fileName.endsWith(".gz")) fileName else "$fileName.gz"
        val folder = resolveVisibleFolder()
        val visibleFile = findVisibleFile(gzFileName, folder.id)
            ?: if (gzFileName != fileName) findVisibleFile(fileName, folder.id) else null
        return visibleFile
    }

    private fun findLocalSyncFile(fileName: String): File? {
        val gzFileName = if (fileName.endsWith(".gz")) fileName else "$fileName.gz"
        val directory = File(targetDirectory)
        return listOf(gzFileName, fileName).distinct().firstNotNullOfOrNull { name ->
            File(directory, name).takeIf { it.isFile }
        }
    }

    private fun escapeDriveQuery(value: String): String = value.replace("\\", "\\\\").replace("'", "\\'")

    override suspend fun disconnect(): Result<Unit> {
        activeAccessToken = ""
        _authState.value = AuthState.Unauthenticated
        return Result.success(Unit)
    }

    private suspend fun executeWithAuthRetry(block: suspend (token: String) -> HttpResponse): HttpResponse {
        lastOperationError = null
        var token = activeAccessToken
        var response = block(token)
        if (response.status == HttpStatusCode.Unauthorized && (refreshToken.isNotBlank() || clientId.isNotBlank())) {
            Logger.i("GoogleDriveStorageAdapter: Received HTTP 401, attempting token refresh...")
            val refreshRes = GoogleOAuthManager.refreshAccessToken(clientId, refreshToken)
            if (refreshRes.isSuccess) {
                val session = refreshRes.getOrThrow()
                activeAccessToken = session.accessToken
                token = session.accessToken
                response = block(token)
            }
        }
        if (response.status == HttpStatusCode.Forbidden) {
            val errorBody = try { response.bodyAsText() } catch (_: Exception) { "" }
            val missingScope = errorBody.contains("insufficientPermissions", ignoreCase = true) ||
                errorBody.contains("insufficient_scope", ignoreCase = true) ||
                errorBody.contains("insufficient authentication scopes", ignoreCase = true)
            lastOperationError = if (missingScope) {
                "Google Drive authorization is missing required permissions. Choose Re-authorize in Sync settings to grant the updated Drive access, then try again."
            } else {
                "Google Drive denied access to the selected folder or file. Re-authorize Drive access; if access is still denied, choose the destination folder again."
            }
        } else if (response.status == HttpStatusCode.Unauthorized) {
            lastOperationError = "Google Drive authorization has expired or was revoked. Re-authorize in Sync settings and try again."
        }
        return response
    }

    override suspend fun testConnection(): Result<Unit> {
        if (!isAuthenticated()) {
            return Result.failure(IllegalArgumentException("Google Drive account is not authenticated"))
        }

        if (!customBasePath.isNullOrBlank()) {
            return try {
                if (!FileUtils.ensureDirectoryExists(targetDirectory)) {
                    return Result.failure(IllegalStateException("Failed to access Google Drive sync folder: $targetDirectory"))
                }
                val isWritable = FileUtils.isDirectoryWritable(targetDirectory)
                if (isWritable) {
                    Result.success(Unit)
                } else {
                    Result.failure(IllegalStateException("Google Drive sync folder is not writable: $targetDirectory"))
                }
            } catch (e: Exception) {
                Result.failure(e)
            }
        }

        return try {
            val folder = resolveVisibleFolder()
            Logger.i("GoogleDriveStorageAdapter: Visible Google Drive destination is '${folder.name}' (${folder.id})")
            Result.success(Unit)
        } catch (e: Exception) {
            Logger.e("GoogleDriveStorageAdapter: testConnection failed: ${e.message}", e)
            Result.failure(e)
        }
    }

    override suspend fun getFileMetadata(fileName: String): FileMetadata? {
        if (!isAuthenticated()) return null

        if (!customBasePath.isNullOrBlank()) {
            val file = findLocalSyncFile(fileName) ?: return null
            val hash = FileUtils.calculateUncompressedSha256(file.absolutePath) ?: return null

            return FileMetadata(
                name = file.name,
                size = file.length(),
                lastModified = file.lastModified(),
                sha256Hash = hash,
                exists = true
            )
        }

        return try {
            val file = findSyncFile(fileName) ?: return null
            val sizeBytes = file.size?.toLongOrNull() ?: 0L
            val sha256 = file.appProperties?.get("sha256") ?: file.md5Checksum ?: ""
            val lastModified = try {
                file.modifiedTime?.let { Instant.parse(it).toEpochMilliseconds() } ?: 0L
            } catch (_: Exception) {
                0L
            }
            FileMetadata(
                name = file.name,
                size = sizeBytes,
                lastModified = lastModified,
                sha256Hash = sha256,
                exists = true
            )
        } catch (e: Exception) {
            lastOperationError = e.message ?: "Unable to read Google Drive sync metadata."
            Logger.e("GoogleDriveStorageAdapter: getFileMetadata error: ${e.message}", e)
            null
        }
    }

    override suspend fun downloadFile(fileName: String, destinationPath: String): Boolean {
        if (!isAuthenticated()) return false

        if (!customBasePath.isNullOrBlank()) {
            val source = findLocalSyncFile(fileName) ?: return false
            return FileUtils.decompressGzipIfNeeded(source.absolutePath, destinationPath)
        }

        return try {
            val file = findSyncFile(fileName)
            val fileId = file?.id
            if (fileId.isNullOrBlank()) {
                Logger.w("GoogleDriveStorageAdapter: Remote file '$fileName' not found in the selected folder")
                return false
            }

            val destFile = File(destinationPath)
            val destDir = destFile.parentFile ?: File(".")
            destDir.mkdirs()
            val tempFile = File(destDir, "${destFile.name}.download_${generateUuid()}")

            val downloadResponse = executeWithAuthRetry { token ->
                client.get("$API_BASE_URL/$fileId") {
                    header(HttpHeaders.Authorization, "Bearer $token")
                    parameter("alt", "media")
                }
            }

            if (downloadResponse.status != HttpStatusCode.OK) {
                Logger.e("GoogleDriveStorageAdapter: Download media failed with status: ${downloadResponse.status}")
                return false
            }

            val channel: ByteReadChannel = downloadResponse.bodyAsChannel()
            FileOutputStream(tempFile).use { output ->
                val buffer = ByteArray(8192)
                while (!channel.isClosedForRead) {
                    val bytesRead = channel.readAvailable(buffer, 0, buffer.size)
                    if (bytesRead <= 0) break
                    output.write(buffer, 0, bytesRead)
                }
            }

            if (!tempFile.exists() || tempFile.length() == 0L) {
                tempFile.delete()
                Logger.e("GoogleDriveStorageAdapter: Downloaded file is empty")
                return false
            }

            val decompressSuccess = FileUtils.decompressGzipIfNeeded(tempFile.absolutePath, destFile.absolutePath)
            tempFile.delete()

            if (decompressSuccess) {
                Logger.i("GoogleDriveStorageAdapter: Database downloaded successfully from Google Drive (${destFile.length()} bytes)")
            }
            decompressSuccess
        } catch (e: Exception) {
            lastOperationError = e.message ?: "Unable to download the Google Drive sync database."
            Logger.e("GoogleDriveStorageAdapter: Error downloading file: ${e.message}", e)
            false
        }
    }

    override suspend fun createSchemaBackup(
        fileName: String,
        schemaVersion: Long,
        expectedHash: String?
    ): Boolean {
        if (!isAuthenticated()) return false
        val gzFileName = if (fileName.endsWith(".gz")) fileName else "$fileName.gz"

        return try {
            if (!customBasePath.isNullOrBlank()) {
                val source = findLocalSyncFile(fileName) ?: return false
                val sourcePath = source.absolutePath
                val sourceHash = FileUtils.calculateUncompressedSha256(sourcePath) ?: return false
                if (!expectedHash.isNullOrBlank() && sourceHash != expectedHash) return false
                val backupPath = FileUtils.joinPath(
                    targetDirectory,
                    "${source.name}.schema-$schemaVersion.backup-${generateUuid()}"
                )
                if (!FileUtils.ensureDirectoryExists(targetDirectory)) return false
                return FileUtils.copyFile(sourcePath, backupPath) &&
                    FileUtils.calculateUncompressedSha256(backupPath) == sourceHash
            }

            val source = findSyncFile(fileName) ?: return false
            val sourceHash = source.appProperties?.get("sha256") ?: source.md5Checksum
            if (!expectedHash.isNullOrBlank() && sourceHash != expectedHash) return false

            val backupName = "${source.name}.schema-$schemaVersion.backup-${generateUuid()}"
            val folder = resolveVisibleFolder()
            val response = executeWithAuthRetry { token ->
                client.post("$API_BASE_URL/${source.id}/copy") {
                    header(HttpHeaders.Authorization, "Bearer $token")
                    contentType(ContentType.Application.Json)
                    setBody(GoogleDriveCopyFileRequest(backupName, listOf(folder.id)))
                }
            }
            response.status == HttpStatusCode.OK || response.status == HttpStatusCode.Created
        } catch (e: Exception) {
            Logger.e("GoogleDriveStorageAdapter: Failed to create schema backup: ${e.message}", e)
            false
        }
    }

    override suspend fun uploadFile(
        sourcePath: String,
        fileName: String,
        expectedHash: String?
    ): Boolean {
        if (!isAuthenticated()) return false

        val srcFile = File(sourcePath)
        if (!srcFile.exists()) {
            Logger.e("GoogleDriveStorageAdapter: Upload source file does not exist: $sourcePath")
            return false
        }

        val uncompressedHash = FileUtils.calculateFileSha256(sourcePath) ?: ""
        val gzFileName = if (fileName.endsWith(".gz")) fileName else "$fileName.gz"

        val tempGzFile = File(srcFile.parentFile ?: File("."), "${srcFile.name}.compress_${generateUuid()}.gz")
        val compressSuccess = FileUtils.compressGzip(sourcePath, tempGzFile.absolutePath)
        if (!compressSuccess || !tempGzFile.exists()) {
            tempGzFile.delete()
            Logger.e("GoogleDriveStorageAdapter: Failed to compress source file: $sourcePath")
            return false
        }

        return try {
            if (!customBasePath.isNullOrBlank()) {
                if (!FileUtils.ensureDirectoryExists(targetDirectory)) return false

                val targetPath = FileUtils.joinPath(targetDirectory, gzFileName)
                val legacyPath = FileUtils.joinPath(targetDirectory, fileName)

                if (expectedHash != null) {
                    val currentRemoteHash = when {
                        FileUtils.fileExists(targetPath) -> FileUtils.calculateUncompressedSha256(targetPath)
                        FileUtils.fileExists(legacyPath) -> FileUtils.calculateUncompressedSha256(legacyPath)
                        else -> null
                    }
                    if (currentRemoteHash != null && currentRemoteHash != expectedHash) {
                        return false
                    }
                }

                val tempFileName = "$gzFileName.tmp.${generateUuid()}"
                val tempFilePath = FileUtils.joinPath(targetDirectory, tempFileName)
                val copySuccess = FileUtils.copyFile(tempGzFile.absolutePath, tempFilePath)
                if (!copySuccess) {
                    FileUtils.deleteFile(tempFilePath)
                    return false
                }

                val moveSuccess = FileUtils.moveFile(tempFilePath, targetPath)
                if (!moveSuccess) {
                    FileUtils.deleteFile(tempFilePath)
                    return false
                }

                if (gzFileName != fileName && FileUtils.fileExists(legacyPath)) {
                    FileUtils.deleteFile(legacyPath)
                }
                return true
            }

            val compressedBytes = tempGzFile.readBytes()
            val folder = resolveVisibleFolder()
            val existingFile = findVisibleFile(gzFileName, folder.id)
                ?: if (gzFileName != fileName) findVisibleFile(fileName, folder.id) else null

            if (existingFile != null) {
                // Optimistic concurrency check
                if (!expectedHash.isNullOrBlank()) {
                    val currentRemoteHash = existingFile.appProperties?.get("sha256") ?: existingFile.md5Checksum
                    if (currentRemoteHash != null && currentRemoteHash != expectedHash) {
                        Logger.w("GoogleDriveStorageAdapter: Concurrent modification in Google Drive (expected: $expectedHash, remote: $currentRemoteHash)")
                        return false
                    }
                }

                val fileId = existingFile.id
                // Update metadata
                val metadataResponse = executeWithAuthRetry { token ->
                    client.patch("$API_BASE_URL/$fileId") {
                        header(HttpHeaders.Authorization, "Bearer $token")
                        contentType(ContentType.Application.Json)
                        setBody(
                            GoogleDriveUpdateMetadataRequest(
                                name = gzFileName,
                                appProperties = mapOf("sha256" to uncompressedHash, "compressed" to "true")
                            )
                        )
                    }
                }
                if (metadataResponse.status != HttpStatusCode.OK) {
                    Logger.e("GoogleDriveStorageAdapter: File metadata update failed with status: ${metadataResponse.status}")
                    return false
                }

                // Upload media content
                val uploadResponse = executeWithAuthRetry { token ->
                    client.patch("$UPLOAD_BASE_URL/$fileId") {
                        header(HttpHeaders.Authorization, "Bearer $token")
                        parameter("uploadType", "media")
                        contentType(ContentType.Application.OctetStream)
                        setBody(compressedBytes)
                    }
                }

                if (uploadResponse.status == HttpStatusCode.OK) {
                    Logger.i("GoogleDriveStorageAdapter: Updated '$gzFileName' in visible Google Drive folder '${folder.name}' (${compressedBytes.size} bytes compressed)")
                    true
                } else {
                    Logger.e("GoogleDriveStorageAdapter: Upload media content failed with status: ${uploadResponse.status}")
                    false
                }
            } else {
                // Create file metadata in the selected visible folder.
                val createResponse = executeWithAuthRetry { token ->
                    client.post(API_BASE_URL) {
                        header(HttpHeaders.Authorization, "Bearer $token")
                        contentType(ContentType.Application.Json)
                        setBody(
                            GoogleDriveCreateFileRequest(
                                name = gzFileName,
                                parents = listOf(folder.id),
                                appProperties = mapOf("sha256" to uncompressedHash, "compressed" to "true")
                            )
                        )
                    }
                }

                if (createResponse.status != HttpStatusCode.OK && createResponse.status != HttpStatusCode.Created) {
                    Logger.e("GoogleDriveStorageAdapter: Create file metadata failed with status: ${createResponse.status}")
                    return false
                }

                val createdItem = createResponse.body<GoogleDriveFileItem>()
                val fileId = createdItem.id

                // Upload initial content
                val uploadResponse = executeWithAuthRetry { token ->
                    client.patch("$UPLOAD_BASE_URL/$fileId") {
                        header(HttpHeaders.Authorization, "Bearer $token")
                        parameter("uploadType", "media")
                        contentType(ContentType.Application.OctetStream)
                        setBody(compressedBytes)
                    }
                }

                if (uploadResponse.status == HttpStatusCode.OK) {
                    Logger.i("GoogleDriveStorageAdapter: Uploaded initial '$gzFileName' to visible Google Drive folder '${folder.name}' (${compressedBytes.size} bytes compressed)")
                    true
                } else {
                    Logger.e("GoogleDriveStorageAdapter: Upload initial content failed with status: ${uploadResponse.status}")
                    false
                }
            }
        } catch (e: Exception) {
            lastOperationError = e.message ?: "Unable to upload the Google Drive sync database."
            Logger.e("GoogleDriveStorageAdapter: Error uploading to Google Drive: ${e.message}", e)
            false
        } finally {
            tempGzFile.delete()
        }
    }

    override suspend fun deleteFile(fileName: String): Boolean {
        if (!isAuthenticated()) return false
        val gzFileName = if (fileName.endsWith(".gz")) fileName else "$fileName.gz"
        val names = listOf(gzFileName, fileName).distinct()

        if (!customBasePath.isNullOrBlank()) {
            val directory = File(targetDirectory)
            for (name in names) {
                val file = File(directory, name)
                if (file.exists() && !file.delete()) return false
            }
            return names.none { File(directory, it).exists() }
        }

        return try {
            val folder = resolveVisibleFolder()
            val fileList = names.mapNotNull { findVisibleFile(it, folder.id) }
                .distinctBy { it.id }

            for (fileItem in fileList) {
                val delResponse = executeWithAuthRetry { token ->
                    client.delete("$API_BASE_URL/${fileItem.id}") {
                        header(HttpHeaders.Authorization, "Bearer $token")
                    }
                }
                if (delResponse.status != HttpStatusCode.OK && delResponse.status != HttpStatusCode.NoContent) {
                    Logger.w("GoogleDriveStorageAdapter: Delete file ${fileItem.id} returned status ${delResponse.status}")
                    return false
                }
            }
            val remaining = names.any { findVisibleFile(it, folder.id) != null }
            if (remaining) return false
            Logger.i("GoogleDriveStorageAdapter: Reset/deleted visible Google Drive file '$fileName' in '${folder.name}'")
            true
        } catch (e: Exception) {
            Logger.e("GoogleDriveStorageAdapter: Error deleting file '$fileName': ${e.message}", e)
            false
        }
    }

    private fun isAuthenticated(): Boolean {
        return activeAccessToken.isNotBlank() ||
                accessToken.isNotBlank() ||
                refreshToken.isNotBlank() ||
                _authState.value is AuthState.Authenticated
    }

    companion object {
        const val SCOPE_DRIVE_FILE = "https://www.googleapis.com/auth/drive.file"
        const val GOOGLE_FOLDER_MIME_TYPE = "application/vnd.google-apps.folder"
        const val ROOT_FOLDER_ID = "root"
        const val API_BASE_URL = "https://www.googleapis.com/drive/v3/files"
        const val UPLOAD_BASE_URL = "https://www.googleapis.com/upload/drive/v3/files"
        const val DEFAULT_CLIENT_ID = "dummy-desktop-client-id.apps.googleusercontent.com"

        fun resolveGoogleDriveAppDirectory(folderName: String = SyncConfig.DEFAULT_GOOGLE_DRIVE_FOLDER_NAME): String {
            val userHome = System.getProperty("user.home") ?: ""
            val userProfile = System.getenv("USERPROFILE") ?: ""

            val baseRoot = if (userProfile.isNotBlank()) {
                File(userProfile, ".healthcoach/google_drive")
            } else if (userHome.isNotBlank() && userHome != "/") {
                File(userHome, ".healthcoach/google_drive")
            } else {
                File(System.getProperty("java.io.tmpdir") ?: "/tmp", "healthcoach/google_drive")
            }
            val appDir = File(baseRoot, folderName.trimStart('/', '\\').ifBlank { SyncConfig.DEFAULT_GOOGLE_DRIVE_FOLDER_NAME })
            return appDir.absolutePath
        }
    }
}
