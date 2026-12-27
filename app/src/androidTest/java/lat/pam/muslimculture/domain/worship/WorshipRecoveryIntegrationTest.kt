
package lat.pam.muslimculture.domain.worship

import android.content.Context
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
import lat.pam.muslimculture.domain.safar.JamaCheckInStatus
import lat.pam.muslimculture.domain.safar.JamaPair
import lat.pam.muslimculture.domain.safar.JamaType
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
class WorshipRecoveryIntegrationTest {

    private lateinit var context: Context
    private lateinit var database: MuslimCultureDatabase
    private lateinit var databaseName: String
    private lateinit var preferencesFile: File
    private lateinit var preferencesRepository: PreferencesRepository
    private lateinit var dataStoreJob: Job

    private val profileId = "worship_recovery_test"

    private val date = LocalDate.of(2026, 12, 27)

    private val zone = ZoneId.of("Asia/Jakarta")

    private val location = UserLocation(
        -6.17,
        106.82,
        zone.id
    )

    private val timeline = PrayerTimeCalculator.timeline(
        location,
        date
    )

    // ==================================================
    // SETUP DAN TEARDOWN
    // ==================================================

    @Before
    fun setUp() {
        context = InstrumentationRegistry
            .getInstrumentation()
            .targetContext

        val id = UUID.randomUUID().toString()

        databaseName = "recovery_integration_$id.db"

        preferencesFile = File(
            context.cacheDir,
            "recovery_integration_$id.preferences_pb"
        )

        database = openDatabase()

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

        context.deleteDatabase(databaseName)
        preferencesFile.delete()
    }

    // ==================================================
    // HELPERS
    // ==================================================

    private fun openDatabase() =
        Room.databaseBuilder(
            context,
            MuslimCultureDatabase::class.java,
            databaseName
        ).build()

    private fun coordinatorAt(
        millis: Long
    ) = WorshipCoordinator(
        database = database,
        preferencesRepository = preferencesRepository,
        clock = Clock.fixed(
            Instant.ofEpochMilli(millis),
            ZoneOffset.UTC
        )
    )

    private fun streakRepository() =
        StreakRepository(database)

    private suspend fun seedSchedules() {
        PrayerScheduleStore(
            PrayerRepository(database)
        ).save(
            profileId = profileId,
            timeline = timeline
        )
    }

    private fun prayerStart(
        type: PrayerType
    ): Long {
        return timeline.today.prayers
            .first { it.type == type }
            .timeMillis
    }

    private fun nextSubuh(): Long {
        return timeline.tomorrow.prayers
            .first { it.type == PrayerType.SUBUH }
            .timeMillis
    }

    private suspend fun checkIn(
        type: PrayerType
    ): WorshipActionResult<CheckInResult> {

        return coordinatorAt(
            prayerStart(type) + 60_000L
        ).checkIn(
            profileId = profileId,
            prayerDate = date,
            prayerType = type,
            locationKey = timeline.locationKey,
            isCongregation = false,
            currentZone = zone
        )
    }

    private fun completedOrange(
        refresh: WorshipStreakRefreshResult
    ): OrangeStreakRecoveryResult {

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
    // TEST 1: BELUM ADA RIWAYAT IBADAH
    // ==================================================

    @Test
    fun scheduleOnlyDoesNotStartOrangeTracking(): Unit =
        runBlocking {

            seedSchedules()

            val refresh = coordinatorAt(
                prayerStart(PrayerType.DZUHUR)
            ).refreshStreaks(
                profileId = profileId,
                currentZone = zone
            )

            assertFalse(refresh.hasFailure)

            assertEquals(
                WorshipRefreshAttempt.NotRequested,
                refresh.orange
            )

            val state = streakRepository()
                .getState(profileId)

            assertEquals(0, state.dailyOrangeStreak)
            assertNull(state.lastFinalizedPrayerDate)
        }

    // ==================================================
    // TEST 2: CHECK-IN PERTAMA
    // ==================================================

    @Test
    fun firstCheckInCreatesAutomaticRecoveryContext(): Unit =
        runBlocking {

            seedSchedules()

            val action = checkIn(PrayerType.SUBUH)

            assertEquals(
                CheckInResult.SUCCESS,
                action.result
            )

            val refresh = requireNotNull(
                action.streakRefresh
            )

            assertFalse(refresh.hasFailure)

            val orange = completedOrange(refresh)

            assertEquals(
                OrangeStreakRecoveryStatus.UP_TO_DATE,
                orange.status
            )

            assertEquals(0, orange.finalizedDays)

            val state = streakRepository()
                .getState(profileId)

            assertEquals(0, state.dailyOrangeStreak)
            assertEquals(1, state.onTimeBlueStreak)
            assertNull(state.lastFinalizedPrayerDate)

            // Check-in duplikat tidak menambah streak.
            val duplicate = checkIn(PrayerType.SUBUH)

            assertEquals(
                CheckInResult.ALREADY_CHECKED_IN,
                duplicate.result
            )

            assertNull(duplicate.streakRefresh)

            assertEquals(
                1,
                streakRepository()
                    .getState(profileId)
                    .onTimeBlueStreak
            )
        }

    // ==================================================
    // TEST 3: PERGANTIAN HARI DAN RESTART DATABASE
    // ==================================================

    @Test
    fun completedDayFinalizesOnlyAtNextSubuh(): Unit =
        runBlocking {

            seedSchedules()

            for (prayer in timeline.today.prayers) {

                assertEquals(
                    CheckInResult.SUCCESS,
                    checkIn(prayer.type).result
                )
            }

            assertEquals(
                5,
                streakRepository()
                    .getState(profileId)
                    .onTimeBlueStreak
            )

            val beforeSubuh = coordinatorAt(
                nextSubuh() - 1L
            ).refreshStreaks(
                profileId = profileId,
                currentZone = zone
            )

            assertEquals(
                OrangeStreakRecoveryStatus.WAITING_FOR_DAY_END,
                completedOrange(beforeSubuh).status
            )

            assertEquals(
                0,
                streakRepository()
                    .getState(profileId)
                    .dailyOrangeStreak
            )

            // Simulasikan database ditutup dan dibuka kembali.
            database.close()
            database = openDatabase()

            val recovered = coordinatorAt(
                nextSubuh()
            ).refreshStreaks(
                profileId = profileId,
                currentZone = zone
            )

            val orange = completedOrange(recovered)

            assertEquals(1, orange.finalizedDays)
            assertEquals(1, orange.state.count)

            val saved = streakRepository()
                .getState(profileId)

            assertEquals(1, saved.dailyOrangeStreak)
            assertEquals(5, saved.onTimeBlueStreak)

            assertEquals(
                date.toString(),
                saved.lastFinalizedPrayerDate
            )

            // Refresh ulang tidak boleh menambah Api Oranye.
            val repeated = coordinatorAt(
                nextSubuh() + 60_000L
            ).refreshStreaks(
                profileId = profileId,
                currentZone = zone
            )

            assertFalse(repeated.hasFailure)

            assertEquals(
                1,
                streakRepository()
                    .getState(profileId)
                    .dailyOrangeStreak
            )

            assertEquals(
                5,
                streakRepository()
                    .getState(profileId)
                    .onTimeBlueStreak
            )
        }

    // ==================================================
    // TEST 4: SHALAT TIDAK LENGKAP
    // ==================================================

    @Test
    fun incompleteDayResetsOrangeStreak(): Unit =
        runBlocking {

            seedSchedules()

            streakRepository().updateState(profileId) {

                it.copy(
                    dailyOrangeStreak = 3,
                    lastFinalizedPrayerDate =
                        date.minusDays(1).toString()
                )
            }

            assertEquals(
                CheckInResult.SUCCESS,
                checkIn(PrayerType.SUBUH).result
            )

            val refresh = coordinatorAt(
                nextSubuh()
            ).refreshStreaks(
                profileId = profileId,
                currentZone = zone
            )

            val orange = completedOrange(refresh)

            assertEquals(1, orange.finalizedDays)
            assertEquals(0, orange.state.count)

            val state = streakRepository()
                .getState(profileId)

            assertEquals(0, state.dailyOrangeStreak)

            assertEquals(
                date.toString(),
                state.lastFinalizedPrayerDate
            )
        }

    // ==================================================
    // TEST 5: JADWAL HISTORIS TIDAK LENGKAP
    // ==================================================

    @Test
    fun missingHistoricalScheduleDoesNotResetStreak(): Unit =
        runBlocking {

            seedSchedules()

            streakRepository().updateState(profileId) {

                it.copy(
                    dailyOrangeStreak = 4,
                    lastFinalizedPrayerDate =
                        date.toString()
                )
            }

            // Timeline hanya menyimpan kemarin,
            // hari ini, dan besok.
            val now = date.plusDays(2)
                .atTime(8, 0)
                .atZone(zone)
                .toInstant()
                .toEpochMilli()

            val refresh = coordinatorAt(now)
                .refreshStreaks(
                    profileId = profileId,
                    currentZone = zone
                )

            val orange = completedOrange(refresh)

            assertEquals(
                OrangeStreakRecoveryStatus.MISSING_DAY_CONTEXT,
                orange.status
            )

            assertEquals(0, orange.finalizedDays)

            assertEquals(
                date.plusDays(1),
                orange.nextPendingDate
            )

            val state = streakRepository()
                .getState(profileId)

            assertEquals(4, state.dailyOrangeStreak)

            assertEquals(
                date.toString(),
                state.lastFinalizedPrayerDate
            )
        }

    // ==================================================
    // TEST 6: INTEGRASI SAFAR DAN JAMA'
    // ==================================================

    @Test
    fun jamaUsesAutomaticRecoveryContext(): Unit =
        runBlocking {

            seedSchedules()

            val coordinator = coordinatorAt(
                prayerStart(PrayerType.DZUHUR) + 60_000L
            )

            coordinator.setSafarActive(
                profileId = profileId,
                active = true
            )

            val result = coordinator.checkInJama(
                profileId = profileId,
                prayerDate = date,
                pair = JamaPair.DZUHUR_ASHAR,
                locationKey = timeline.locationKey,
                expectedJamaType = JamaType.TAQDIM,
                currentZone = zone
            )

            assertEquals(
                JamaCheckInStatus.SUCCESS,
                result.result.status
            )

            val refresh = requireNotNull(
                result.streakRefresh
            )

            assertFalse(refresh.hasFailure)

            assertEquals(
                OrangeStreakRecoveryStatus.UP_TO_DATE,
                completedOrange(refresh).status
            )

            assertEquals(
                2,
                PrayerRepository(database)
                    .getCheckIns(
                        profileId,
                        date.toString()
                    ).size
            )

            assertEquals(
                1,
                streakRepository()
                    .getState(profileId)
                    .onTimeBlueStreak
            )
        }

    // ==================================================
    // TEST 7: INTEGRASI UDZUR
    // ==================================================

    @Test
    fun udzurPreservesOrangeWithAutomaticContext(): Unit =
        runBlocking {

            seedSchedules()

            streakRepository().updateState(profileId) {

                it.copy(
                    dailyOrangeStreak = 4,
                    lastFinalizedPrayerDate =
                        date.minusDays(1).toString()
                )
            }

            val activated = coordinatorAt(
                prayerStart(PrayerType.DZUHUR)
            ).setUdzurActive(
                profileId = profileId,
                active = true,
                currentZone = zone
            )

            assertEquals(
                OrangeStreakRecoveryStatus.UDZUR_ACTIVE,
                completedOrange(activated).status
            )

            val resumed = coordinatorAt(
                nextSubuh() + 60_000L
            ).setUdzurActive(
                profileId = profileId,
                active = false,
                currentZone = zone
            )

            val orange = completedOrange(resumed)

            assertEquals(1, orange.finalizedDays)

            assertEquals(
                4,
                streakRepository()
                    .getState(profileId)
                    .dailyOrangeStreak
            )

            assertEquals(
                date.toString(),
                streakRepository()
                    .getState(profileId)
                    .lastFinalizedPrayerDate
            )
        }
}
