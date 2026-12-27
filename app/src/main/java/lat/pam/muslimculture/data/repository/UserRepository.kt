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
import lat.pam.muslimculture.data.worker.SyncScheduler

class UserRepository(context: Context) {

    private val appContext = context.applicationContext
    private val authRepository = FirebaseAuthRepository()
    private val identityRepository = ProfileIdentityRepository(context)
    private val ioScope = CoroutineScope(Dispatchers.IO)
    private val mainHandler = Handler(Looper.getMainLooper())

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
     * 4. Atomically clean up Room check-in and streak rows ONLY for [uid]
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

        SyncScheduler.cancelSyncForAccount(appContext, uid)

        authRepository.reauthenticateAndDeleteAccount(
            password = password,
            signOutOnSuccess = false
        ) { result ->
            if (result.isFailure) {
                if (shouldRestoreSyncOnDeletionFailure(result.exceptionOrNull())) {
                    SyncScheduler.restoreSyncAfterAbortedDeletion(appContext, uid)
                }
                // On AMBIGUOUS / unknown failures, keep deletion guard active for safety.
                onResult(result)
                return@reauthenticateAndDeleteAccount
            }

            ioScope.launch {
                val cleanupError = try {
                    deleteLocalAccountData(uid)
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
        val database = MuslimCultureDatabase.getInstance(appContext)
        database.withTransaction {
            database.prayerCheckInDao().deleteByProfile(uid)
            database.streakStateDao().deleteByProfile(uid)
        }
    }

    fun isDeletionInProgress(uid: String): Boolean =
        SyncScheduler.isDeletionInProgress(appContext, uid)

    val currentUser: FirebaseUser?
        get() = authRepository.currentUser
}

internal fun shouldRestoreSyncOnDeletionFailure(failure: Throwable?): Boolean =
    failure is AccountDeletionException &&
        failure.stage == AccountDeletionFailureStage.PRE_LOCK_FAILURE
