package lat.pam.muslimculture

import android.content.pm.ApplicationInfo
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.Button
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import androidx.lifecycle.ViewModel
import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.viewmodel.CreationExtras
import com.google.firebase.auth.FirebaseAuth
import com.google.firebase.firestore.FirebaseFirestore
import lat.pam.muslimculture.data.local.database.MuslimCultureDatabase
import lat.pam.muslimculture.data.repository.FirestoreSyncRepository
import lat.pam.muslimculture.data.repository.PrayerRepository
import lat.pam.muslimculture.data.repository.StreakRepository
import lat.pam.muslimculture.data.repository.UserRepository
import lat.pam.muslimculture.ui.auth.AuthScreen
import lat.pam.muslimculture.ui.auth.UserViewModel
import lat.pam.muslimculture.ui.home.HomeScreen

class MainActivity : ComponentActivity() {

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)

        configureFirebaseEmulatorIfDebug()

        val database = MuslimCultureDatabase.getInstance(
            applicationContext
        )

        val prayerRepository = PrayerRepository(database)
        val streakRepository = StreakRepository(database)

        val userRepository = UserRepository(applicationContext)

        val firestoreSyncRepository = FirestoreSyncRepository(
            context = applicationContext,
            prayerRepository = prayerRepository,
            streakRepository = streakRepository
        )

        val userViewModel = ViewModelProvider(
            this,
            UserViewModelFactory(
                userRepository = userRepository,
                firestoreSyncRepository = firestoreSyncRepository
            )
        )[UserViewModel::class.java]

        setContent {
            val uiState by userViewModel.uiState.collectAsState()

            var isAuthScreenOpen by remember {
                mutableStateOf(false)
            }

            if (uiState.currentUser != null) {
                isAuthScreenOpen = false
            }

            MaterialTheme {
                Surface(
                    modifier = Modifier.fillMaxSize()
                ) {
                    if (
                        isAuthScreenOpen &&
                        uiState.currentUser == null
                    ) {
                        AuthScreen(
                            onSubmit = { email, password, isRegister, onResult ->
                                userViewModel.authenticate(
                                    email = email,
                                    password = password,
                                    isRegister = isRegister,
                                    onResult = onResult
                                )
                            },
                            onCancel = {
                                isAuthScreenOpen = false
                            }
                        )
                    } else {
                        Column(
                            modifier = Modifier.fillMaxSize()
                        ) {
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(
                                        horizontal = 16.dp,
                                        vertical = 10.dp
                                    ),
                                horizontalArrangement = Arrangement.SpaceBetween,
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                if (uiState.currentUser != null) {
                                    Text(
                                        text = uiState.currentUser?.email
                                            ?: "Pengguna"
                                    )

                                    Button(
                                        onClick = {
                                            userViewModel.logout()
                                        }
                                    ) {
                                        Text("Logout")
                                    }
                                } else {
                                    Text("Muslim Culture")

                                    Button(
                                        onClick = {
                                            isAuthScreenOpen = true
                                        }
                                    ) {
                                        Text("Masuk")
                                    }
                                }
                            }

                            if (uiState.isSyncing) {
                                Text(
                                    text = "Menyinkronkan data...",
                                    modifier = Modifier.padding(
                                        horizontal = 16.dp,
                                        vertical = 4.dp
                                    ),
                                    style = MaterialTheme.typography.bodySmall
                                )
                            }

                            uiState.syncErrorMessage?.let { message ->
                                Text(
                                    text = "Sinkronisasi gagal: $message",
                                    modifier = Modifier.padding(
                                        horizontal = 16.dp,
                                        vertical = 4.dp
                                    ),
                                    color = MaterialTheme.colorScheme.error,
                                    style = MaterialTheme.typography.bodySmall
                                )
                            }

                            Box(
                                modifier = Modifier.weight(1f)
                            ) {
                                val profileId = uiState.profileId
                                if (uiState.isIdentityReady && profileId != null) {
                                    HomeScreen(profileId = profileId)
                                } else {
                                    Text(
                                        text = uiState.errorMessage ?: "Memuat identitas profil...",
                                        modifier = Modifier.align(Alignment.Center)
                                    )
                                }
                            }
                        }
                    }
                }
            }
        }
    }

    private fun configureFirebaseEmulatorIfDebug() {
        val isDebuggable =
            applicationInfo.flags and ApplicationInfo.FLAG_DEBUGGABLE != 0

        if (!isDebuggable) return

        synchronized(firebaseEmulatorLock) {
            if (firebaseEmulatorsConfigured) return

            FirebaseAuth.getInstance().useEmulator(
                "127.0.0.1",
                9099
            )

            FirebaseFirestore.getInstance().useEmulator(
                "127.0.0.1",
                8080
            )

            firebaseEmulatorsConfigured = true
        }
    }

    private class UserViewModelFactory(
        private val userRepository: UserRepository,
        private val firestoreSyncRepository: FirestoreSyncRepository
    ) : ViewModelProvider.Factory {

        override fun <T : ViewModel> create(
            modelClass: Class<T>,
            extras: CreationExtras
        ): T {
            if (modelClass.isAssignableFrom(UserViewModel::class.java)) {
                @Suppress("UNCHECKED_CAST")
                return UserViewModel(
                    userRepository = userRepository,
                    firestoreSyncRepository = firestoreSyncRepository
                ) as T
            }

            throw IllegalArgumentException(
                "Unknown ViewModel class: ${modelClass.name}"
            )
        }
    }

    companion object {
        private val firebaseEmulatorLock = Any()

        @Volatile
        private var firebaseEmulatorsConfigured = false
    }
}
