package lat.pam.muslimculture.domain.udzur

import android.content.Context
import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.PreferenceDataStoreFactory
import androidx.datastore.preferences.core.booleanPreferencesKey
import androidx.datastore.preferences.core.edit
import androidx.room.Room
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancelAndJoin
import kotlinx.coroutines.runBlocking
import lat.pam.muslimculture.data.local.database.MuslimCultureDatabase
import lat.pam.muslimculture.data.local.entity.PrayerCheckInEntity
import lat.pam.muslimculture.data.local.entity.PrayerScheduleEntity
import lat.pam.muslimculture.data.local.preferences.PreferencesRepository
import lat.pam.muslimculture.data.model.PrayerType
import lat.pam.muslimculture.data.repository.PrayerRepository
import lat.pam.muslimculture.data.repository.StreakRepository
import lat.pam.muslimculture.domain.streak.BlueStreakResult
import lat.pam.muslimculture.domain.streak.BlueStreakStatus
import lat.pam.muslimculture.domain.streak.OrangeStreakRecoveryResult
import lat.pam.muslimculture.domain.streak.OrangeStreakRecoveryStatus
import org.junit.After
import org.junit.Assert.*
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import java.io.File
import java.time.Clock
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneId
import java.time.ZoneOffset
import java.util.UUID

@RunWith(AndroidJUnit4::class)
class UdzurStreakIntegrationTest {

    private lateinit var context: Context
    private lateinit var database: MuslimCultureDatabase
    private lateinit var databaseName: String

    private lateinit var preferencesFile: File
    private lateinit var preferencesJob: Job
    private lateinit var dataStore: DataStore<Preferences>
    private lateinit var preferencesRepository:
            PreferencesRepository

    private val profileId = "mc13_integration_user"
    private val locationKey = "test_location"
    private val zone = ZoneId.of("Asia/Jakarta")

    private val prayerDate =
        LocalDate.of(2026, 12, 23)

    @Before
    fun setup() {

        context = InstrumentationRegistry
            .getInstrumentation()
            .targetContext

        val id = UUID.randomUUID().toString()

        databaseName = "mc13_$id.db"

        preferencesFile = File(
            context.cacheDir,
            "mc13_$id.preferences_pb"
        )

        database = openDatabase()
        openPreferences()
    }

    @After
    fun tearDown() {

        runBlocking {
            preferencesJob.cancelAndJoin()
        }

        database.close()

        context.deleteDatabase(databaseName)
        preferencesFile.delete()
    }

    private fun openDatabase(): MuslimCultureDatabase {

        return Room.databaseBuilder(
            context,
            MuslimCultureDatabase::class.java,
            databaseName
        ).build()
    }

    private fun openPreferences() {

        preferencesJob = SupervisorJob()

        val scope = CoroutineScope(
            Dispatchers.IO + preferencesJob
        )

        dataStore = PreferenceDataStoreFactory.create(
            scope = scope,
            produceFile = { preferencesFile }
        )

        preferencesRepository =
            PreferencesRepository(dataStore)
    }

    private suspend fun reopenStores() {

        database.close()
        preferencesJob.cancelAndJoin()

        database = openDatabase()
        openPreferences()
    }

    private fun prayerRepository() =
        PrayerRepository(database)

    private fun streakRepository() =
        StreakRepository(database)

    private fun timestamp(
        date: LocalDate,
        hour: Int,
        minute: Int = 0
    ): Long {

        return date.atTime(hour, minute)
            .atZone(zone)
            .toInstant()
            .toEpochMilli()
    }

    private fun endOfDay(date: LocalDate): Long {

        return timestamp(
            date.plusDays(1),
            4,
            30
        )
    }

    private fun prayerTimes(date: LocalDate) =
        mapOf(
            PrayerType.SUBUH to timestamp(date, 4, 30),
            PrayerType.DZUHUR to timestamp(date, 12),
            PrayerType.ASHAR to timestamp(date, 15),
            PrayerType.MAGHRIB to timestamp(date, 18),
            PrayerType.ISYA to timestamp(date, 19)
        )

    private suspend fun seedStreak(
        orangeCount: Int = 14,
        blueCount: Int = 0
    ) {

        streakRepository().updateState(profileId) {
                current ->

            current.copy(
                dailyOrangeStreak = orangeCount,
                onTimeBlueStreak = blueCount,
                lastFinalizedPrayerDate =
                    prayerDate.minusDays(1).toString()
            )
        }
    }

    private suspend fun seedSchedules(
        vararg dates: LocalDate
    ) {

        for (date in dates) {

            val schedules = prayerTimes(date).map {
                    (type, time) ->

                PrayerScheduleEntity(
                    profileId = profileId,
                    prayerDate = date.toString(),
                    prayerType = type.name,
                    scheduledAtMillis = time,
                    zoneId = zone.id,
                    locationKey = locationKey,
                    calculatedAtMillis =
                        timestamp(date, 0)
                )
            }

            prayerRepository().saveSchedules(schedules)
        }
    }

    private suspend fun seedCheckIn(
        date: LocalDate,
        type: PrayerType
    ) {

        val time = requireNotNull(
            prayerTimes(date)[type]
        )

        val entry = PrayerCheckInEntity(
            profileId = profileId,
            prayerDate = date.toString(),
            prayerType = type.name,
            scheduledAtMillis = time,
            checkedInAtMillis = time,
            zoneId = zone.id,
            isOnTime = true,
            isCongregation = false,
            updatedAtMillis = time,
            isSynced = false
        )

        assertTrue(
            prayerRepository().recordCheckIn(entry)
        )
    }

    private suspend fun seedCompleteDay(
        date: LocalDate
    ) {

        PrayerType.entries.forEach { type ->
            seedCheckIn(date, type)
        }
    }

    private suspend fun recoverOrange(
        now: Long
    ): OrangeStreakRecoveryResult {

        val clock = Clock.fixed(
            Instant.ofEpochMilli(now),
            ZoneOffset.UTC
        )

        return UdzurOrangeStreakUseCase(
            database = database,
            preferencesRepository = preferencesRepository,
            clock = clock
        ).recover(
            profileId = profileId,
            firstTrackedDate = prayerDate,
            currentZone = zone,
            resolveLocationKey = { locationKey }
        )
    }

    private suspend fun recalculateBlue():
            BlueStreakResult {

        return UdzurBlueStreakUseCase(
            database = database,
            preferencesRepository = preferencesRepository
        ).recalculate(profileId)
    }

    // Test 1: Mode aktif melindungi kedua counter
    // setelah database dan DataStore dibuka ulang.
    @Test
    fun activeUdzurPreservesBothCountersAfterReopen() =
        runBlocking {

            seedStreak(blueCount = 9)

            val tomorrow = prayerDate.plusDays(1)

            seedSchedules(prayerDate, tomorrow)
            seedCompleteDay(prayerDate)

            preferencesRepository.setUdzurActive(
                profileId,
                true,
                timestamp(tomorrow, 12)
            )

            reopenStores()

            val before =
                streakRepository().getState(profileId)

            val orange = recoverOrange(
                timestamp(tomorrow, 15)
            )

            val blue = recalculateBlue()

            assertEquals(
                OrangeStreakRecoveryStatus.UDZUR_ACTIVE,
                orange.status
            )

            assertEquals(
                BlueStreakStatus.FROZEN,
                blue.status
            )

            assertEquals(14, orange.state.count)
            assertEquals(9, blue.currentCount)

            assertEquals(
                before,
                streakRepository().getState(profileId)
            )
        }

    // Test 2: Dua hari yang terkena Udzur tetap freeze.
    // Hari normal berikutnya dapat menambah Api Oranye.
    @Test
    fun historicalFreezePreservesAffectedDays() =
        runBlocking {

            seedStreak(blueCount = 9)

            val dayTwo = prayerDate.plusDays(1)
            val dayThree = prayerDate.plusDays(2)
            val dayFour = prayerDate.plusDays(3)

            seedSchedules(
                prayerDate,
                dayTwo,
                dayThree,
                dayFour
            )

            preferencesRepository.setUdzurActive(
                profileId,
                true,
                timestamp(prayerDate, 12)
            )

            preferencesRepository.setUdzurActive(
                profileId,
                false,
                timestamp(dayTwo, 12)
            )

            seedCompleteDay(dayThree)

            val result = recoverOrange(
                endOfDay(dayThree)
            )

            assertEquals(
                OrangeStreakRecoveryStatus.UP_TO_DATE,
                result.status
            )

            assertEquals(3, result.finalizedDays)
            assertEquals(15, result.state.count)

            val saved =
                streakRepository().getState(profileId)

            assertEquals(15, saved.dailyOrangeStreak)
            assertEquals(9, saved.onTimeBlueStreak)
        }

    // Test 3: Tengah malam bukan batas hari ibadah.
    @Test
    fun crossingMidnightOnlyFreezesAffectedPrayerDay() =
        runBlocking {

            seedStreak()

            val tomorrow = prayerDate.plusDays(1)

            seedSchedules(
                prayerDate,
                tomorrow,
                tomorrow.plusDays(1)
            )

            preferencesRepository.setUdzurActive(
                profileId,
                true,
                timestamp(prayerDate, 21)
            )

            preferencesRepository.setUdzurActive(
                profileId,
                false,
                timestamp(tomorrow, 1)
            )

            val result = recoverOrange(
                endOfDay(tomorrow)
            )

            // Hari pertama freeze, hari berikutnya
            // tidak lengkap sehingga streak reset.
            assertEquals(2, result.finalizedDays)
            assertEquals(0, result.state.count)
        }

    // Test 4: Aktivasi tepat saat Subuh tidak
    // membekukan hari sebelumnya.
    @Test
    fun activationAtNextSubuhDoesNotFreezePreviousDay() =
        runBlocking {

            seedStreak()

            val tomorrow = prayerDate.plusDays(1)

            seedSchedules(prayerDate, tomorrow)
            seedCompleteDay(prayerDate)

            preferencesRepository.setUdzurActive(
                profileId,
                true,
                timestamp(tomorrow, 4, 30)
            )

            preferencesRepository.setUdzurActive(
                profileId,
                false,
                timestamp(tomorrow, 8)
            )

            val result = recoverOrange(
                timestamp(tomorrow, 9)
            )

            assertEquals(1, result.finalizedDays)
            assertEquals(15, result.state.count)
        }

    // Test 5: Tanpa jadwal yang lengkap,
    // recovery tidak mereset Api Oranye.
    @Test
    fun missingPrayerWindowPreservesOrangeCounter() =
        runBlocking {

            seedStreak()

            seedSchedules(prayerDate.plusDays(1))

            val before =
                streakRepository().getState(profileId)

            val result = recoverOrange(
                endOfDay(prayerDate)
            )

            assertEquals(
                OrangeStreakRecoveryStatus
                    .MISSING_DAY_CONTEXT,
                result.status
            )

            assertEquals(0, result.finalizedDays)

            assertEquals(
                before,
                streakRepository().getState(profileId)
            )
        }

    // Test 6: Api Biru hanya bertambah dari
    // check-in di luar periode Udzur.
    @Test
    fun blueStreakExcludesFrozenCheckInsAfterResume() =
        runBlocking {

            seedStreak()

            // Subuh terjadi sebelum Udzur.
            seedCheckIn(prayerDate, PrayerType.SUBUH)

            assertEquals(
                1,
                recalculateBlue().currentCount
            )

            // Dzuhur tepat pada waktu aktivasi.
            preferencesRepository.setUdzurActive(
                profileId,
                true,
                timestamp(prayerDate, 12)
            )

            seedCheckIn(prayerDate, PrayerType.DZUHUR)

            val frozen = recalculateBlue()

            assertEquals(
                BlueStreakStatus.FROZEN,
                frozen.status
            )

            assertEquals(1, frozen.currentCount)

            // Ashar tepat ketika Udzur dinonaktifkan.
            preferencesRepository.setUdzurActive(
                profileId,
                false,
                timestamp(prayerDate, 15)
            )

            seedCheckIn(prayerDate, PrayerType.ASHAR)

            val resumed = recalculateBlue()

            assertEquals(2, resumed.currentCount)

            reopenStores()

            val reopened = recalculateBlue()

            assertEquals(
                BlueStreakStatus.UNCHANGED,
                reopened.status
            )

            assertEquals(2, reopened.currentCount)

            assertEquals(
                14,
                streakRepository().getState(profileId)
                    .dailyOrangeStreak
            )
        }

    // Test 7: Riwayat tidak sesuai tidak
    // mengurangi counter secara diam-diam.
    @Test
    fun inconsistentBlueHistoryPreservesCounter() =
        runBlocking {

            seedStreak(blueCount = 2)

            preferencesRepository.setUdzurActive(
                profileId,
                true,
                timestamp(prayerDate, 11)
            )

            seedCheckIn(prayerDate, PrayerType.DZUHUR)

            preferencesRepository.setUdzurActive(
                profileId,
                false,
                timestamp(prayerDate, 13)
            )

            val result = recalculateBlue()

            assertEquals(
                BlueStreakStatus.HISTORY_MISMATCH,
                result.status
            )

            assertEquals(2, result.currentCount)
        }

    // Test 8: Riwayat Udzur tidak diketahui
    // melindungi kedua jenis streak.
    @Test
    fun unknownUdzurHistoryBlocksBothRecalculations() =
        runBlocking {

            seedStreak(blueCount = 9)

            // Simulasi status lama tanpa timestamp.
            dataStore.edit { preferences ->

                preferences[
                    booleanPreferencesKey(
                        "profile.$profileId.udzur_active"
                    )
                ] = true
            }

            preferencesRepository.setUdzurActive(
                profileId,
                false,
                timestamp(prayerDate, 15)
            )

            val before =
                streakRepository().getState(profileId)

            val orange = recoverOrange(
                endOfDay(prayerDate)
            )

            val blue = recalculateBlue()

            assertEquals(
                OrangeStreakRecoveryStatus
                    .UNKNOWN_UDZUR_HISTORY,
                orange.status
            )

            assertEquals(
                BlueStreakStatus.UNKNOWN_UDZUR_HISTORY,
                blue.status
            )

            assertEquals(
                before,
                streakRepository().getState(profileId)
            )
        }

    // Test 9: Udzur profil lain tidak
    // memengaruhi streak profil ini.
    @Test
    fun otherProfileUdzurDoesNotAffectCounters() =
        runBlocking {

            seedStreak()

            seedSchedules(
                prayerDate,
                prayerDate.plusDays(1)
            )

            seedCompleteDay(prayerDate)

            preferencesRepository.setUdzurActive(
                "other_user",
                true,
                timestamp(prayerDate, 10)
            )

            val orange = recoverOrange(
                endOfDay(prayerDate)
            )

            val blue = recalculateBlue()

            assertEquals(15, orange.state.count)
            assertEquals(5, blue.currentCount)
        }
}