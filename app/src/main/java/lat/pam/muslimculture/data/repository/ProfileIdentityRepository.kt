package lat.pam.muslimculture.data.repository

import android.content.Context
import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.stringPreferencesKey
import androidx.datastore.preferences.preferencesDataStore
import java.util.UUID

private val Context.profileIdentityDataStore by preferencesDataStore(
    name = "muslim_culture_identity"
)

class ProfileIdentityRepository(
    context: Context,
    dataStore: DataStore<Preferences>? = null
) {
    private val dataStore =
        dataStore ?: context.applicationContext.profileIdentityDataStore

    private val localProfileIdKey =
        stringPreferencesKey("local_profile_id")

    /**
     * Login  : menggunakan Firebase UID.
     * Logout : menggunakan UUID lokal yang persisten.
     */
    suspend fun resolveProfileId(
        firebaseUid: String?
    ): String {
        if (!firebaseUid.isNullOrBlank()) {
            return firebaseUid
        }

        val preferences = dataStore.edit { currentPreferences ->
            val existingId = currentPreferences[localProfileIdKey]

            if (existingId.isNullOrBlank()) {
                currentPreferences[localProfileIdKey] =
                    "local-${UUID.randomUUID()}"
            }
        }

        return preferences[localProfileIdKey]
            ?: error("Gagal mendapatkan identitas profil lokal.")
    }
}
