package lat.pam.muslimculture.data.local.preferences

import android.content.Context
import androidx.datastore.preferences.core.booleanPreferencesKey
import androidx.datastore.preferences.core.stringPreferencesKey
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.preferencesDataStore
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.map
import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.Preferences

private val Context.muslimCultureDataStore by preferencesDataStore(
    name = "muslim_culture_settings"
)

enum class AlarmMode {
    ADHAN,
    TAKBIR,
    VIBRATION
}

data class UserPreferences(
    val isUdzurActive: Boolean = false,
    val isSafarActive: Boolean = false,
    val notificationsEnabled: Boolean = false,
    val alarmMode: AlarmMode = AlarmMode.ADHAN
)

class PreferencesRepository(
    private val dataStore: DataStore<Preferences>
) {
    constructor(context: Context) : this(
        context.applicationContext.muslimCultureDataStore
    )

    private fun booleanKey(
        profileId: String,
        name: String
    ) = booleanPreferencesKey("profile.$profileId.$name")

    private fun stringKey(
        profileId: String,
        name: String
    ) = stringPreferencesKey("profile.$profileId.$name")

    fun observePreferences(
        profileId: String
    ): Flow<UserPreferences> {

        require(profileId.isNotBlank())

        return dataStore.data.map { preferences ->
            val savedAlarmMode = preferences[
                stringKey(profileId, "alarm_mode")
            ]

            UserPreferences(
                isUdzurActive = preferences[
                    booleanKey(profileId, "udzur_active")
                ] ?: false,

                isSafarActive = preferences[
                    booleanKey(profileId, "safar_active")
                ] ?: false,

                notificationsEnabled = preferences[
                    booleanKey(profileId, "notifications_enabled")
                ] ?: false,

                alarmMode = AlarmMode.entries.firstOrNull {
                    it.name == savedAlarmMode
                } ?: AlarmMode.ADHAN
            )
        }
    }

    suspend fun setUdzurActive(
        profileId: String,
        active: Boolean
    ) {
        require(profileId.isNotBlank())

        dataStore.edit {
            it[booleanKey(profileId, "udzur_active")] = active
        }
    }

    suspend fun setSafarActive(
        profileId: String,
        active: Boolean
    ) {
        require(profileId.isNotBlank())

        dataStore.edit {
            it[booleanKey(profileId, "safar_active")] = active
        }
    }

    suspend fun setNotificationsEnabled(
        profileId: String,
        enabled: Boolean
    ) {
        require(profileId.isNotBlank())

        dataStore.edit {
            it[booleanKey(
                profileId,
                "notifications_enabled"
            )] = enabled
        }
    }

    suspend fun setAlarmMode(
        profileId: String,
        mode: AlarmMode
    ) {
        require(profileId.isNotBlank())

        dataStore.edit {
            it[stringKey(profileId, "alarm_mode")] = mode.name
        }
    }
}