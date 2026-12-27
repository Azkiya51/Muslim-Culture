package lat.pam.muslimculture.domain.worship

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
import lat.pam.muslimculture.data.local.preferences.PreferencesRepository
import lat.pam.muslimculture.data.model.PrayerType
import lat.pam.muslimculture.data.model.UserLocation
import lat.pam.muslimculture.data.repository.PrayerRepository
import lat.pam.muslimculture.data.repository.StreakRepository

import lat.pam.muslimculture.domain.checkin.CheckInResult
import lat.pam.muslimculture.domain.prayer.PrayerScheduleStore
import lat.pam.muslimculture.domain.prayer.PrayerTimeCalculator
import lat.pam.muslimculture.domain.streak.OrangeStreakDayWindowResolver
import lat.pam.muslimculture.domain.streak.OrangeStreakRecoveryResult
import lat.pam.muslimculture.domain.streak.OrangeStreakRecoveryStatus
import lat.pam.muslimculture.domain.streak.OrangeStreakStatus
import lat.pam.muslimculture.domain.streak.OrangeStreakUseCase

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
class CrossLocationWorshipRecoveryTest {

    private lateinit var database: MuslimCultureDatabase

    private lateinit var preferencesRepository:
        PreferencesRepository

    private lateinit var streakRepository:
        StreakRepository

    private lateinit var store:
        PrayerScheduleStore

    private lateinit var dataStoreJob: Job
    private lateinit var preferencesFile: File

    private val profileId = "cross_location_worship"

    private val date = LocalDate.of(2026, 12, 27)

    private val jakarta = UserLocation(
        -6.17,
        106.82,
        "Asia/Jakarta"
    )

    private val makassar = UserLocation(
        -5.14,
        119.43,
        "Asia/Makassar"
    )

    private val jakartaZone =
        ZoneId.of("Asia/Jakarta")

    private val makassarZone =
        ZoneId.of("Asia/Makassar")

    private val original = PrayerTimeCalculator.timeline(
        jakarta,
        date
    )

    private val moved = PrayerTimeCalculator.timeline(
        makassar,
        date.plusDays(1)
    )

    // ==================================================
    // SETUP
    // ==================================================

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

        store = PrayerScheduleStore(
            PrayerRepository(database)
        )

        preferencesFile = File(
            context.cacheDir,
            "cross_location_${UUID.randomUUID()}.preferences_pb"
        )

        dataStoreJob = SupervisorJob()

        val dataStore = PreferenceDataStoreFactory.create(
            scope = CoroutineScope(
                Dispatchers.IO + dataStoreJob
            ),
            produceFile = {
                preferencesFile
            }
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

    // ==================================================
    // HELPERS
    // ==================================================

    private fun clockAt(millis: Long): Clock {

        return Clock.fixed(
            Instant.ofEpochMilli(millis),
            ZoneOffset.UTC
        )
    }

    private fun coordinatorAt(millis: Long) =
        WorshipCoordinator(
            database = database,
            preferencesRepository = preferencesRepository,
            clock = clockAt(millis)
        )

    private fun prayerStart(type: PrayerType): Long {

        return original.today.prayers.first {
            it.type == type
        }.timeMillis
    }

    private fun movedSubuh(): Long {

        return moved.today.prayers.first {
            it.type == PrayerType.SUBUH
        }.timeMillis
    }

    private fun originalNextSubuh(): Long {

        return original.tomorrow.prayers.first {
            it.type == PrayerType.SUBUH
        }.timeMillis
    }

    private suspend fun seedOriginalSchedule() {

        store.save(
            profileId,
            original
        )
    }

    private suspend fun moveToMakassar() {

        store.save(
            profileId,
            moved
        )
    }

    private suspend fun checkIn(
        type: PrayerType,
        millis: Long = prayerStart(type) + 60_000L
    ): WorshipActionResult<CheckInResult> {

        return coordinatorAt(millis).checkIn(
            profileId = profileId,
            prayerDate = date,
            prayerType = type,
            locationKey = original.locationKey,
            isCongregation = false,
            currentZone = jakartaZone
        )
    }

    private suspend fun completeFivePrayers() {

        for (prayer in original.today.prayers) {

            val result = checkIn(prayer.type)

            assertEquals(
                CheckInResult.SUCCESS,
                result.result
            )
        }
    }

    private suspend fun seedExistingStreak(
        count: Int
    ) {

        streakRepository.updateState(profileId) {

            it.copy(
                dailyOrangeStreak = count,
                lastFinalizedPrayerDate =
                    date.minusDays(1).toString()
            )
        }
    }

    private fun completedOrange(
        refresh: WorshipStreakRefreshResult
    ): OrangeStreakRecoveryResult {

        assertFalse(refresh.hasFailure)

        val attempt = refresh.orange

        assertTrue(
            "Expected Completed, actual: $attempt",
            attempt is WorshipRefreshAttempt.Completed
        )

        return (
            attempt as WorshipRefreshAttempt.Completed
        ).result
    }

    // ==================================================
    // TEST 1: PINDAH ZONA WAKTU DAN IDEMPOTENSI
    // ==================================================

    @Test
    fun crossZoneRecoveryUsesActualNextSubuh(): Unit =
        runBlocking {

            seedOriginalSchedule()
            completeFivePrayers()
            moveToMakassar()

            val beforeSubuh = coordinatorAt(
                movedSubuh() - 1L
            ).refreshStreaks(
                profileId = profileId,
                currentZone = makassarZone
            )

            assertEquals(
                OrangeStreakRecoveryStatus.WAITING_FOR_DAY_END,
                completedOrange(beforeSubuh).status
            )

            assertEquals(
                0,
                streakRepository.getState(profileId)
                    .dailyOrangeStreak
            )

            val afterSubuh = coordinatorAt(
                movedSubuh()
            ).refreshStreaks(
                profileId = profileId,
                currentZone = makassarZone
            )

            val recovery = completedOrange(afterSubuh)

            assertEquals(1, recovery.finalizedDays)
            assertEquals(1, recovery.state.count)

            val saved = streakRepository.getState(profileId)

            assertEquals(1, saved.dailyOrangeStreak)
            assertEquals(5, saved.onTimeBlueStreak)

            assertEquals(
                date.toString(),
                saved.lastFinalizedPrayerDate
            )

            // Refresh berulang tidak menambah streak.
            val repeated = coordinatorAt(
                movedSubuh() + 60_000L
            ).refreshStreaks(
                profileId = profileId,
                currentZone = makassarZone
            )

            assertFalse(repeated.hasFailure)

            val finalState =
                streakRepository.getState(profileId)

            assertEquals(1, finalState.dailyOrangeStreak)
            assertEquals(5, finalState.onTimeBlueStreak)
        }

    // ==================================================
    // TEST 2: PERUBAHAN KECIL GPS
    // ==================================================

    @Test
    fun gpsChangeDoesNotBlockFinalization(): Unit =
        runBlocking {

            seedOriginalSchedule()
            completeFivePrayers()

            val updatedLocation = UserLocation(
                -6.1701,
                106.8201,
                "Asia/Jakarta"
            )

            val updatedTimeline =
                PrayerTimeCalculator.timeline(
                    updatedLocation,
                    date.plusDays(1)
                )

            assertNotEquals(
                original.locationKey,
                updatedTimeline.locationKey
            )

            store.save(profileId, updatedTimeline)

            val newSubuh =
                updatedTimeline.today.prayers.first {
                    it.type == PrayerType.SUBUH
                }.timeMillis

            val refresh = coordinatorAt(
                newSubuh
            ).refreshStreaks(
                profileId = profileId,
                currentZone = jakartaZone
            )

            assertEquals(
                1,
                completedOrange(refresh).finalizedDays
            )

            assertEquals(
                1,
                streakRepository.getState(profileId)
                    .dailyOrangeStreak
            )
        }

    // ==================================================
    // TEST 3: SHALAT TIDAK LENGKAP
    // ==================================================

    @Test
    fun incompleteDayResetsAfterActualNextSubuh(): Unit =
        runBlocking {

            seedOriginalSchedule()
            seedExistingStreak(3)

            assertEquals(
                CheckInResult.SUCCESS,
                checkIn(PrayerType.SUBUH).result
            )

            moveToMakassar()

            val refresh = coordinatorAt(
                movedSubuh()
            ).refreshStreaks(
                profileId = profileId,
                currentZone = makassarZone
            )

            val recovery = completedOrange(refresh)

            assertEquals(1, recovery.finalizedDays)

            val saved = streakRepository.getState(profileId)

            assertEquals(0, saved.dailyOrangeStreak)
            assertEquals(1, saved.onTimeBlueStreak)

            assertEquals(
                date.toString(),
                saved.lastFinalizedPrayerDate
            )
        }

    // ==================================================
    // TEST 4: UDZUR LINTAS LOKASI
    // ==================================================

    @Test
    fun udzurPreservesStreakAcrossTimeZones(): Unit =
        runBlocking {

            seedOriginalSchedule()
            seedExistingStreak(4)

            val activated = coordinatorAt(
                prayerStart(PrayerType.DZUHUR)
            ).setUdzurActive(
                profileId = profileId,
                active = true,
                currentZone = jakartaZone
            )

            assertEquals(
                OrangeStreakRecoveryStatus.UDZUR_ACTIVE,
                completedOrange(activated).status
            )

            moveToMakassar()

            val resumed = coordinatorAt(
                movedSubuh() + 60_000L
            ).setUdzurActive(
                profileId = profileId,
                active = false,
                currentZone = makassarZone
            )

            assertEquals(
                1,
                completedOrange(resumed).finalizedDays
            )

            val saved = streakRepository.getState(profileId)

            assertEquals(4, saved.dailyOrangeStreak)

            assertEquals(
                date.toString(),
                saved.lastFinalizedPrayerDate
            )
        }

    // ==================================================
    // TEST 5: KONTEKS HISTORIS SUDAH BERUBAH
    // ==================================================

    @Test
    fun staleDayWindowCannotMutateStreak(): Unit =
        runBlocking {

            seedOriginalSchedule()
            seedExistingStreak(4)
            completeFivePrayers()

            val staleWindow = requireNotNull(
                OrangeStreakDayWindowResolver(database)
                    .resolve(profileId, date)
            )

            moveToMakassar()

            val evaluation = OrangeStreakUseCase(
                database,
                clockAt(
                    maxOf(
                        movedSubuh(),
                        originalNextSubuh()
                    ) + 60_000L
                )
            ).evaluateDay(
                profileId = profileId,
                prayerDate = date,
                locationKey = original.locationKey,
                freezeDay = false,
                dayWindow = staleWindow
            )

            assertEquals(
                OrangeStreakStatus.INVALID_DAY_WINDOW,
                evaluation.status
            )

            val saved = streakRepository.getState(profileId)

            assertEquals(4, saved.dailyOrangeStreak)

            assertEquals(
                date.minusDays(1).toString(),
                saved.lastFinalizedPrayerDate
            )
        }

    // ==================================================
    // TEST 6: CHECK-IN DI LUAR WINDOW TERBARU
    // ==================================================

    @Test
    fun conflictingHistoricalCheckInDefersRecovery(): Unit =
        runBlocking {

            seedOriginalSchedule()
            seedExistingStreak(3)

            // Subuh Makassar lebih awal dalam timestamp
            // absolut dibandingkan Subuh Jakarta.
            val checkInTime = movedSubuh() + 60_000L

            assertTrue(
                checkInTime < originalNextSubuh()
            )

            // Check-in Isya masih sah menurut jadwal lama.
            val action = checkIn(
                PrayerType.ISYA,
                checkInTime
            )

            assertEquals(
                CheckInResult.SUCCESS,
                action.result
            )

            // Jadwal terbaru menunjukkan batas hari
            // yang berbeda. Jangan menebak atau reset.
            moveToMakassar()

            val refresh = coordinatorAt(
                originalNextSubuh() + 60_000L
            ).refreshStreaks(
                profileId = profileId,
                currentZone = makassarZone
            )

            val recovery = completedOrange(refresh)

            assertEquals(
                OrangeStreakRecoveryStatus.MISSING_OR_INVALID_SCHEDULE,
                recovery.status
            )

            assertEquals(0, recovery.finalizedDays)

            val saved = streakRepository.getState(profileId)

            assertEquals(3, saved.dailyOrangeStreak)

            assertEquals(
                date.minusDays(1).toString(),
                saved.lastFinalizedPrayerDate
            )
        }
}