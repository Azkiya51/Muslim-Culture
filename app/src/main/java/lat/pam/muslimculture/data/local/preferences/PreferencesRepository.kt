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
import androidx.datastore.preferences.core.longPreferencesKey
import androidx.datastore.preferences.core.stringSetPreferencesKey
import kotlinx.coroutines.flow.first
import lat.pam.muslimculture.domain.udzur.UdzurHistory
import lat.pam.muslimculture.domain.udzur.UdzurPeriod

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

    /** Removes only account-scoped preferences; guest and other profiles remain intact. */
    suspend fun deleteProfileData(profileId: String) {
        require(profileId.isNotBlank() && !profileId.startsWith("local-")) {
            "Tidak boleh menghapus preferensi profil guest atau ID kosong."
        }
        val prefix = "profile.$profileId."
        dataStore.edit { preferences ->
            preferences.asMap().keys
                .filter { it.name.startsWith(prefix) }
                .forEach { key -> preferences.remove(key) }
        }
    }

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
    private fun udzurStartKey(profileId: String) =
        longPreferencesKey(
            "profile.$profileId.udzur_started_at"
        )

    private fun udzurPeriodsKey(profileId: String) =
        stringSetPreferencesKey(
            "profile.$profileId.udzur_periods"
        )

    private fun udzurUnknownHistoryKey(profileId: String) =
        booleanPreferencesKey(
            "profile.$profileId.udzur_unknown_history"
        )

    private fun decodeUdzurPeriod(
        value: String
    ): UdzurPeriod? {

        val parts = value.split(':', limit = 2)

        if (parts.size != 2) return null

        val start = parts[0].toLongOrNull()
            ?: return null

        val end = parts[1].toLongOrNull()
            ?: return null

        return runCatching {
            UdzurPeriod(
                startedAtMillis = start,
                endedAtMillis = end
            )
        }.getOrNull()
    }

    private fun readUdzurHistory(
        preferences: Preferences,
        profileId: String
    ): UdzurHistory {

        val active = preferences[
            booleanKey(profileId, "udzur_active")
        ] ?: false

        val storedStart = preferences[
            udzurStartKey(profileId)
        ]

        val activeSince = storedStart?.takeIf {
            active && it > 0L
        }

        val encodedPeriods = preferences[
            udzurPeriodsKey(profileId)
        ] ?: emptySet()

        val closedPeriods = encodedPeriods.mapNotNull {
            decodeUdzurPeriod(it)
        }

        val openPeriod = activeSince?.let {
            UdzurPeriod(startedAtMillis = it)
        }

        val periods = (
                closedPeriods + listOfNotNull(openPeriod)
                ).sortedBy {
                it.startedAtMillis
            }

        val overlappingPeriods = periods
            .zipWithNext()
            .any { (previous, next) ->

                previous.endedAtMillis == null ||
                        previous.endedAtMillis >
                        next.startedAtMillis
            }

        val unknownHistory =

            preferences[udzurUnknownHistoryKey(profileId)] == true ||

                    (active && activeSince == null) ||

                    (!active && storedStart != null) ||

                    encodedPeriods.size != closedPeriods.size ||

                    overlappingPeriods

        return UdzurHistory(
            isActive = active,
            activeSinceMillis = activeSince,
            periods = periods,
            hasUnknownHistory = unknownHistory
        )
    }

    fun observeUdzurHistory(
        profileId: String
    ): Flow<UdzurHistory> {

        require(profileId.isNotBlank())

        return dataStore.data.map { preferences ->

            readUdzurHistory(
                preferences,
                profileId
            )
        }
    }

    suspend fun getUdzurHistory(
        profileId: String
    ): UdzurHistory {

        return observeUdzurHistory(profileId)
            .first()
    }
    suspend fun setUdzurActive(
        profileId: String,
        active: Boolean,
        timestampMillis: Long = System.currentTimeMillis()
    ) {

        require(profileId.isNotBlank())
        require(timestampMillis > 0L)

        dataStore.edit { preferences ->

            val activeKey =
                booleanKey(profileId, "udzur_active")

            val startKey =
                udzurStartKey(profileId)

            val periodsKey =
                udzurPeriodsKey(profileId)

            val unknownHistoryKey =
                udzurUnknownHistoryKey(profileId)

            val currentHistory = readUdzurHistory(
                preferences,
                profileId
            )

            // Menyimpan penanda apabila riwayat lama
            // tidak mempunyai informasi waktu yang lengkap.
            if (currentHistory.hasUnknownHistory) {

                preferences[unknownHistoryKey] = true
            }

            // Mencegah aktivasi atau deaktivasi ganda.
            if (currentHistory.isActive == active) {

                return@edit
            }

            if (active) {

                // Memastikan periode baru tidak mendahului
                // periode yang sudah berakhir.
                val lastEndedAt = currentHistory.periods
                    .mapNotNull {
                        it.endedAtMillis
                    }
                    .maxOrNull()

                require(
                    lastEndedAt == null ||
                            timestampMillis >= lastEndedAt
                ) {
                    "Waktu aktivasi Udzur tidak valid."
                }

                // Memulai periode Udzur baru.
                preferences[startKey] = timestampMillis

            } else {

                val startedAt =
                    currentHistory.activeSinceMillis

                if (startedAt != null) {

                    require(
                        timestampMillis >= startedAt
                    ) {
                        "Waktu deaktivasi Udzur tidak valid."
                    }

                    // Menyimpan periode yang sudah selesai.
                    val storedPeriods =
                        preferences[periodsKey] ?: emptySet()

                    val period =
                        "$startedAt:$timestampMillis"

                    preferences[periodsKey] =
                        storedPeriods + period

                } else {

                    // Status lama aktif, tetapi timestamp
                    // aktivasi tidak diketahui.
                    preferences[unknownHistoryKey] = true
                }

                // Menghapus timestamp periode aktif.
                preferences.remove(startKey)
            }

            // Status dan timestamp disimpan atomik.
            preferences[activeKey] = active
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
