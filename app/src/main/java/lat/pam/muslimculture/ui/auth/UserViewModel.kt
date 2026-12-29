
package lat.pam.muslimculture.ui.auth

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.google.firebase.auth.FirebaseUser
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import lat.pam.muslimculture.data.repository.FirestoreSyncRepository
import lat.pam.muslimculture.data.repository.SyncSummary
import lat.pam.muslimculture.data.repository.UserRepository

data class UserUiState(
    val isAuthStateKnown: Boolean = false,
    val currentUser: FirebaseUser? = null,
    val profileId: String? = null,
    val isIdentityReady: Boolean = false,
    val isAuthenticating: Boolean = false,
    val isSyncing: Boolean = false,
    val syncSummary: SyncSummary? = null,
    val syncErrorMessage: String? = null,
    val errorMessage: String? = null
)

class UserViewModel(
    private val userRepository: UserRepository,
    private val firestoreSyncRepository: FirestoreSyncRepository
) : ViewModel() {

    private val _uiState = MutableStateFlow(UserUiState())
    val uiState: StateFlow<UserUiState> = _uiState.asStateFlow()

    init {
        observeAuthState()
    }

    private fun observeAuthState() {
        viewModelScope.launch {
            userRepository.observeAuthState().collectLatest { user ->
                _uiState.update {
                    it.copy(
                        isAuthStateKnown = true,
                        currentUser = user,
                        profileId = null,
                        isIdentityReady = false,
                        isSyncing = false,
                        syncSummary = null,
                        syncErrorMessage = null,
                        errorMessage = null
                    )
                }

                try {
                    val profileId = userRepository.resolveProfileId(
                        firebaseUid = user?.uid
                    )

                    currentCoroutineContext().ensureActive()

                    if (userRepository.currentUser?.uid != user?.uid) {
                        return@collectLatest
                    }

                    _uiState.update {
                        it.copy(
                            profileId = profileId,
                            isIdentityReady = true
                        )
                    }

                    runCatching { userRepository.resumePendingAccountDeletion() }

                    if (user != null) {
                        userRepository.scheduleSyncForAuthenticatedAccount(user.uid)
                        syncPendingData(
                            profileId = profileId,
                            expectedUid = user.uid
                        )
                    }
                } catch (exception: CancellationException) {
                    throw exception
                } catch (exception: Exception) {
                    currentCoroutineContext().ensureActive()

                    if (userRepository.currentUser?.uid == user?.uid) {
                        _uiState.update {
                            it.copy(
                                isIdentityReady = false,
                                errorMessage = exception.localizedMessage
                                    ?: "Gagal memuat identitas pengguna."
                            )
                        }
                    }
                }
            }
        }
    }

    private suspend fun syncPendingData(
        profileId: String,
        expectedUid: String
    ) {
        if (userRepository.currentUser?.uid != expectedUid) {
            return
        }

        if (userRepository.isDeletionInProgress(expectedUid)) {
            return
        }

        _uiState.update {
            it.copy(
                isSyncing = true,
                syncErrorMessage = null,
                syncSummary = null
            )
        }

        try {
            val summary = firestoreSyncRepository.syncPendingData(
                profileId = profileId,
                expectedUid = expectedUid
            )

            currentCoroutineContext().ensureActive()

            if (userRepository.currentUser?.uid != expectedUid) {
                return
            }

            _uiState.update {
                it.copy(
                    isSyncing = false,
                    syncSummary = summary,
                    syncErrorMessage = null
                )
            }
        } catch (exception: CancellationException) {
            throw exception
        } catch (exception: Exception) {
            currentCoroutineContext().ensureActive()

            if (userRepository.currentUser?.uid == expectedUid) {
                _uiState.update {
                    it.copy(
                        isSyncing = false,
                        syncErrorMessage = exception.localizedMessage
                            ?: "Sinkronisasi data gagal."
                    )
                }
            }
        } finally {
            if (userRepository.currentUser?.uid == expectedUid) {
                _uiState.update {
                    it.copy(isSyncing = false)
                }
            }
        }
    }

    fun authenticate(
        email: String,
        password: String,
        isRegister: Boolean,
        onResult: (String?) -> Unit
    ) {
        _uiState.update {
            it.copy(
                isAuthenticating = true,
                errorMessage = null
            )
        }

        val callback: (Result<FirebaseUser>) -> Unit = { result ->
            val error = result.exceptionOrNull()?.localizedMessage

            _uiState.update {
                it.copy(
                    isAuthenticating = false,
                    errorMessage = error
                )
            }

            onResult(error)
        }

        if (isRegister) {
            userRepository.register(
                email = email,
                password = password,
                onResult = callback
            )
        } else {
            userRepository.signIn(
                email = email,
                password = password,
                onResult = callback
            )
        }
    }

    fun logout() {
        userRepository.signOut()
    }

    fun deleteAccount(
        password: String,
        onResult: (String?) -> Unit
    ) {
        userRepository.deleteCurrentAccount(password) { result ->
            val error = result.exceptionOrNull()?.localizedMessage
            _uiState.update {
                it.copy(errorMessage = error)
            }
            onResult(error)
        }
    }

    fun clearError() {
        _uiState.update {
            it.copy(errorMessage = null)
        }
    }
}
