package lat.pam.muslimculture.data.repository

import android.content.Context
import android.os.Handler
import android.os.Looper
import androidx.room.withTransaction
import com.google.firebase.auth.FirebaseUser
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.channels.awaitClose
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.callbackFlow
import kotlinx.coroutines.launch
import lat.pam.muslimculture.data.local.database.MuslimCultureDatabase
import lat.pam.muslimculture.data.local.preferences.PreferencesRepository
import lat.pam.muslimculture.data.worker.SyncScheduler

class UserRepository(context: Context) {

    private val appContext = context.applicationContext
    private val authRepository = FirebaseAuthRepository()
    private val identityRepository = ProfileIdentityRepository(context)
    private val preferencesRepository = PreferencesRepository(context)
    private val deletionRecoveryStore = AccountDeletionRecoveryStore(appContext)
    private val ioScope = CoroutineScope(Dispatchers.IO)
    private val mainHandler = Handler(Looper.getMainLooper())

    private val pendingCleanupPrefs = appContext.getSharedPreferences(
        "account_deletion_local_cleanup", Context.MODE_PRIVATE
    )

    /**
     * Mengamati perubahan sesi Firebase Authentication.
     */
    fun observeAuthState(): Flow<FirebaseUser?> = callbackFlow {
        val listener = authRepository.addAuthStateListener { user ->
            trySend(user)
        }

        awaitClose {
            authRepository.removeAuthStateListener(listener)
        }
    }

    /**
     * Mengambil profile ID aktif.
     *
     * Login  : Firebase UID.
     * Logout : UUID lokal yang persisten.
     */
    suspend fun resolveProfileId(
        firebaseUid: String?
    ): String {
        return identityRepository.resolveProfileId(firebaseUid)
    }

    fun register(
        email: String,
        password: String,
        onResult: (Result<FirebaseUser>) -> Unit
    ) {
        authRepository.register(email, password, onResult)
    }

    fun signIn(
        email: String,
        password: String,
        onResult: (Result<FirebaseUser>) -> Unit
    ) {
        authRepository.signIn(email, password, onResult)
    }

    fun signOut() {
        authRepository.signOut()
    }

    /**
     * Full account deletion sequence:
     * 1. Mark deletion in progress & cancel WorkManager sync for [uid].
     * 2. Re-authenticate user & invoke server-side Cloud Function `deleteAccount`.
     * 3. Wait for verified server success.
     * 4. Clean up Room check-ins/streaks and profile-scoped DataStore entries ONLY for [uid]
     *    (never touching guest `local-...` profiles or other UIDs).
     * 5. Sign out Firebase Auth so `ProfileIdentityRepository` restores guest identity.
     *    (Even if local Room cleanup fails after server success, sign out so the user
     *    is not stuck in a deleted session, and report the cleanup failure clearly.)
     */
    fun deleteCurrentAccount(
        password: String,
        onResult: (Result<Unit>) -> Unit
    ) {
        val uid = authRepository.currentUser?.uid
        if (uid.isNullOrBlank() || uid.startsWith("local-")) {
            onResult(Result.failure(Exception("Tidak ada akun Firebase aktif yang dapat dihapus.")))
            return
        }

        val priorRecoveryRecord = deletionRecoveryStore.getRecord(uid)
        val priorRecoveryState = priorRecoveryRecord?.state
        if (priorRecoveryState == AccountDeletionRecoveryState.CONFIRMED) {
            ioScope.launch { resumePendingAccountDeletion() }
            onResult(Result.failure(Exception("Penghapusan akun sudah dikonfirmasi dan sedang dipulihkan.")))
            return
        }

        val recoveryRecord = try {
            if (priorRecoveryState == AccountDeletionRecoveryState.IN_FLIGHT) {
                requireNotNull(priorRecoveryRecord)
            } else {
                deletionRecoveryStore.begin(uid)
            }
        } catch (e: Exception) {
            onResult(Result.failure(e))
            return
        }

        SyncScheduler.cancelSyncForAccount(appContext, uid)

        authRepository.reauthenticateAndDeleteAccount(
            password = password,
            requestId = recoveryRecord.requestId,
            recoveryToken = recoveryRecord.recoveryToken,
            signOutOnSuccess = false,
            onRequestDispatched = {
                deletionRecoveryStore.set(uid, recoveryRecord.copy(state = AccountDeletionRecoveryState.IN_FLIGHT))
            }
        ) { result ->
            if (result.isFailure) {
                if (
                    priorRecoveryState != AccountDeletionRecoveryState.IN_FLIGHT &&
                    shouldRestoreSyncOnDeletionFailure(result.exceptionOrNull())
                ) {
                    deletionRecoveryStore.clear(uid)
                    SyncScheduler.restoreSyncAfterAbortedDeletion(appContext, uid)
                }
                // On AMBIGUOUS / unknown failures, keep deletion guard active for safety.
                onResult(result)
                return@reauthenticateAndDeleteAccount
            }

            deletionRecoveryStore.set(uid, AccountDeletionRecoveryState.CONFIRMED)
            ioScope.launch {
                val cleanupError = try {
                    deleteLocalAccountData(uid)
                    deletionRecoveryStore.clear(uid)
                    null
                } catch (e: Exception) {
                    e
                } finally {
                    authRepository.signOut()
                }

                mainHandler.post {
                    if (cleanupError != null) {
                        onResult(
                            Result.failure(
                                Exception(
                                    "Akun server telah dihapus, tetapi pembersihan data lokal gagal: " +
                                        (cleanupError.localizedMessage ?: "terjadi kesalahan.")
                                )
                            )
                        )
                    } else {
                        onResult(Result.success(Unit))
                    }
                }
            }
        }
    }

    internal suspend fun deleteLocalAccountData(uid: String) {
        require(uid.isNotBlank() && !uid.startsWith("local-")) {
            "Tidak boleh menghapus data profil guest atau ID kosong."
        }
        pendingCleanupPrefs.edit().putBoolean(uid, true).commit()
        performLocalCleanup(uid)
        pendingCleanupPrefs.edit().remove(uid).commit()
    }

    private suspend fun performLocalCleanup(uid: String) {
        val database = MuslimCultureDatabase.getInstance(appContext)
        database.withTransaction {
            database.prayerCheckInDao().deleteByProfile(uid)
            database.streakStateDao().deleteByProfile(uid)
            // Keep reusable offline prayer-time cache; it has no check-in or cloud state.
        }
        preferencesRepository.deleteProfileData(uid)
    }

    suspend fun retryPendingLocalDeletionCleanup() {
        pendingCleanupPrefs.all.keys
            .filter { it.isNotBlank() && !it.startsWith("local-") }
            .forEach { uid ->
                performLocalCleanup(uid)
                pendingCleanupPrefs.edit().remove(uid).commit()
            }
    }

    suspend fun resumePendingAccountDeletion() {
        retryPendingLocalDeletionCleanup()
        deletionRecoveryStore.pending().forEach { (uid, state) ->
            when (state) {
                AccountDeletionRecoveryState.PREPARING -> {
                    deletionRecoveryStore.clear(uid)
                    SyncScheduler.clearDeletionInProgress(appContext, uid)
                    scheduleSyncForAuthenticatedAccount(uid)
                }
                AccountDeletionRecoveryState.CONFIRMED -> {
                    try {
                        deleteLocalAccountData(uid)
                        deletionRecoveryStore.clear(uid)
                    } finally {
                        if (authRepository.currentUser?.uid == uid) authRepository.signOut()
                    }
                }
                AccountDeletionRecoveryState.IN_FLIGHT -> {
                    val record = deletionRecoveryStore.getRecord(uid) ?: return@forEach
                    authRepository.verifyAccountDeletion(record.requestId, record.recoveryToken) { verification ->
                        if (verification.getOrNull() == true) {
                            finishConfirmedDeletion(uid)
                        } else if (authRepository.currentUser?.uid == uid) {
                            authRepository.retryAccountDeletion(uid, record.requestId, record.recoveryToken) { result ->
                                if (result.isSuccess) finishConfirmedDeletion(uid)
                            }
                        }
                        // Unknown, pending without a matching session, and network failures retain guard.
                    }
                }
            }
        }
    }

    private fun finishConfirmedDeletion(uid: String) {
        ioScope.launch {
            deletionRecoveryStore.set(uid, AccountDeletionRecoveryState.CONFIRMED)
            try {
                deleteLocalAccountData(uid)
                deletionRecoveryStore.clear(uid)
            } finally {
                if (authRepository.currentUser?.uid == uid) authRepository.signOut()
            }
        }
    }

    fun isDeletionInProgress(uid: String): Boolean =
        SyncScheduler.isDeletionInProgress(appContext, uid)

    fun scheduleSyncForAuthenticatedAccount(uid: String) {
        if (uid.isBlank() || authRepository.currentUser?.uid != uid) return
        SyncScheduler.enqueuePeriodicSyncForUid(appContext, uid)
        SyncScheduler.enqueueOneTimeSyncForUid(appContext, uid)
    }

    val currentUser: FirebaseUser?
        get() = authRepository.currentUser
}

internal fun shouldRestoreSyncOnDeletionFailure(failure: Throwable?): Boolean =
    failure is AccountDeletionException &&
        failure.stage == AccountDeletionFailureStage.PRE_LOCK_FAILURE
