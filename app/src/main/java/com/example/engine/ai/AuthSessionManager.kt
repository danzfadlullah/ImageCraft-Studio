package com.example.engine.ai

import android.app.Activity
import android.content.Context
import android.util.Log
import androidx.credentials.ClearCredentialStateRequest
import androidx.credentials.CredentialManager
import androidx.credentials.CustomCredential
import androidx.credentials.GetCredentialRequest
import androidx.credentials.exceptions.GetCredentialCancellationException
import com.example.R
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

class AuthSessionManager(
    private val appContext: Context,
    private val preferencesStore: PreferencesStore
) {
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)
    private val credentialManager by lazy { CredentialManager.create(appContext) }

    private val authUserFlow = callbackFlow {
        val auth = Firebase.auth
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
        val uid = Firebase.auth.currentUser?.uid.orEmpty()
        if (uid.isBlank()) return ""
        return preferencesStore.observePersonalGeminiKey(uid).first()
    }

    fun attemptSilentSignIn() {
        if (Firebase.auth.currentUser != null) return
        val clientId = runCatching { appContext.getString(R.string.default_web_client_id) }.getOrNull()
            ?: return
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
                    Firebase.auth.signInWithCredential(GoogleAuthProvider.getCredential(token, null)).await()
                }
            } catch (_: Exception) {
                // Silent auto sign-in stays optional and non-blocking
            }
        }
    }

    suspend fun signInInteractive(activity: Activity): Result<GoogleAccountSession> {
        val clientId = try {
            activity.getString(R.string.default_web_client_id)
        } catch (_: Exception) {
            return Result.failure(IllegalStateException("Google Sign-In configuration missing: default_web_client_id"))
        }

        val signInOption = GetSignInWithGoogleOption.Builder(serverClientId = clientId).build()
        val request = GetCredentialRequest.Builder()
            .addCredentialOption(signInOption)
            .build()

        return try {
            val result = credentialManager.getCredential(activity, request)
            val cred = result.credential
            if (cred is CustomCredential && cred.type == TYPE_GOOGLE_ID_TOKEN_CREDENTIAL) {
                val token = GoogleIdTokenCredential.createFrom(cred.data).idToken
                val authResult = Firebase.auth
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
            Log.e("Auth", "Google Sign-In failed", e)
            Result.failure(e)
        }
    }

    suspend fun signOut() {
        withContext(NonCancellable) {
            try {
                credentialManager.clearCredentialState(ClearCredentialStateRequest())
            } catch (e: Exception) {
                Log.w("Auth", "Failed to clear credential state: ${e.message}")
            } finally {
                Firebase.auth.signOut()
            }
        }
    }

    suspend fun savePersonalApiKey(apiKey: String) {
        val uid = Firebase.auth.currentUser?.uid ?: return
        preferencesStore.savePersonalGeminiKey(uid, apiKey)
    }

    suspend fun selectCloudPath(path: CloudGeminiPath) {
        val uid = Firebase.auth.currentUser?.uid ?: return
        preferencesStore.saveCloudGeminiPath(uid, path)
    }
}
