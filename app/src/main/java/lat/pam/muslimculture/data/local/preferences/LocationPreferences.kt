
package lat.pam.muslimculture.data.local.preferences

import android.content.Context
import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.*
import androidx.datastore.preferences.preferencesDataStore
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.map
import lat.pam.muslimculture.data.model.UserLocation

private val Context.locationDataStore by preferencesDataStore(
    name = "location_preferences"
)

class LocationPreferences(
    context: Context,
    injectedDataStore: DataStore<Preferences>? = null
) {

    private val dataStore: DataStore<Preferences> =
        injectedDataStore ?: context.applicationContext.locationDataStore

    private object Keys {
        val LATITUDE = doublePreferencesKey("latitude")
        val LONGITUDE = doublePreferencesKey("longitude")
        val ZONE_ID = stringPreferencesKey("zone_id")
        val LOCATION_NAME = stringPreferencesKey("location_name")
        val ACCURACY = floatPreferencesKey("accuracy")
        val UPDATED_AT = longPreferencesKey("updated_at")
        val IS_MANUAL = booleanPreferencesKey("is_manual")
    }

    val savedLocation: Flow<UserLocation?> =
        dataStore.data.map { preferences ->

            val latitude = preferences[Keys.LATITUDE]
            val longitude = preferences[Keys.LONGITUDE]
            val zoneId = preferences[Keys.ZONE_ID]

            if (latitude == null ||
                longitude == null ||
                zoneId == null
            ) {
                null
            } else {
                runCatching {
                    UserLocation(
                        latitude = latitude,
                        longitude = longitude,
                        zoneId = zoneId,
                        locationName = preferences[Keys.LOCATION_NAME],
                        accuracy = preferences[Keys.ACCURACY],
                        updatedAtMillis =
                            preferences[Keys.UPDATED_AT] ?: 0L,
                        isManual =
                            preferences[Keys.IS_MANUAL] ?: false
                    )
                }.getOrNull()
            }
        }

    suspend fun saveLocation(location: UserLocation) {

        dataStore.edit { preferences ->

            preferences[Keys.LATITUDE] = location.latitude
            preferences[Keys.LONGITUDE] = location.longitude
            preferences[Keys.ZONE_ID] = location.zoneId
            preferences[Keys.UPDATED_AT] = location.updatedAtMillis
            preferences[Keys.IS_MANUAL] = location.isManual

            location.locationName?.let {
                preferences[Keys.LOCATION_NAME] = it
            } ?: preferences.remove(Keys.LOCATION_NAME)

            location.accuracy?.let {
                preferences[Keys.ACCURACY] = it
            } ?: preferences.remove(Keys.ACCURACY)
        }
    }

    suspend fun clearLocation() {
        dataStore.edit { preferences ->
            preferences.clear()
        }
    }
}
