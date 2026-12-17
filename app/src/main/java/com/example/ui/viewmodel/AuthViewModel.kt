package com.example.ui.viewmodel

import android.content.Context
import android.net.Uri
import android.util.Log
import androidx.credentials.CredentialManager
import androidx.lifecycle.ViewModel
import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.viewModelScope
import com.example.auth.ActiveAuthUser
import com.example.auth.AuthRepository
import com.google.firebase.auth.FirebaseUser
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.launch

private const val TAG = "AuthViewModel"

data class AuthUiFeedback(
    val isBusy: Boolean = false,
    val errorMessage: String? = null,
    val statusMessage: String? = null
)

class AuthViewModel(
    private val authRepository: AuthRepository
) : ViewModel() {

    val activeUser: StateFlow<ActiveAuthUser?> = authRepository.observeActiveUser()
        .stateIn(
            scope = viewModelScope,
            started = SharingStarted.WhileSubscribed(5000),
            initialValue = null
        )

    private val _feedback = MutableStateFlow(AuthUiFeedback())
    val feedback: StateFlow<AuthUiFeedback> = _feedback.asStateFlow()

    var hasAttemptedAutoSignIn: Boolean = false
        private set

    fun markAutoSignInAttempted() {
        hasAttemptedAutoSignIn = true
    }

    fun clearFeedback() {
        _feedback.value = AuthUiFeedback()
    }

    fun reportError(message: String) {
        _feedback.value = AuthUiFeedback(isBusy = false, errorMessage = message)
    }

    fun onGoogleSignedIn(firebaseUser: FirebaseUser) {
        viewModelScope.launch {
            _feedback.value = AuthUiFeedback(isBusy = true)
            try {
                Log.i(TAG, "Completing app sign-in for Firebase uid=${firebaseUser.uid}")
                authRepository.onGoogleSignedIn(firebaseUser)
                _feedback.value = AuthUiFeedback(isBusy = false)
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                Log.e(TAG, "Failed to persist Google sign-in state", e)
                _feedback.value = AuthUiFeedback(
                    isBusy = false,
                    errorMessage = e.localizedMessage
                        ?: "Google authentication succeeded, but the app could not finish loading your profile."
                )
            }
        }
    }

    fun signInLocal(username: String, password: String) {
        viewModelScope.launch {
            _feedback.value = AuthUiFeedback(isBusy = true)
            val result = authRepository.signInLocalAccount(username, password)
            _feedback.value = result.fold(
                onSuccess = { AuthUiFeedback(isBusy = false) },
                onFailure = { err -> AuthUiFeedback(isBusy = false, errorMessage = err.message ?: "Sign in failed") }
            )
        }
    }

    fun registerLocal(username: String, password: String, confirmPassword: String) {
        if (password != confirmPassword) {
            _feedback.value = AuthUiFeedback(errorMessage = "Passwords do not match")
            return
        }
        viewModelScope.launch {
            _feedback.value = AuthUiFeedback(isBusy = true)
            val result = authRepository.registerLocalAccount(username, password)
            _feedback.value = result.fold(
                onSuccess = { AuthUiFeedback(isBusy = false) },
                onFailure = { err -> AuthUiFeedback(isBusy = false, errorMessage = err.message ?: "Registration failed") }
            )
        }
    }

    fun updateProfilePhoto(context: Context, uri: Uri) {
        viewModelScope.launch {
            _feedback.value = AuthUiFeedback(isBusy = true)
            val result = authRepository.updateProfilePhoto(context, uri)
            _feedback.value = result.fold(
                onSuccess = { AuthUiFeedback(statusMessage = "Profile photo updated") },
                onFailure = { err -> AuthUiFeedback(errorMessage = err.message ?: "Failed to update photo") }
            )
        }
    }

    fun updateUsername(newUsername: String) {
        viewModelScope.launch {
            _feedback.value = AuthUiFeedback(isBusy = true)
            val result = authRepository.updateUsername(newUsername)
            _feedback.value = result.fold(
                onSuccess = { AuthUiFeedback(statusMessage = "Username updated") },
                onFailure = { err -> AuthUiFeedback(errorMessage = err.message ?: "Failed to update username") }
            )
        }
    }

    fun changeOrSetPassword(
        currentPassword: String?,
        newPassword: String,
        confirmNewPassword: String,
        fallbackUsername: String
    ) {
        if (newPassword != confirmNewPassword) {
            _feedback.value = AuthUiFeedback(errorMessage = "New passwords do not match")
            return
        }
        viewModelScope.launch {
            _feedback.value = AuthUiFeedback(isBusy = true)
            val result = authRepository.changeOrSetPassword(
                currentPassword = currentPassword,
                newPassword = newPassword,
                fallbackUsername = fallbackUsername
            )
            _feedback.value = result.fold(
                onSuccess = { AuthUiFeedback(statusMessage = "Password saved successfully") },
                onFailure = { err -> AuthUiFeedback(errorMessage = err.message ?: "Failed to update password") }
            )
        }
    }

    fun signOut(credentialManager: CredentialManager, context: Context? = null) {
        viewModelScope.launch {
            _feedback.value = AuthUiFeedback(isBusy = true)
            authRepository.signOut(credentialManager, context)
            _feedback.value = AuthUiFeedback(isBusy = false)
        }
    }

    companion object {
        fun factory(authRepository: AuthRepository): ViewModelProvider.Factory =
            object : ViewModelProvider.Factory {
                @Suppress("UNCHECKED_CAST")
                override fun <T : ViewModel> create(modelClass: Class<T>): T {
                    return AuthViewModel(authRepository) as T
                }
            }
    }
}
