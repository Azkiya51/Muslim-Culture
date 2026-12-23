package lat.pam.muslimculture.domain.udzur

import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.map
import lat.pam.muslimculture.data.local.preferences.PreferencesRepository

class MandatoryReminderGate(
    private val preferencesRepository: PreferencesRepository
) {

    fun observeReminderAllowed(
        profileId: String
    ): Flow<Boolean> {
        return preferencesRepository
            .observePreferences(profileId)
            .map { preferences ->
                UdzurFreezePolicy.shouldSendMandatoryReminder(
                    notificationsEnabled = preferences.notificationsEnabled,
                    udzurActive = preferences.isUdzurActive
                )
            }
            .distinctUntilChanged()
    }

    suspend fun canSendMandatoryReminder(
        profileId: String
    ): Boolean {
        return observeReminderAllowed(profileId).first()
    }
}