package lat.pam.muslimculture.data.local

import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.PreferenceDataStoreFactory
import androidx.datastore.preferences.core.booleanPreferencesKey
import androidx.datastore.preferences.core.stringSetPreferencesKey
import androidx.datastore.preferences.core.edit
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.cancelAndJoin
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import lat.pam.muslimculture.data.local.preferences.AlarmMode
import lat.pam.muslimculture.data.local.preferences.PreferencesRepository
import lat.pam.muslimculture.domain.udzur.UdzurHistory
import lat.pam.muslimculture.domain.udzur.UdzurPeriod
import lat.pam.muslimculture.domain.udzur.UdzurFreezePolicy
import org.junit.After
import org.junit.Assert.*
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import java.io.File
import java.time.LocalDate
import java.time.ZoneId
import java.util.UUID

@RunWith(AndroidJUnit4::class)
class UdzurHistoryPersistenceTest {

    private lateinit var file: File

    private val profileId = "mc13_test_user"

    private val zone = ZoneId.of("Asia/Jakarta")

    private val prayerDate =
        LocalDate.of(2026, 12, 23)

    private fun timestamp(
        dayOffset: Long,
        hour: Int,
        minute: Int = 0
    ): Long {

        return prayerDate
            .plusDays(dayOffset)
            .atTime(hour, minute)
            .atZone(zone)
            .toInstant()
            .toEpochMilli()
    }

    @Before
    fun setup() {

        val context = InstrumentationRegistry
            .getInstrumentation()
            .targetContext

        file = File(
            context.cacheDir,
            "mc13_${UUID.randomUUID()}.preferences_pb"
        )
    }

    @After
    fun tearDown() {

        file.delete()
    }

    private suspend fun withStore(
        block: suspend (
            PreferencesRepository,
            DataStore<Preferences>
        ) -> Unit
    ) {

        val job = SupervisorJob()

        val scope = CoroutineScope(
            Dispatchers.IO + job
        )

        try {

            val store =
                PreferenceDataStoreFactory.create(
                    scope = scope,
                    produceFile = { file }
                )

            block(
                PreferencesRepository(store),
                store
            )

        } finally {

            job.cancelAndJoin()
        }
    }

    // Test 1: Pengguna baru tidak memiliki riwayat Udzur.
    @Test
    fun emptyHistoryHasDefaultState() = runBlocking {

        withStore { repository, _ ->

            assertEquals(
                UdzurHistory(),
                repository.getUdzurHistory(profileId)
            )

            assertFalse(
                repository.observePreferences(profileId)
                    .first()
                    .isUdzurActive
            )
        }
    }

    // Test 2: Status aktif tersimpan setelah DataStore dibuka ulang.
    @Test
    fun activePeriodPersistsAfterReopen() = runBlocking {

        val start = timestamp(0, 12)

        withStore { repository, _ ->

            repository.setUdzurActive(
                profileId = profileId,
                active = true,
                timestampMillis = start
            )
        }

        withStore { repository, _ ->

            val history =
                repository.getUdzurHistory(profileId)

            assertTrue(history.isActive)
            assertEquals(start, history.activeSinceMillis)
            assertFalse(history.hasUnknownHistory)

            assertEquals(
                listOf(UdzurPeriod(start)),
                history.periods
            )

            assertTrue(
                repository.observePreferences(profileId)
                    .first()
                    .isUdzurActive
            )
        }
    }

    // Test 3: Periode yang selesai tersimpan permanen.
    @Test
    fun completedPeriodPersistsAfterReopen() = runBlocking {

        val start = timestamp(0, 12)
        val end = timestamp(2, 15)

        withStore { repository, _ ->

            repository.setUdzurActive(
                profileId, true, start
            )

            repository.setUdzurActive(
                profileId, false, end
            )
        }

        withStore { repository, _ ->

            val history =
                repository.getUdzurHistory(profileId)

            assertFalse(history.isActive)
            assertNull(history.activeSinceMillis)
            assertFalse(history.hasUnknownHistory)

            assertEquals(
                listOf(UdzurPeriod(start, end)),
                history.periods
            )
        }
    }

    // Test 4: Aktivasi dan deaktivasi berulang
    // tidak membuat periode ganda.
    @Test
    fun repeatedToggleDoesNotDuplicatePeriods() = runBlocking {

        val start = timestamp(0, 12)
        val end = timestamp(0, 15)

        withStore { repository, _ ->

            repository.setUdzurActive(
                profileId, true, start
            )

            repository.setUdzurActive(
                profileId, true, timestamp(0, 13)
            )

            assertEquals(
                start,
                repository.getUdzurHistory(profileId)
                    .activeSinceMillis
            )

            repository.setUdzurActive(
                profileId, false, end
            )

            repository.setUdzurActive(
                profileId, false, timestamp(0, 16)
            )

            val history =
                repository.getUdzurHistory(profileId)

            assertEquals(
                listOf(UdzurPeriod(start, end)),
                history.periods
            )
        }
    }

    // Test 5: Beberapa periode disimpan terpisah.
    @Test
    fun multiplePeriodsRemainSeparate() = runBlocking {

        val firstStart = timestamp(0, 8)
        val firstEnd = timestamp(0, 10)

        val secondStart = timestamp(1, 12)
        val secondEnd = timestamp(2, 15)

        withStore { repository, _ ->

            repository.setUdzurActive(
                profileId, true, firstStart
            )

            repository.setUdzurActive(
                profileId, false, firstEnd
            )

            repository.setUdzurActive(
                profileId, true, secondStart
            )

            repository.setUdzurActive(
                profileId, false, secondEnd
            )
        }

        withStore { repository, _ ->

            val history =
                repository.getUdzurHistory(profileId)

            assertEquals(
                listOf(
                    UdzurPeriod(firstStart, firstEnd),
                    UdzurPeriod(secondStart, secondEnd)
                ),
                history.periods
            )

            assertFalse(
                UdzurFreezePolicy.isModeActiveAt(
                    history.periods,
                    timestamp(0, 15)
                )
            )

            assertTrue(
                UdzurFreezePolicy.isModeActiveAt(
                    history.periods,
                    timestamp(1, 15)
                )
            )
        }
    }

    // Test 6: Riwayat Udzur terisolasi antarprofil.
    @Test
    fun udzurHistoryIsIsolatedByProfile() = runBlocking {

        withStore { repository, _ ->

            repository.setUdzurActive(
                profileId,
                true,
                timestamp(0, 12)
            )

            val first =
                repository.getUdzurHistory(profileId)

            val second =
                repository.getUdzurHistory("other_user")

            assertTrue(first.isActive)
            assertEquals(UdzurHistory(), second)
        }
    }

    // Test 7: Toggle Udzur tidak mengubah
    // preferensi alarm, Safar, atau notifikasi.
    @Test
    fun toggleDoesNotChangeOtherPreferences() = runBlocking {

        withStore { repository, _ ->

            repository.setNotificationsEnabled(
                profileId, true
            )

            repository.setSafarActive(
                profileId, true
            )

            repository.setAlarmMode(
                profileId,
                AlarmMode.VIBRATION
            )

            repository.setUdzurActive(
                profileId,
                true,
                timestamp(0, 12)
            )

            val preferences =
                repository.observePreferences(profileId)
                    .first()

            assertTrue(preferences.isUdzurActive)
            assertTrue(preferences.isSafarActive)
            assertTrue(preferences.notificationsEnabled)

            assertEquals(
                AlarmMode.VIBRATION,
                preferences.alarmMode
            )
        }
    }

    // Test 8: Kompatibilitas status lama
    // yang belum mempunyai timestamp.
    @Test
    fun legacyActiveStateDoesNotInventHistory() =
        runBlocking {

            withStore { repository, store ->

                store.edit { preferences ->

                    preferences[
                        booleanPreferencesKey(
                            "profile.$profileId.udzur_active"
                        )
                    ] = true
                }

                val legacy =
                    repository.getUdzurHistory(profileId)

                assertTrue(legacy.isActive)
                assertTrue(legacy.hasUnknownHistory)
                assertNull(legacy.activeSinceMillis)
                assertTrue(legacy.periods.isEmpty())

                repository.setUdzurActive(
                    profileId,
                    false,
                    timestamp(0, 15)
                )
            }

            withStore { repository, _ ->

                val history =
                    repository.getUdzurHistory(profileId)

                assertFalse(history.isActive)
                assertTrue(history.hasUnknownHistory)
                assertTrue(history.periods.isEmpty())
            }
        }

    // Test 9: Waktu deaktivasi sebelum aktivasi ditolak.
    @Test
    fun invalidDeactivationTimePreservesState() =
        runBlocking {

            val start = timestamp(0, 12)

            withStore { repository, _ ->

                repository.setUdzurActive(
                    profileId, true, start
                )

                val before =
                    repository.getUdzurHistory(profileId)

                val result = runCatching {

                    repository.setUdzurActive(
                        profileId,
                        false,
                        start - 1L
                    )
                }

                assertTrue(
                    result.exceptionOrNull()
                            is IllegalArgumentException
                )

                assertEquals(
                    before,
                    repository.getUdzurHistory(profileId)
                )
            }
        }

    // Test 10: Data riwayat rusak ditandai
    // tanpa menghilangkan periode yang masih valid.
    @Test
    fun malformedHistoryIsDetected() = runBlocking {

        val start = timestamp(0, 12)
        val end = timestamp(0, 15)

        withStore { repository, store ->

            store.edit { preferences ->

                preferences[
                    stringSetPreferencesKey(
                        "profile.$profileId.udzur_periods"
                    )
                ] = setOf(
                    "invalid_period",
                    "$start:$end"
                )
            }

            val history =
                repository.getUdzurHistory(profileId)

            assertTrue(history.hasUnknownHistory)

            assertEquals(
                listOf(UdzurPeriod(start, end)),
                history.periods
            )
        }
    }

    // Test 11: Aktivasi bersamaan tidak membuat periode ganda.
    @Test
    fun concurrentActivationCreatesOnlyOnePeriod() =
        runBlocking {

            val start = timestamp(0, 12)

            withStore { repository, _ ->

                (1..2).map {
                    async {

                        repository.setUdzurActive(
                            profileId,
                            true,
                            start
                        )
                    }
                }.awaitAll()

                val history =
                    repository.getUdzurHistory(profileId)

                assertTrue(history.isActive)

                assertEquals(
                    listOf(UdzurPeriod(start)),
                    history.periods
                )
            }
        }
}