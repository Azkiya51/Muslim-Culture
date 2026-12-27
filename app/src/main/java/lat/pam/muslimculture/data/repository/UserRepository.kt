package lat.pam.muslimculture.data.repository

import android.content.Context
import com.google.firebase.auth.FirebaseUser
import kotlinx.coroutines.channels.awaitClose
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.callbackFlow

class UserRepository(context: Context) {

    private val authRepository = FirebaseAuthRepository()
    private val identityRepository = ProfileIdentityRepository(context)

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

    fun deleteCurrentAccount(
        password: String,
        onResult: (Result<Unit>) -> Unit
    ) {
        authRepository.reauthenticateAndDeleteAccount(password, onResult)
    }

    val currentUser: FirebaseUser?
        get() = authRepository.currentUser
}
