package com.example.auth

import android.app.Activity
import android.content.Context
import android.content.ContextWrapper
import android.util.Log
import androidx.credentials.ClearCredentialStateRequest
import androidx.credentials.CredentialManager
import androidx.credentials.CustomCredential
import androidx.credentials.GetCredentialRequest
import androidx.credentials.exceptions.GetCredentialCancellationException
import androidx.credentials.exceptions.NoCredentialException
import com.example.R
import com.google.android.libraries.identity.googleid.GetGoogleIdOption
import com.google.android.libraries.identity.googleid.GetSignInWithGoogleOption
import com.google.android.libraries.identity.googleid.GoogleIdTokenCredential
import com.google.android.libraries.identity.googleid.GoogleIdTokenCredential.Companion.TYPE_GOOGLE_ID_TOKEN_CREDENTIAL
import com.google.firebase.Firebase
import com.google.firebase.auth.FirebaseAuth
import com.google.firebase.auth.FirebaseUser
import com.google.firebase.auth.GoogleAuthProvider
import com.google.firebase.auth.auth
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.channels.awaitClose
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.callbackFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.tasks.await
import kotlinx.coroutines.withContext

private const val TAG = "Auth"

internal tailrec fun Context?.findActivity(): Activity? = when (this) {
    is Activity -> this
    is ContextWrapper -> baseContext.findActivity()
    else -> null
}

internal fun FirebaseAuth.authStateFlow(): Flow<FirebaseUser?> = callbackFlow {
    val listener = FirebaseAuth.AuthStateListener { auth ->
        trySend(auth.currentUser)
    }
    addAuthStateListener(listener)
    awaitClose { removeAuthStateListener(listener) }
}

fun attemptAutoSignIn(
    context: Context,
    credentialManager: CredentialManager,
    onAuthSuccess: (FirebaseUser) -> Unit,
    onUnauthenticated: () -> Unit,
    scope: CoroutineScope
) {
    val existing = Firebase.auth.currentUser
    if (existing != null) {
        Log.i(TAG, "Auto sign-in skipped; Firebase user already exists (uid=${existing.uid})")
        onAuthSuccess(existing)
        return
    }
    val activity = context.findActivity() ?: run {
        Log.w(TAG, "Auto sign-in unavailable: no Activity context")
        onUnauthenticated()
        return
    }
    val clientId = try {
        context.getString(R.string.default_web_client_id)
    } catch (e: Exception) {
        Log.e(TAG, "Auto sign-in configuration failed: default_web_client_id is unavailable", e)
        onUnauthenticated()
        return
    }
    if (clientId.isBlank()) {
        Log.e(TAG, "Auto sign-in configuration failed: default_web_client_id is blank")
        onUnauthenticated()
        return
    }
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
            Log.i(TAG, "Starting Google auto sign-in credential request")
            val cred = credentialManager.getCredential(activity, request).credential
            if (cred is CustomCredential && cred.type == TYPE_GOOGLE_ID_TOKEN_CREDENTIAL) {
                Log.i(TAG, "Google auto sign-in credential received")
                val token = GoogleIdTokenCredential.createFrom(cred.data).idToken
                check(token.isNotBlank()) { "Google returned an empty ID token" }
                Log.i(TAG, "Exchanging Google ID token with Firebase Authentication")
                val result = Firebase.auth.signInWithCredential(
                    GoogleAuthProvider.getCredential(token, null)
                ).await()
                val user = result.user
                if (user != null) {
                    Log.i(TAG, "Firebase auto sign-in succeeded (uid=${user.uid})")
                    onAuthSuccess(user)
                } else {
                    Log.e(TAG, "Firebase auto sign-in completed without returning a user")
                    onUnauthenticated()
                }
            } else {
                Log.e(TAG, "Google auto sign-in returned an unexpected credential type: ${cred.type}")
                onUnauthenticated()
            }
        } catch (e: NoCredentialException) {
            Log.i(TAG, "No authorized Google credentials available for auto sign-in; awaiting manual sign-in")
            onUnauthenticated()
        } catch (e: GetCredentialCancellationException) {
            Log.w(TAG, "Google auto sign-in dismissed: ${e.message}")
            onUnauthenticated()
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            Log.w(TAG, "Google auto sign-in unavailable (${e.javaClass.simpleName}): ${e.message}")
            onUnauthenticated()
        }
    }
}

fun onGoogleSignInClicked(
    context: Context,
    credentialManager: CredentialManager,
    onAuthSuccess: (FirebaseUser) -> Unit,
    onAuthError: (String) -> Unit,
    scope: CoroutineScope,
    onAuthCancelled: () -> Unit = {}
) {
    Log.i(TAG, "Google sign-in button tapped")
    val activity = context.findActivity() ?: run {
        Log.e(TAG, "Google sign-in could not start: no Activity context")
        onAuthError("Unable to launch Google Sign-In without an Activity context")
        return
    }
    val clientId = try {
        context.getString(R.string.default_web_client_id)
    } catch (e: Exception) {
        Log.e(TAG, "Google sign-in configuration failed: default_web_client_id is unavailable", e)
        onAuthError("Google Sign-In configuration missing: default_web_client_id not found")
        return
    }
    if (clientId.isBlank()) {
        Log.e(TAG, "Google sign-in configuration failed: default_web_client_id is blank")
        onAuthError("Google Sign-In configuration is invalid: default_web_client_id is blank")
        return
    }
    val signInOption = GetSignInWithGoogleOption.Builder(serverClientId = clientId).build()
    val request = GetCredentialRequest.Builder()
        .addCredentialOption(signInOption)
        .build()

    scope.launch {
        var stage = "requesting a Google credential"
        try {
            Log.i(TAG, "Requesting Google credential from Credential Manager")
            val cred = credentialManager.getCredential(activity, request).credential
            if (cred is CustomCredential && cred.type == TYPE_GOOGLE_ID_TOKEN_CREDENTIAL) {
                Log.i(TAG, "Google credential selected and returned by Credential Manager")
                stage = "reading the Google ID token"
                val token = GoogleIdTokenCredential.createFrom(cred.data).idToken
                check(token.isNotBlank()) { "Google returned an empty ID token" }
                Log.i(TAG, "Google ID token retrieved; starting Firebase credential exchange")
                stage = "authenticating with Firebase"
                val result = Firebase.auth.signInWithCredential(
                    GoogleAuthProvider.getCredential(token, null)
                ).await()
                val user = result.user
                if (user != null) {
                    Log.i(TAG, "Firebase Google authentication succeeded (uid=${user.uid})")
                    onAuthSuccess(user)
                } else {
                    Log.e(TAG, "Firebase credential exchange completed without returning a user")
                    onAuthError("Google sign-in reached Firebase, but Firebase returned no user.")
                }
            } else {
                Log.e(TAG, "Credential Manager returned an unexpected credential type: ${cred.type}")
                onAuthError("Google sign-in returned an unexpected credential. Please try again.")
            }
        } catch (e: GetCredentialCancellationException) {
            Log.w(TAG, "Google Sign-In flow cancelled or dismissed: ${e.message}", e)
            onAuthCancelled()
        } catch (e: NoCredentialException) {
            Log.w(TAG, "No Google credentials available during interactive sign-in: ${e.message}")
            onAuthError(
                "No Google account is signed in on this device. Add a Google account in Settings or sign in with Username & Password."
            )
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            Log.e(TAG, "Google sign-in failed while $stage", e)
            val detail = e.localizedMessage?.takeIf { it.isNotBlank() }
                ?: e.javaClass.simpleName
            onAuthError(
                "Google sign-in failed while $stage. Check your internet connection and try again. ($detail)"
            )
        }
    }
}

suspend fun signOutGoogleCredentialState(credentialManager: CredentialManager) {
    withContext(NonCancellable) {
        try {
            credentialManager.clearCredentialState(ClearCredentialStateRequest())
        } catch (e: Exception) {
            Log.w(TAG, "Failed to clear credential state: ${e.message}")
        } finally {
            Firebase.auth.signOut()
        }
    }
}
