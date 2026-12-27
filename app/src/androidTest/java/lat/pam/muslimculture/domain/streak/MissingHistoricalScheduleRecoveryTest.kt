package lat.pam.muslimculture.domain.streak

import androidx.datastore.preferences.core.PreferenceDataStoreFactory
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
import lat.pam.muslimculture.data.model.UserLocation
import lat.pam.muslimculture.data.repository.PrayerRepository
import lat.pam.muslimculture.data.repository.StreakRepository
import lat.pam.muslimculture.domain.prayer.PrayerScheduleStore
import lat.pam.muslimculture.domain.prayer.PrayerTimeCalculator
import lat.pam.muslimculture.domain.worship.WorshipCoordinator
import lat.pam.muslimculture.domain.worship.WorshipRefreshAttempt

import org.junit.After
import org.junit.Assert.*
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith

import java.io.File
import java.time.Clock
import java.time.LocalDate
import java.time.ZoneId
import java.time.ZoneOffset
import java.util.UUID

@RunWith(AndroidJUnit4::class)
class MissingHistoricalScheduleRecoveryTest {

    private lateinit var database: MuslimCultureDatabase

    private lateinit var preferencesRepository:
        PreferencesRepository

    private lateinit var streakRepository: StreakRepository
    private lateinit var prayerRepository: PrayerRepository

    private lateinit var dataStoreJob: Job
    private lateinit var preferencesFile: File

    private val profileId = "local-${UUID.randomUUID()}"

    private val date = LocalDate.of(2026, 12, 20)

    private val zone = ZoneId.of("Asia/Jakarta")

    private val jakarta = UserLocation(
        -6.17,
        106.82,
        zone.id
    )

    @Before
    fun setup() {

        val context = InstrumentationRegistry
            .getInstrumentation()
            .targetContext

        database = Room.inMemoryDatabaseBuilder(
            context,
            MuslimCultureDatabase::class.java
        ).build()

        streakRepository = StreakRepository(database)
        prayerRepository = PrayerRepository(database)

        preferencesFile = File(
            context.cacheDir,
            "missing_schedule_${UUID.randomUUID()}.preferences_pb"
        )

        dataStoreJob = SupervisorJob()

        val dataStore = PreferenceDataStoreFactory.create(
            scope = CoroutineScope(
                Dispatchers.IO + dataStoreJob
            ),
            produceFile = { preferencesFile }
        )

        preferencesRepository =
            PreferencesRepository(dataStore)
    }

    @After
    fun tearDown(): Unit = runBlocking {

        dataStoreJob.cancelAndJoin()
        database.close()
        preferencesFile.delete()
    }

    private fun clockAt(day: LocalDate): Clock =
        Clock.fixed(
            day.atTime(8, 0)
                .atZone(zone)
                .toInstant(),
            ZoneOffset.UTC
        )

    private fun useCase(
        nowDate: LocalDate = date.plusDays(5)
    ) = MissingHistoricalScheduleUseCase(
        database,
        clockAt(nowDate)
    )

    private fun timestamp(
        day: LocalDate,
        hour: Int
    ): Long = day.atTime(hour, 0)
        .atZone(zone)
        .toInstant()
        .toEpochMilli()

    private suspend fun seedState(
        owner: String = profileId
    ) {

        streakRepository.updateState(owner) {

            it.copy(
                dailyOrangeStreak = 4,
                onTimeBlueStreak = 7,
                lastFinalizedPrayerDate =
                    date.minusDays(1).toString()
            )
        }
    }

    private suspend fun assertPreserved(
        owner: String = profileId
    ) {

        val state = streakRepository.getState(owner)

        assertEquals(4, state.dailyOrangeStreak)
        assertEquals(7, state.onTimeBlueStreak)

        assertEquals(
            date.minusDays(1).toString(),
            state.lastFinalizedPrayerDate
        )
    }

    // TEST 1: Hari kosong dapat difinalisasi.

    @Test
    fun oldMissingDayResetsOnlyOrange(): Unit =
        runBlocking {

            seedState()

            val history =
                preferencesRepository.getUdzurHistory(profileId)

            val result = requireNotNull(
                useCase().evaluateLocalMissedDay(
                    profileId,
                    date,
                    history
                )
            )

            assertEquals(
                OrangeStreakStatus.MISSED,
                result.status
            )

            val saved = streakRepository.getState(profileId)

            assertEquals(0, saved.dailyOrangeStreak)
            assertEquals(7, saved.onTimeBlueStreak)
            assertEquals(date.toString(), saved.lastFinalizedPrayerDate)

            // Jangan memproses hari yang sama dua kali.
            val repeated = requireNotNull(
                useCase().evaluateLocalMissedDay(
                    profileId,
                    date,
                    history
                )
            )

            assertEquals(
                OrangeStreakStatus.ALREADY_FINALIZED,
                repeated.status
            )

            // Pastikan tidak ada jadwal palsu yang dibuat.
            assertTrue(
                database.prayerScheduleDao()
                    .getByProfileAndDate(
                        profileId,
                        date.toString()
                    ).isEmpty()
            )
        }

    // TEST 2: Hari yang belum pasti berakhir.

    @Test
    fun recentMissingDayIsNotFinalized(): Unit =
        runBlocking {

            seedState()

            val result = useCase(
                date.plusDays(1)
            ).evaluateLocalMissedDay(
                profileId,
                date,
                preferencesRepository
                    .getUdzurHistory(profileId)
            )

            assertNull(result)
            assertPreserved()
        }

    // TEST 3: Terdapat check-in tetapi jadwal hilang.

    @Test
    fun missingScheduleWithCheckInDefersRecovery(): Unit =
        runBlocking {

            seedState()

            val time = timestamp(date, 12)

            assertTrue(
                prayerRepository.recordCheckIn(
                    PrayerCheckInEntity(
                        profileId = profileId,
                        prayerDate = date.toString(),
                        prayerType = PrayerType.DZUHUR.name,
                        scheduledAtMillis = time,
                        checkedInAtMillis = time + 60_000L,
                        zoneId = zone.id,
                        isOnTime = true,
                        updatedAtMillis = time + 60_000L
                    )
                )
            )

            val result = useCase().evaluateLocalMissedDay(
                profileId,
                date,
                preferencesRepository
                    .getUdzurHistory(profileId)
            )

            assertNull(result)
            assertPreserved()
        }

    // TEST 4: Periode Udzur mungkin bersinggungan.

    @Test
    fun possibleUdzurPeriodPreventsReset(): Unit =
        runBlocking {

            seedState()

            preferencesRepository.setUdzurActive(
                profileId = profileId,
                active = true,
                timestampMillis = timestamp(date, 12)
            )

            preferencesRepository.setUdzurActive(
                profileId = profileId,
                active = false,
                timestampMillis =
                    timestamp(date.plusDays(1), 12)
            )

            val result = useCase().evaluateLocalMissedDay(
                profileId,
                date,
                preferencesRepository
                    .getUdzurHistory(profileId)
            )

            assertNull(result)
            assertPreserved()
        }

    // TEST 5: Akun cloud tidak memakai fallback lokal.

    @Test
    fun cloudProfileCannotUseLocalFallback(): Unit =
        runBlocking {

            val cloudProfile = "firebase_test_uid"

            seedState(cloudProfile)

            val result = useCase().evaluateLocalMissedDay(
                cloudProfile,
                date,
                preferencesRepository
                    .getUdzurHistory(cloudProfile)
            )

            assertNull(result)
            assertPreserved(cloudProfile)
        }

    // TEST 6: Jadwal parsial tidak dianggap hari kosong.

    @Test
    fun partiallyStoredScheduleDoesNotResetStreak(): Unit =
        runBlocking {

            seedState()

            val time = timestamp(date, 5)

            database.prayerScheduleDao().upsertAll(
                listOf(
                    PrayerScheduleEntity(
                        profileId = profileId,
                        prayerDate = date.toString(),
                        prayerType = PrayerType.SUBUH.name,
                        scheduledAtMillis = time,
                        zoneId = zone.id,
                        locationKey = "partial-schedule",
                        calculatedAtMillis = time
                    )
                )
            )

            val result = useCase().evaluateLocalMissedDay(
                profileId,
                date,
                preferencesRepository
                    .getUdzurHistory(profileId)
            )

            assertNull(result)
            assertPreserved()
        }

    // TEST 7: Recovery melewati gap beberapa hari.

    @Test
    fun coordinatorRecoversSeveralMissingDays(): Unit =
        runBlocking {

            seedState()

            // Pengguna membuka kembali aplikasi
            // setelah beberapa hari tidak menggunakannya.
            val timeline = PrayerTimeCalculator.timeline(
                jakarta,
                date.plusDays(4)
            )

            PrayerScheduleStore(prayerRepository).save(
                profileId,
                timeline
            )

            val coordinator = WorshipCoordinator(
                database = database,
                preferencesRepository =
                    preferencesRepository,
                clock = clockAt(date.plusDays(5))
            )

            val refresh = coordinator.refreshStreaks(
                profileId = profileId,
                currentZone = zone
            )

            assertFalse(refresh.hasFailure)

            val attempt = refresh.orange

            assertTrue(
                attempt is WorshipRefreshAttempt.Completed
            )

            val result =
                (attempt as WorshipRefreshAttempt.Completed)
                    .result

            assertEquals(5, result.finalizedDays)

            assertEquals(
                OrangeStreakRecoveryStatus.UP_TO_DATE,
                result.status
            )

            val saved =
                streakRepository.getState(profileId)

            assertEquals(0, saved.dailyOrangeStreak)

            assertEquals(
                date.plusDays(4).toString(),
                saved.lastFinalizedPrayerDate
            )

            // Refresh ulang tidak boleh menambah finalisasi.
            val repeated = coordinator.refreshStreaks(
                profileId = profileId,
                currentZone = zone
            )

            assertFalse(repeated.hasFailure)

            assertEquals(
                date.plusDays(4).toString(),
                streakRepository.getState(profileId)
                    .lastFinalizedPrayerDate
            )
        }
}