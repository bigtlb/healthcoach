package com.lbthomas.healthcoach.core.sync.auth

import android.app.Activity
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.result.IntentSenderRequest
import androidx.activity.result.contract.ActivityResultContracts
import co.touchlab.kermit.Logger
import com.google.android.gms.auth.api.identity.AuthorizationRequest
import com.google.android.gms.auth.api.identity.AuthorizationRequest.ResourceParameter
import com.google.android.gms.auth.api.identity.AuthorizationRequest.Prompt
import com.google.android.gms.auth.api.identity.AuthorizationResult
import com.google.android.gms.auth.api.identity.Identity
import com.google.android.gms.common.api.ApiException
import com.google.android.gms.common.api.Scope
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

/**
 * Transparent activity handling Google Identity Services AuthorizationClient interactive consent flows.
 */
class GoogleAuthActivity : ComponentActivity() {
    private val isFolderSelection: Boolean
        get() = intent.getBooleanExtra(EXTRA_PICK_DRIVE_FOLDER, false)

    private fun completeFailure(error: Throwable) {
        if (isFolderSelection) {
            GoogleOAuthManager.completeFolderPickIfPending(Result.failure(error))
        } else {
            GoogleOAuthManager.completeAuthIfPending(Result.failure(error))
        }
    }

    private val authLauncher = registerForActivityResult(
        ActivityResultContracts.StartIntentSenderForResult()
    ) { result ->
        if (result.resultCode == Activity.RESULT_OK && result.data != null) {
            handleAuthorizationIntentResult(result.data)
        } else {
            val ex = Exception("Google authorization consent was cancelled or denied (result code: ${result.resultCode})")
            Logger.w("GoogleAuthActivity: Authorization cancelled or returned non-OK: ${result.resultCode}")
            completeFailure(ex)
            finish()
        }
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)

        val requestedScopes = if (isFolderSelection) {
            listOf(Scope("https://www.googleapis.com/auth/drive.file"))
        } else {
            listOf(
                Scope("https://www.googleapis.com/auth/drive.file"),
                Scope("https://www.googleapis.com/auth/userinfo.email"),
                Scope("openid")
            )
        }

        val authRequestBuilder = AuthorizationRequest.builder().setRequestedScopes(requestedScopes)
        if (isFolderSelection) {
            authRequestBuilder
                .setOptOutIncludingGrantedScopes(true)
                .setPrompt(Prompt.CONSENT)
                .addResourceParameter(ResourceParameter.PICKER_OAUTH_TRIGGER, "true")
                .addResourceParameter(ResourceParameter.PICKER_ALLOW_FOLDER_SELECTION, "true")
        }
        val authRequest = authRequestBuilder.build()

        val authorizationClient = Identity.getAuthorizationClient(this)

        authorizationClient.authorize(authRequest)
            .addOnSuccessListener { authorizationResult ->
                if (authorizationResult.hasResolution()) {
                    val pendingIntent = authorizationResult.pendingIntent
                    if (pendingIntent != null) {
                        val intentSenderRequest = IntentSenderRequest.Builder(pendingIntent.intentSender).build()
                        authLauncher.launch(intentSenderRequest)
                    } else {
                        val ex = IllegalStateException("Authorization resolution required but pendingIntent is null")
                        Logger.e("GoogleAuthActivity: $ex")
                        completeFailure(ex)
                        finish()
                    }
                } else {
                    processAuthorizationResult(authorizationResult)
                }
            }
            .addOnFailureListener { e ->
                Logger.e("GoogleAuthActivity: AuthorizationClient.authorize failed: ${e.message}", e)
                completeFailure(e)
                finish()
            }
    }

    private fun handleAuthorizationIntentResult(data: android.content.Intent?) {
        try {
            val authorizationResult = Identity.getAuthorizationClient(this).getAuthorizationResultFromIntent(data)
            processAuthorizationResult(authorizationResult)
        } catch (e: ApiException) {
            Logger.e("GoogleAuthActivity: Authorization result API exception (status code ${e.statusCode}): ${e.message}", e)
            completeFailure(e)
            finish()
        } catch (e: Exception) {
            Logger.e("GoogleAuthActivity: Failed to process authorization result", e)
            completeFailure(e)
            finish()
        }
    }

    private fun processAuthorizationResult(authorizationResult: AuthorizationResult) {
        val accessToken = authorizationResult.accessToken
        if (accessToken.isNullOrBlank()) {
            val ex = IllegalStateException("Authorization succeeded but access token is blank")
            Logger.e("GoogleAuthActivity: $ex")
            completeFailure(ex)
            finish()
            return
        }

        Logger.i("GoogleAuthActivity: Successfully acquired OAuth access token via Identity Services")
        CoroutineScope(Dispatchers.IO).launch {
            val validation = GoogleOAuthManager.validateToken(accessToken, "", "")
            val tokenInfo = validation.getOrNull()
            val requiredScopes = setOf("https://www.googleapis.com/auth/drive.file")

            withContext(Dispatchers.Main) {
                if (tokenInfo?.isValid != true || !tokenInfo.scopes.containsAll(requiredScopes)) {
                    val missingScopeMessage = "Google Drive authorization is missing required permissions. Please authorize again and grant Drive file access."
                    completeFailure(IllegalStateException(missingScopeMessage))
                    finish()
                    return@withContext
                }
                if (isFolderSelection) {
                    val folderId = authorizationResult.tokenResponseParams
                        ?.getString("picked_file_ids")
                        ?.split(',')
                        ?.firstOrNull()
                        .orEmpty()
                    if (folderId.isBlank()) {
                        completeFailure(IllegalStateException("Google Drive did not return a selected folder. Please choose a folder and try again."))
                        finish()
                        return@withContext
                    }
                    GoogleOAuthManager.completeFolderPickFromActivity(accessToken, folderId)
                    finish()
                } else {
                    GoogleOAuthManager.completeAuth(
                        Result.success(
                            GoogleAuthSession(
                                accessToken = accessToken,
                                refreshToken = "",
                                email = tokenInfo.email ?: "",
                                expiresInSeconds = tokenInfo.expiresInSeconds ?: 3600L
                            )
                        )
                    )
                    finish()
                }
            }
        }
    }

    override fun onDestroy() {
        super.onDestroy()
        if (isFinishing) {
            completeFailure(Exception("Google authorization flow finished without completing authorization"))
        }
    }

    companion object {
        const val EXTRA_PICK_DRIVE_FOLDER = "pickGoogleDriveFolder"
    }
}
