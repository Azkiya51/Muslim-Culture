
package lat.pam.muslimculture

import android.os.Bundle
import android.util.Log
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.ViewModel
import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.lifecycleScope
import androidx.lifecycle.repeatOnLifecycle
import androidx.lifecycle.viewmodel.CreationExtras
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.launch
import lat.pam.muslimculture.data.local.database.MuslimCultureDatabase
import lat.pam.muslimculture.data.repository.FirestoreSyncRepository
import lat.pam.muslimculture.data.repository.PrayerRepository
import lat.pam.muslimculture.data.repository.StreakRepository
import lat.pam.muslimculture.data.repository.UserRepository
import lat.pam.muslimculture.domain.alarm.PrayerAlarmCoordinator
import lat.pam.muslimculture.domain.alarm.PrayerAlarmNotifications
import lat.pam.muslimculture.ui.auth.UserViewModel
import lat.pam.muslimculture.ui.navigation.MuslimCultureApp

class MainActivity : ComponentActivity() {
    private val alarms by lazy { PrayerAlarmCoordinator.get(this) }

    private val alarmReadyProfile =
        kotlinx.coroutines.flow.MutableStateFlow<String?>(null)

    private lateinit var userViewModel: UserViewModel

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()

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

        userViewModel = ViewModelProvider(
            this,
            UserViewModelFactory(
                userRepository = userRepository,
                firestoreSyncRepository = firestoreSyncRepository
            )
        )[UserViewModel::class.java]

        PrayerAlarmNotifications.createChannels(this)

        lifecycleScope.launch {
            repeatOnLifecycle(Lifecycle.State.STARTED) {
                userViewModel.uiState
                    .map { state ->
                        state.profileId.takeIf { state.isIdentityReady }
                    }
                    .distinctUntilChanged()
                    .collectLatest { profileId ->
                        alarmReadyProfile.value = null

                        try {
                            if (profileId == null) {
                                alarms.pauseUntilProfileResolved()
                                return@collectLatest
                            }

                            alarms.setActiveProfile(profileId)
                            alarmReadyProfile.value = profileId
                            alarms.observeChanges()
                        } catch (e: CancellationException) {
                            throw e
                        } catch (e: Exception) {
                            alarmReadyProfile.value = null
                            Log.w(
                                "PrayerAlarm",
                                "Preference observer stopped",
                                e
                            )

                            if (alarms.activeProfileId.value == profileId) {
                                alarms.refresh()
                            }
                        }
                    }
            }
        }

        setContent {
            val uiState by userViewModel.uiState.collectAsState()
            val readyAlarmProfile by alarmReadyProfile.collectAsState()

            MuslimCultureApp(
                account = uiState,
                onAuthenticate = userViewModel::authenticate,
                onLogout = userViewModel::logout,
                onDeleteAccount = userViewModel::deleteAccount,
                alarmProfileId = readyAlarmProfile
            )
        }
    }

    override fun onResume() {
        super.onResume()

        // Re-check special access and notification settings after returning.
        if (::userViewModel.isInitialized) {
            lifecycleScope.launch {
                val profile = userViewModel.uiState.value

                if (
                    profile.isIdentityReady &&
                    profile.profileId != null &&
                    profile.profileId == alarms.activeProfileId.value
                ) {
                    alarms.refresh()
                }
            }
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
}
