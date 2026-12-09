package com.example.engine.ai

import android.app.Activity
import android.content.Context
import android.util.Log
import androidx.credentials.ClearCredentialStateRequest
import androidx.credentials.Credential
import androidx.credentials.CredentialManager
import androidx.credentials.CustomCredential
import androidx.credentials.GetCredentialRequest
import androidx.credentials.exceptions.GetCredentialCancellationException
import com.example.data.local.PreferencesStore
import com.example.model.CloudGeminiPath
import com.example.model.GoogleAccountSession
import com.google.android.libraries.identity.googleid.GetGoogleIdOption
import com.google.android.libraries.identity.googleid.GetSignInWithGoogleOption
import com.google.android.libraries.identity.googleid.GoogleIdTokenCredential
import com.google.android.libraries.identity.googleid.GoogleIdTokenCredential.Companion.TYPE_GOOGLE_ID_TOKEN_CREDENTIAL
import com.google.firebase.Firebase
import com.google.firebase.auth.FirebaseAuth
import com.google.firebase.auth.GoogleAuthProvider
import com.google.firebase.auth.auth
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.channels.awaitClose
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.callbackFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.flatMapLatest
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import kotlinx.coroutines.tasks.await
import kotlinx.coroutines.withContext

// UI maps this sentinel to a localized string; never show it raw.
const val FIREBASE_NOT_CONFIGURED = "FIREBASE_NOT_CONFIGURED"

class FirebaseNotConfiguredException : IllegalStateException(FIREBASE_NOT_CONFIGURED)

// GMS status 16 ("Account reauth failed") — most often the signing key's
// SHA-1 is not registered in the Firebase project. Mapped to a localized,
// actionable message in the UI.
const val AUTH_REAUTH_FAILED = "AUTH_REAUTH_FAILED"

class AuthReauthFailedException : IllegalStateException(AUTH_REAUTH_FAILED)

// Credential Manager found no usable Google account on the device
// ("No credentials available") — usually no Google account exists at
// system level yet, or Play Services needs an update/cache clear.
const val AUTH_NO_CREDENTIALS = "AUTH_NO_CREDENTIALS"

class AuthNoCredentialsException : IllegalStateException(AUTH_NO_CREDENTIALS)

private fun Throwable.isNoCredentialsFailure(): Boolean {
    var t: Throwable? = this
    while (t != null) {
        if (t.message?.contains("No credentials available", ignoreCase = true) == true) return true
        t = t.cause
    }
    return false
}

private fun Throwable.isAccountReauthFailure(): Boolean {
    var t: Throwable? = this
    while (t != null) {
        if (t is com.google.android.gms.common.api.ApiException && t.statusCode == 16) return true
        if (t.message?.contains("Account reauth failed", ignoreCase = true) == true) return true
        if (t.message?.contains("[16]") == true) return true
        t = t.cause
    }
    return false
}

class AuthSessionManager(
    private val appContext: Context,
    private val preferencesStore: PreferencesStore
) {
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)
    private val credentialManager by lazy { CredentialManager.create(appContext) }

    // Firebase is optional: a clean checkout has no google-services.json, so
    // FirebaseApp is uninitialized and R.string.default_web_client_id does not
    // exist. Resolve both at runtime (same pattern as AppCheckHelper) and let
    // every feature degrade to signed-out instead of crashing or not compiling.
    private val firebaseAuthOrNull: FirebaseAuth?
        get() = runCatching { Firebase.auth }.getOrNull()

    private fun webClientIdOrNull(context: Context): String? {
        val resId = context.resources.getIdentifier("default_web_client_id", "string", context.packageName)
        if (resId == 0) return null
        return runCatching { context.getString(resId) }.getOrNull()?.takeIf { it.isNotBlank() }
    }

    private val authUserFlow = callbackFlow {
        val auth = firebaseAuthOrNull
        if (auth == null) {
            trySend(null)
            awaitClose { }
            return@callbackFlow
        }
        trySend(auth.currentUser)
        val listener = FirebaseAuth.AuthStateListener { fa ->
            trySend(fa.currentUser)
        }
        auth.addAuthStateListener(listener)
        awaitClose { auth.removeAuthStateListener(listener) }
    }

    @OptIn(ExperimentalCoroutinesApi::class)
    val sessionFlow: StateFlow<GoogleAccountSession> = authUserFlow
        .flatMapLatest { user ->
            if (user == null) {
                flowOf(GoogleAccountSession(isSignedIn = false))
            } else {
                combine(
                    preferencesStore.observePersonalGeminiKey(user.uid),
                    preferencesStore.observeCloudGeminiPath(user.uid)
                ) { apiKey, path ->
                    val effectivePath = if (path == CloudGeminiPath.PERSONAL_API_KEY && apiKey.isBlank()) {
                        CloudGeminiPath.FIREBASE_AI_LOGIC
                    } else {
                        path
                    }
                    GoogleAccountSession(
                        isSignedIn = true,
                        uid = user.uid,
                        displayName = user.displayName.orEmpty().ifBlank {
                            user.email?.substringBefore("@").orEmpty()
                        },
                        email = user.email.orEmpty(),
                        photoUrl = user.photoUrl?.toString(),
                        selectedPath = effectivePath,
                        hasPersonalApiKey = apiKey.isNotBlank()
                    )
                }
            }
        }
        .stateIn(scope, SharingStarted.Eagerly, GoogleAccountSession(isSignedIn = false))

    @OptIn(ExperimentalCoroutinesApi::class)
    fun observePersonalApiKeyFlow(): Flow<String> {
        return authUserFlow.flatMapLatest { user ->
            val uid = user?.uid.orEmpty()
            if (uid.isBlank()) flowOf("") else preferencesStore.observePersonalGeminiKey(uid)
        }
    }

    suspend fun getActivePersonalApiKey(): String {
        val uid = firebaseAuthOrNull?.currentUser?.uid.orEmpty()
        if (uid.isBlank()) return ""
        return preferencesStore.observePersonalGeminiKey(uid).first()
    }

    fun attemptSilentSignIn() {
        val auth = firebaseAuthOrNull ?: return
        if (auth.currentUser != null) return
        val clientId = webClientIdOrNull(appContext) ?: return
        val googleIdOption = GetGoogleIdOption.Builder()
            .setFilterByAuthorizedAccounts(true)
            .setServerClientId(clientId)
            .setAutoSelectEnabled(true)
            .build()
        val request = GetCredentialRequest.Builder()
            .addCredentialOption(googleIdOption)
            .build()

        scope.launch {
            try {
                val cred = credentialManager.getCredential(appContext, request).credential
                if (cred is CustomCredential && cred.type == TYPE_GOOGLE_ID_TOKEN_CREDENTIAL) {
                    val token = GoogleIdTokenCredential.createFrom(cred.data).idToken
                    auth.signInWithCredential(GoogleAuthProvider.getCredential(token, null)).await()
                }
            } catch (_: Exception) {
                // Silent auto sign-in stays optional and non-blocking
            }
        }
    }

    // One-tap sign-in can fail with GMS status 16 ("Account reauth failed")
    // when the previously authorized account needs re-authentication.
    // Retry once through the full account picker, which can re-authenticate.
    private suspend fun fetchGoogleCredential(activity: Activity, clientId: String): Credential {
        val oneTapOption = GetSignInWithGoogleOption.Builder(serverClientId = clientId).build()
        val oneTapRequest = GetCredentialRequest.Builder()
            .addCredentialOption(oneTapOption)
            .build()
        try {
            return credentialManager.getCredential(activity, oneTapRequest).credential
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            if (!e.isAccountReauthFailure()) throw e
            Log.w("Auth", "One-tap reauth failed; retrying via account picker: ${e.message}")
        }
        val pickerOption = GetGoogleIdOption.Builder()
            .setFilterByAuthorizedAccounts(false)
            .setServerClientId(clientId)
            .setAutoSelectEnabled(false)
            .build()
        val pickerRequest = GetCredentialRequest.Builder()
            .addCredentialOption(pickerOption)
            .build()
        return credentialManager.getCredential(activity, pickerRequest).credential
    }

    suspend fun signInInteractive(activity: Activity): Result<GoogleAccountSession> {
        val auth = firebaseAuthOrNull
            ?: return Result.failure(FirebaseNotConfiguredException())
        val clientId = webClientIdOrNull(activity)
            ?: return Result.failure(FirebaseNotConfiguredException())

        return try {
            val cred = fetchGoogleCredential(activity, clientId)
            if (cred is CustomCredential && cred.type == TYPE_GOOGLE_ID_TOKEN_CREDENTIAL) {
                val token = GoogleIdTokenCredential.createFrom(cred.data).idToken
                val authResult = auth
                    .signInWithCredential(GoogleAuthProvider.getCredential(token, null))
                    .await()
                val user = authResult.user
                    ?: return Result.failure(IllegalStateException("Google authentication succeeded without a user."))
                Result.success(
                    GoogleAccountSession(
                        isSignedIn = true,
                        uid = user.uid,
                        displayName = user.displayName.orEmpty(),
                        email = user.email.orEmpty(),
                        photoUrl = user.photoUrl?.toString()
                    )
                )
            } else {
                Result.failure(IllegalStateException("Unexpected credential type"))
            }
        } catch (e: GetCredentialCancellationException) {
            Log.w("Auth", "Google Sign-In cancelled or dismissed: ${e.message}", e)
            Result.failure(e)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            if (e.isAccountReauthFailure()) {
                Log.w("Auth", "Google Sign-In reauth failed (check SHA-1 registration): ${e.message}")
                Result.failure(AuthReauthFailedException())
            } else if (e.isNoCredentialsFailure()) {
                Log.w("Auth", "Google Sign-In: no credentials available on device: ${e.message}")
                Result.failure(AuthNoCredentialsException())
            } else {
                Log.e("Auth", "Google Sign-In failed", e)
                Result.failure(e)
            }
        }
    }

    suspend fun signOut() {
        withContext(NonCancellable) {
            try {
                credentialManager.clearCredentialState(ClearCredentialStateRequest())
            } catch (e: Exception) {
                Log.w("Auth", "Failed to clear credential state: ${e.message}")
            } finally {
                runCatching { firebaseAuthOrNull?.signOut() }
            }
        }
    }

    suspend fun savePersonalApiKey(apiKey: String) {
        val uid = firebaseAuthOrNull?.currentUser?.uid ?: return
        preferencesStore.savePersonalGeminiKey(uid, apiKey)
    }

    suspend fun selectCloudPath(path: CloudGeminiPath) {
        val uid = firebaseAuthOrNull?.currentUser?.uid ?: return
        preferencesStore.saveCloudGeminiPath(uid, path)
    }
}
