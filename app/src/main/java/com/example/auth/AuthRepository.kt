package com.example.auth

import android.content.Context
import android.net.Uri
import android.util.Log
import androidx.credentials.CredentialManager
import com.example.data.local.AuthSessionEntity
import com.example.data.local.LocalAccountEntity
import com.example.data.local.WellnessDao
import com.example.data.repository.UserProfile
import com.example.data.repository.UserProfileRepository
import com.example.notifications.ScheduleNotificationChannels
import com.example.notifications.ScheduleNotificationScheduler
import com.google.firebase.Firebase
import com.google.firebase.auth.FirebaseAuth
import com.google.firebase.auth.EmailAuthProvider
import com.google.firebase.auth.FirebaseAuthException
import com.google.firebase.auth.FirebaseUser
import com.google.firebase.auth.auth
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.catch
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.flatMapLatest
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.tasks.await
import kotlinx.coroutines.withContext
import java.io.File
import java.security.MessageDigest
import java.util.Locale

private const val TAG = "AuthRepository"

enum class AuthMode {
    NONE,
    GOOGLE,
    EMAIL,
    LOCAL
}

data class ActiveAuthUser(
    val mode: AuthMode = AuthMode.NONE,
    val sessionKey: String = "",
    val username: String = "Pooria",
    val email: String? = null,
    val avatarModel: String? = null,
    val hasLocalPassword: Boolean = false,
    val googleUid: String? = null,
    val localAccountId: String? = null,
    val cloudMigrationPending: Boolean = false
) {
    val isAuthenticated: Boolean get() = mode != AuthMode.NONE && sessionKey.isNotBlank()
}

class AuthRepository(
    private val dao: WellnessDao,
    private val userProfileRepository: UserProfileRepository,
    private val firebaseAuth: FirebaseAuth = Firebase.auth
) {
    @OptIn(ExperimentalCoroutinesApi::class)
    fun observeActiveUser(): Flow<ActiveAuthUser> {
        val firebaseUserFlow = firebaseAuth.authStateFlow()
        val sessionFlow = dao.observeAuthSession()

        val firestoreProfileFlow: Flow<UserProfile?> = firebaseUserFlow.flatMapLatest { fbUser ->
            if (fbUser == null) {
                flowOf(null)
            } else {
                userProfileRepository.observeUserProfile(fbUser.uid)
                    .catch { error ->
                        if (error is CancellationException) throw error
                        Log.e(TAG, "Failed to load Firestore profile for uid=${fbUser.uid}", error)
                        emit(null)
                    }
            }
        }

        val localAccountFlow: Flow<LocalAccountEntity?> = combine(sessionFlow, firebaseUserFlow) { sess, fbUser ->
            Pair(sess, fbUser)
        }.flatMapLatest { (sess, fbUser) ->
            when {
                sess?.mode == "LOCAL" && !sess.activeLocalAccountId.isNullOrBlank() ->
                    dao.observeLocalAccountById(sess.activeLocalAccountId)
                fbUser != null ->
                    dao.observeLocalAccountByGoogleUid(fbUser.uid)
                else -> flowOf(null)
            }
        }

        return combine(firebaseUserFlow, sessionFlow, firestoreProfileFlow, localAccountFlow) { fbUser, sess, remoteProfile, localAcc ->
            when {
                // Local username & password session
                sess?.mode == "LOCAL" && localAcc != null -> {
                    ActiveAuthUser(
                        mode = AuthMode.LOCAL,
                        sessionKey = "local:${localAcc.id}",
                        username = localAcc.username,
                        email = null,
                        avatarModel = localAcc.avatarUri,
                        hasLocalPassword = true,
                        googleUid = localAcc.linkedGoogleUid,
                        localAccountId = localAcc.id,
                        cloudMigrationPending = localAcc.cloudMigrationPending
                    )
                }
                // Authenticated Firebase session
                fbUser != null && sess?.mode != "NONE" -> {
                    val resolvedName = sess?.googleUsernameOverride?.takeIf { it.isNotBlank() }
                        ?: remoteProfile?.username?.takeIf { it.isNotBlank() }
                        ?: fbUser.displayName?.takeIf { it.isNotBlank() }
                        ?: fbUser.email?.substringBefore("@")
                        ?: "Sketcher"
                    val resolvedAvatar = sess?.googleAvatarOverrideUri?.takeIf { it.isNotBlank() }
                        ?: remoteProfile?.photoUrl?.takeIf { it.isNotBlank() }
                        ?: fbUser.photoUrl?.toString()
                    ActiveAuthUser(
                        mode = if (fbUser.providerData.any { it.providerId == "google.com" }) {
                            AuthMode.GOOGLE
                        } else {
                            AuthMode.EMAIL
                        },
                        sessionKey = "google:${fbUser.uid}",
                        username = resolvedName,
                        email = fbUser.email,
                        avatarModel = resolvedAvatar,
                        hasLocalPassword = localAcc != null,
                        googleUid = fbUser.uid,
                        localAccountId = localAcc?.id,
                        cloudMigrationPending = localAcc?.cloudMigrationPending == true
                    )
                }
                else -> ActiveAuthUser(mode = AuthMode.NONE)
            }
        }
    }

    suspend fun onGoogleSignedIn(firebaseUser: FirebaseUser) {
        check(firebaseAuth.currentUser?.uid == firebaseUser.uid) {
            "Firebase auth user changed before the app session was saved."
        }
        val isGoogleUser = firebaseUser.providerData.any { it.providerId == "google.com" }
        val authProvider = if (isGoogleUser) "google" else "password"
        val sessionMode = if (isGoogleUser) "GOOGLE" else "EMAIL"
        Log.i(TAG, "Persisting Firebase $authProvider session for uid=${firebaseUser.uid}")
        val currentSession = dao.getAuthSessionOnce()
        val linkedLocal = dao.getLocalAccountByGoogleUid(firebaseUser.uid)
        val existingOverrideAvatar = if (currentSession?.activeGoogleUid == firebaseUser.uid) {
            currentSession.googleAvatarOverrideUri
        } else {
            linkedLocal?.avatarUri
        }
        val existingOverrideName = if (currentSession?.activeGoogleUid == firebaseUser.uid) {
            currentSession.googleUsernameOverride
        } else {
            linkedLocal?.username
        }
        dao.upsertAuthSession(
            AuthSessionEntity(
                id = 1,
                mode = sessionMode,
                activeLocalAccountId = linkedLocal?.id,
                activeGoogleUid = firebaseUser.uid,
                googleAvatarOverrideUri = existingOverrideAvatar,
                googleUsernameOverride = existingOverrideName.takeIf { isGoogleUser }
            )
        )
        Log.i(TAG, "Firebase auth session saved; ensuring profile at users/${firebaseUser.uid}")
        val profileResult = userProfileRepository.ensureFirebaseProfileSeeded(
            firebaseUser = firebaseUser,
            username = linkedLocal?.username,
            authProvider = authProvider
        )
        profileResult.exceptionOrNull()?.let { error ->
            Log.e(
                TAG,
                "Firebase authentication succeeded, but profile initialization failed for uid=${firebaseUser.uid}",
                error
            )
            throw error
        } ?: Log.i(TAG, "Firebase user profile is ready for uid=${firebaseUser.uid}")
    }

    private suspend fun persistEmailPasswordSession(
        firebaseUser: FirebaseUser,
        username: String,
        password: String,
        existingLocalAccount: LocalAccountEntity?,
        cloudMigrationPending: Boolean
    ): LocalAccountEntity {
        val trimmed = username.trim()
        val lower = trimmed.lowercase(Locale.ROOT)
        val storedAccount = existingLocalAccount
            ?.takeIf { it.linkedGoogleUid.isNullOrBlank() || it.linkedGoogleUid == firebaseUser.uid }
        val hash = if (storedAccount == null) PasswordHasher.hashPassword(password) else null
        val localAccount = if (storedAccount != null) {
            storedAccount.copy(
                linkedGoogleUid = firebaseUser.uid,
                cloudMigrationPending = cloudMigrationPending
            )
        } else {
            LocalAccountEntity(
                id = "email-${firebaseUser.uid}",
                username = trimmed,
                usernameLower = lower,
                passwordSaltBase64 = hash!!.saltBase64,
                passwordHashBase64 = hash.hashBase64,
                avatarUri = null,
                linkedGoogleUid = firebaseUser.uid,
                cloudMigrationPending = false,
                createdAtMillis = System.currentTimeMillis()
            )
        }
        dao.upsertLocalAccount(localAccount)
        dao.upsertAuthSession(
            AuthSessionEntity(
                id = 1,
                mode = "EMAIL",
                activeLocalAccountId = localAccount.id,
                activeGoogleUid = firebaseUser.uid,
                googleAvatarOverrideUri = localAccount.avatarUri,
                googleUsernameOverride = null
            )
        )
        userProfileRepository.ensureFirebaseProfileSeeded(
            firebaseUser = firebaseUser,
            username = trimmed,
            authProvider = "password"
        ).getOrThrow()
        return localAccount
    }

    private fun usernameAuthEmail(usernameLower: String): String {
        val projectId = firebaseAuth.app.options.projectId
            ?: throw IllegalStateException("Firebase project ID is missing from the app configuration.")
        val usernameHash = MessageDigest.getInstance("SHA-256")
            .digest(usernameLower.toByteArray(Charsets.UTF_8))
            .joinToString(separator = "") { byte -> "%02x".format(byte.toInt() and 0xff) }
        // RFC email local-parts are limited to 64 characters; keep 252 hash bits after the prefix.
        return "u${usernameHash.take(63)}@$projectId.firebaseapp.com"
    }

    private fun isInvalidCredential(error: Throwable): Boolean {
        val code = (error as? FirebaseAuthException)?.errorCode ?: return false
        return code in setOf(
            "ERROR_INVALID_CREDENTIAL",
            "ERROR_INVALID_LOGIN_CREDENTIALS",
            "ERROR_USER_NOT_FOUND",
            "ERROR_WRONG_PASSWORD"
        )
    }

    private fun isEmailAlreadyInUse(error: Throwable): Boolean =
        (error as? FirebaseAuthException)?.errorCode == "ERROR_EMAIL_ALREADY_IN_USE"

    private fun toUserFacingAuthError(error: Throwable): Exception {
        if (error is IllegalArgumentException) return error
        val errorDetails = generateSequence(error) { it.cause }
            .mapNotNull { it.message }
            .joinToString(" ")
        if (errorDetails.contains("403", ignoreCase = true) ||
            errorDetails.contains("verifyPassword", ignoreCase = true)
        ) {
            return IllegalStateException(
                "Firebase Authentication returned HTTP 403. Check that the password provider is enabled " +
                    "and the Firebase API key allows Identity Toolkit requests on this network.",
                error
            )
        }
        val message = when ((error as? FirebaseAuthException)?.errorCode) {
            "ERROR_EMAIL_ALREADY_IN_USE" ->
                "That username is already registered. Sign in with it or choose another username."
            "ERROR_CREDENTIAL_ALREADY_IN_USE" ->
                "That username is already linked to a different Firebase account."
            "ERROR_PROVIDER_ALREADY_LINKED" ->
                "A username/password sign-in is already linked to this account. Sign in with that method."
            "ERROR_REQUIRES_RECENT_LOGIN" ->
                "For security, sign out and sign in with Google again before changing password sign-in."
            "ERROR_INVALID_CREDENTIAL",
            "ERROR_INVALID_LOGIN_CREDENTIALS",
            "ERROR_USER_NOT_FOUND",
            "ERROR_WRONG_PASSWORD" ->
                "The username or password is incorrect."
            "ERROR_WEAK_PASSWORD" ->
                "Choose a stronger password with at least 6 characters."
            "ERROR_OPERATION_NOT_ALLOWED" ->
                "Username and password sign-in is disabled in Firebase Authentication."
            "ERROR_TOO_MANY_REQUESTS" ->
                "Too many attempts. Wait a little while before trying again."
            "ERROR_NETWORK_REQUEST_FAILED" ->
                "Could not reach Firebase. Check your internet connection and try again."
            else ->
                "Authentication could not be completed. Please try again."
        }
        return IllegalStateException(message, error)
    }

    suspend fun registerLocalAccount(
        username: String,
        password: String
    ): Result<LocalAccountEntity> =
        withContext(Dispatchers.IO) {
            val trimmed = username.trim()
            if (trimmed.length !in 3..30) {
                return@withContext Result.failure(IllegalArgumentException("Username must be 3–30 characters"))
            }
            if (password.length < 6) {
                return@withContext Result.failure(IllegalArgumentException("Password must be at least 6 characters"))
            }
            val lower = trimmed.lowercase(Locale.ROOT)
            val existingLocal = dao.getLocalAccountByUsername(lower)
                ?.takeIf { it.linkedGoogleUid.isNullOrBlank() }
            val migratingLocal = existingLocal?.takeIf {
                PasswordHasher.verifyPassword(password, it.passwordSaltBase64, it.passwordHashBase64)
            }
            if (existingLocal != null && migratingLocal == null) {
                return@withContext Result.failure(
                    IllegalArgumentException(
                        "This username already has an account on this device. Sign in with its original password or choose another username."
                    )
                )
            }
            try {
                val usernameEmail = usernameAuthEmail(lower)
                val firebaseUser = try {
                    firebaseAuth.createUserWithEmailAndPassword(usernameEmail, password).await().user
                        ?: throw IllegalStateException("Firebase did not return the newly created user.")
                } catch (createError: Exception) {
                    if (createError is CancellationException) throw createError
                    if (migratingLocal == null || !isEmailAlreadyInUse(createError)) throw createError
                    Log.i(TAG, "Resuming Firebase migration for verified legacy username account")
                    firebaseAuth.signInWithEmailAndPassword(usernameEmail, password).await().user
                        ?: throw IllegalStateException("Firebase did not return the migrated user.")
                }
                val account = persistEmailPasswordSession(
                    firebaseUser = firebaseUser,
                    username = trimmed,
                    password = password,
                    existingLocalAccount = migratingLocal,
                    cloudMigrationPending = migratingLocal != null
                )
                Log.i(TAG, "Firebase email/password account created (uid=${firebaseUser.uid})")
                Result.success(account)
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                Log.e(TAG, "Firebase email/password account creation failed", e)
                Result.failure(toUserFacingAuthError(e))
            }
        }

    suspend fun signInLocalAccount(
        username: String,
        password: String
    ): Result<LocalAccountEntity> =
        withContext(Dispatchers.IO) {
            val trimmedUsername = username.trim()
            if (trimmedUsername.length !in 3..30 || password.isEmpty()) {
                return@withContext Result.failure(IllegalArgumentException("Enter a valid username and password"))
            }
            val normalizedUsername = trimmedUsername.lowercase(Locale.ROOT)
            val localAccount = dao.getLocalAccountByUsername(normalizedUsername)
            val legacyLocalAccount = localAccount?.takeIf { it.linkedGoogleUid.isNullOrBlank() }
            val localPasswordMatches = legacyLocalAccount?.let {
                PasswordHasher.verifyPassword(password, it.passwordSaltBase64, it.passwordHashBase64)
            } == true

            try {
                val usernameEmail = usernameAuthEmail(normalizedUsername)
                val firebaseUser = try {
                    firebaseAuth.signInWithEmailAndPassword(usernameEmail, password).await().user
                        ?: throw IllegalStateException("Firebase did not return the signed-in user.")
                } catch (signInError: Exception) {
                    if (signInError is CancellationException) throw signInError
                    if (!localPasswordMatches || !isInvalidCredential(signInError)) {
                        throw signInError
                    }
                    Log.i(TAG, "Migrating verified legacy username account to Firebase Authentication")
                    try {
                        firebaseAuth.createUserWithEmailAndPassword(usernameEmail, password).await().user
                            ?: throw IllegalStateException("Firebase did not return the migrated user.")
                    } catch (createError: Exception) {
                        if (createError is CancellationException) throw createError
                        if (!isEmailAlreadyInUse(createError)) throw createError
                        firebaseAuth.signInWithEmailAndPassword(usernameEmail, password).await().user
                            ?: throw IllegalStateException("Firebase did not return the migrated user.")
                    }
                }

                val reusableLocalAccount = (dao.getLocalAccountByGoogleUid(firebaseUser.uid) ?: legacyLocalAccount)?.takeIf {
                    it.linkedGoogleUid.isNullOrBlank() || it.linkedGoogleUid == firebaseUser.uid
                }
                val canMigrateLocalData = reusableLocalAccount?.cloudMigrationPending == true ||
                    (localPasswordMatches && reusableLocalAccount?.linkedGoogleUid.isNullOrBlank())
                val usernameForAccount = reusableLocalAccount?.username ?: trimmedUsername
                val account = persistEmailPasswordSession(
                    firebaseUser = firebaseUser,
                    username = usernameForAccount,
                    password = password,
                    existingLocalAccount = reusableLocalAccount,
                    cloudMigrationPending = canMigrateLocalData
                )
                Log.i(TAG, "Firebase username/password sign-in succeeded (uid=${firebaseUser.uid})")
                Result.success(account)
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                Log.e(TAG, "Firebase username/password sign-in failed", e)
                Result.failure(toUserFacingAuthError(e))
            }
        }

    suspend fun updateProfilePhoto(context: Context, pickedUri: Uri): Result<String> =
        withContext(Dispatchers.IO) {
            val session = dao.getAuthSessionOnce()
            val fbUser = firebaseAuth.currentUser
            if (session?.mode != "LOCAL" && fbUser == null) {
                return@withContext Result.failure(IllegalStateException("Not signed in"))
            }

            val avatarDir = File(context.filesDir, "avatars").apply { mkdirs() }
            val destFile = File(avatarDir, "avatar_${System.currentTimeMillis()}.jpg")
            try {
                context.contentResolver.openInputStream(pickedUri)?.use { input ->
                    destFile.outputStream().use { output ->
                        input.copyTo(output)
                    }
                } ?: return@withContext Result.failure(IllegalStateException("Unable to read selected image"))
            } catch (e: Exception) {
                destFile.delete()
                return@withContext Result.failure(e)
            }

            val newFileUri = Uri.fromFile(destFile).toString()

            if (session?.mode == "LOCAL" && !session.activeLocalAccountId.isNullOrBlank()) {
                val acc = dao.getLocalAccountById(session.activeLocalAccountId)
                    ?: return@withContext Result.failure(IllegalStateException("Account not found"))
                deleteOldAvatarFile(acc.avatarUri)
                dao.upsertLocalAccount(acc.copy(avatarUri = newFileUri))
            } else if (fbUser != null) {
                deleteOldAvatarFile(session?.googleAvatarOverrideUri)
                val linkedLocal = dao.getLocalAccountByGoogleUid(fbUser.uid)
                if (linkedLocal != null) {
                    dao.upsertLocalAccount(linkedLocal.copy(avatarUri = newFileUri))
                }
                dao.upsertAuthSession(
                    AuthSessionEntity(
                        id = 1,
                        mode = if (fbUser.providerData.any { it.providerId == "google.com" }) "GOOGLE" else "EMAIL",
                        activeLocalAccountId = linkedLocal?.id,
                        activeGoogleUid = fbUser.uid,
                        googleAvatarOverrideUri = newFileUri,
                        googleUsernameOverride = session?.googleUsernameOverride
                    )
                )
            }
            Result.success(newFileUri)
        }

    @Suppress("DEPRECATION")
    suspend fun updateUsername(newUsername: String): Result<Unit> =
        withContext(Dispatchers.IO) {
            val trimmed = newUsername.trim()
            if (trimmed.length !in 3..30) {
                return@withContext Result.failure(IllegalArgumentException("Username must be 3–30 characters"))
            }
            val lower = trimmed.lowercase(Locale.ROOT)
            val session = dao.getAuthSessionOnce()
            val fbUser = firebaseAuth.currentUser

            if (session?.mode == "LOCAL" && !session.activeLocalAccountId.isNullOrBlank()) {
                val currentAcc = dao.getLocalAccountById(session.activeLocalAccountId)
                    ?: return@withContext Result.failure(IllegalStateException("Account not found"))
                val conflict = dao.getLocalAccountByUsername(lower)
                if (conflict != null && conflict.id != currentAcc.id) {
                    return@withContext Result.failure(IllegalArgumentException("Username \"$trimmed\" is already taken"))
                }
                dao.upsertLocalAccount(
                    currentAcc.copy(
                        username = trimmed,
                        usernameLower = lower
                    )
                )
                return@withContext Result.success(Unit)
            } else if (fbUser != null) {
                val isGoogleUser = fbUser.providerData.any { it.providerId == "google.com" }
                val hasPasswordProvider = fbUser.providerData.any { it.providerId == "password" }
                if (hasPasswordProvider) {
                    try {
                        fbUser.updateEmail(usernameAuthEmail(lower)).await()
                    } catch (e: CancellationException) {
                        throw e
                    } catch (e: Exception) {
                        Log.e(TAG, "Failed to update Firebase username identity", e)
                        return@withContext Result.failure(toUserFacingAuthError(e))
                    }
                }
                val linkedLocal = dao.getLocalAccountByGoogleUid(fbUser.uid)
                if (linkedLocal != null) {
                    dao.upsertLocalAccount(linkedLocal.copy(username = trimmed, usernameLower = lower))
                }
                val remoteResult = userProfileRepository.updateUsername(trimmed)
                dao.upsertAuthSession(
                    AuthSessionEntity(
                        id = 1,
                        mode = if (isGoogleUser) "GOOGLE" else "EMAIL",
                        activeLocalAccountId = linkedLocal?.id,
                        activeGoogleUid = fbUser.uid,
                        googleAvatarOverrideUri = session?.googleAvatarOverrideUri,
                        googleUsernameOverride = trimmed.takeIf { isGoogleUser }
                    )
                )
                return@withContext remoteResult
            }
            Result.failure(IllegalStateException("No active account"))
        }

    suspend fun changeOrSetPassword(
        currentPassword: String?,
        newPassword: String,
        fallbackUsername: String
    ): Result<Unit> = withContext(Dispatchers.IO) {
        if (newPassword.length < 6) {
            return@withContext Result.failure(IllegalArgumentException("New password must be at least 6 characters"))
        }
        val session = dao.getAuthSessionOnce()
        val fbUser = firebaseAuth.currentUser

        if (session?.mode == "LOCAL" && !session.activeLocalAccountId.isNullOrBlank()) {
            val acc = dao.getLocalAccountById(session.activeLocalAccountId)
                ?: return@withContext Result.failure(IllegalStateException("Account not found"))
            if (currentPassword.isNullOrEmpty() || !PasswordHasher.verifyPassword(
                    currentPassword,
                    acc.passwordSaltBase64,
                    acc.passwordHashBase64
                )
            ) {
                return@withContext Result.failure(IllegalArgumentException("Current password is incorrect"))
            }
            val hashed = PasswordHasher.hashPassword(newPassword)
            dao.upsertLocalAccount(
                acc.copy(
                    passwordSaltBase64 = hashed.saltBase64,
                    passwordHashBase64 = hashed.hashBase64
                )
            )
            return@withContext Result.success(Unit)
        } else if (fbUser != null) {
            val usesEmailPassword = fbUser.providerData.any { it.providerId == "password" }
            val isGoogleUser = fbUser.providerData.any { it.providerId == "google.com" }
            val existingLinked = dao.getLocalAccountByGoogleUid(fbUser.uid)
            val chosenUsername = existingLinked?.username ?: fallbackUsername.trim().let {
                if (it.length in 3..30) it else "User_${fbUser.uid.take(6)}"
            }
            if (chosenUsername.length !in 3..30) {
                return@withContext Result.failure(
                    IllegalArgumentException("Set a username between 3 and 30 characters before adding a password.")
                )
            }
            val usernameEmail = usernameAuthEmail(chosenUsername.lowercase(Locale.ROOT))

            if (usesEmailPassword) {
                val email = fbUser.email
                    ?: return@withContext Result.failure(IllegalStateException("Firebase account has no email address"))
                if (currentPassword.isNullOrBlank()) {
                    return@withContext Result.failure(IllegalArgumentException("Enter your current password"))
                }
                try {
                    fbUser.reauthenticate(EmailAuthProvider.getCredential(email, currentPassword)).await()
                    if (email != usernameEmail) {
                        fbUser.updateEmail(usernameEmail).await()
                    }
                    fbUser.updatePassword(newPassword).await()
                } catch (e: CancellationException) {
                    throw e
                } catch (e: Exception) {
                    Log.e(TAG, "Failed to update Firebase email/password credential", e)
                    return@withContext Result.failure(toUserFacingAuthError(e))
                }
            } else {
                if (existingLinked != null && !currentPassword.isNullOrEmpty() &&
                    !PasswordHasher.verifyPassword(
                        currentPassword,
                        existingLinked.passwordSaltBase64,
                        existingLinked.passwordHashBase64
                    )
                ) {
                    return@withContext Result.failure(IllegalArgumentException("Current password is incorrect"))
                }
                try {
                    fbUser.linkWithCredential(
                        EmailAuthProvider.getCredential(usernameEmail, newPassword)
                    ).await()
                } catch (e: CancellationException) {
                    throw e
                } catch (e: Exception) {
                    Log.e(TAG, "Failed to link username/password credentials to Firebase UID=${fbUser.uid}", e)
                    return@withContext Result.failure(toUserFacingAuthError(e))
                }
            }

            val hashed = PasswordHasher.hashPassword(newPassword)
            if (existingLinked != null) {
                dao.upsertLocalAccount(
                    existingLinked.copy(
                        passwordSaltBase64 = hashed.saltBase64,
                        passwordHashBase64 = hashed.hashBase64
                    )
                )
            } else {
                val linked = LocalAccountEntity(
                    id = "gl-${fbUser.uid}",
                    username = chosenUsername,
                    usernameLower = chosenUsername.lowercase(Locale.ROOT),
                    passwordSaltBase64 = hashed.saltBase64,
                    passwordHashBase64 = hashed.hashBase64,
                    avatarUri = session?.googleAvatarOverrideUri,
                    linkedGoogleUid = fbUser.uid,
                    createdAtMillis = System.currentTimeMillis()
                )
                dao.upsertLocalAccount(linked)
                dao.upsertAuthSession(
                    AuthSessionEntity(
                        id = 1,
                        mode = "GOOGLE",
                        activeLocalAccountId = linked.id,
                        activeGoogleUid = fbUser.uid,
                        googleAvatarOverrideUri = session?.googleAvatarOverrideUri,
                        googleUsernameOverride = chosenUsername.takeIf { isGoogleUser }
                    )
                )
            }
            return@withContext Result.success(Unit)
        }
        Result.failure(IllegalStateException("Not signed in"))
    }

    suspend fun signOut(credentialManager: CredentialManager, context: Context? = null) {
        withContext(NonCancellable) {
            context?.applicationContext?.let { appCtx ->
                runCatching { ScheduleNotificationScheduler.clearAllOnSignOut(appCtx) }
                runCatching { ScheduleNotificationChannels.cancelAllNotifications(appCtx) }
            }
            dao.upsertAuthSession(
                AuthSessionEntity(
                    id = 1,
                    mode = "NONE",
                    activeLocalAccountId = null,
                    activeGoogleUid = null,
                    googleAvatarOverrideUri = null,
                    googleUsernameOverride = null
                )
            )
            signOutGoogleCredentialState(credentialManager)
        }
    }

    private fun deleteOldAvatarFile(uriString: String?) {
        if (uriString.isNullOrBlank()) return
        try {
            val parsed = Uri.parse(uriString)
            if (parsed.scheme == "file" && parsed.path != null) {
                File(parsed.path!!).delete()
            }
        } catch (_: Exception) {
        }
    }
}
