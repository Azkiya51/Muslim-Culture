package lat.pam.muslimculture.domain.worship

import android.content.Context
import androidx.datastore.preferences.core.PreferenceDataStoreFactory
import androidx.room.Room
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry

import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.CoroutineStart
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.cancelAndJoin
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withTimeout
import kotlinx.coroutines.withTimeoutOrNull

import lat.pam.muslimculture.data.local.database.MuslimCultureDatabase
import lat.pam.muslimculture.data.local.entity.PrayerScheduleEntity
import lat.pam.muslimculture.data.local.preferences.PreferencesRepository
import lat.pam.muslimculture.data.model.PrayerType
import lat.pam.muslimculture.data.repository.PrayerRepository
import lat.pam.muslimculture.data.repository.StreakRepository

import lat.pam.muslimculture.domain.checkin.CheckInResult
import lat.pam.muslimculture.domain.safar.JamaCheckInStatus
import lat.pam.muslimculture.domain.safar.JamaPair
import lat.pam.muslimculture.domain.safar.JamaType

import org.junit.After
import org.junit.Assert.*
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith

import java.io.File
import java.time.Clock
import java.time.LocalDate
import java.time.LocalTime
import java.time.ZoneId
import java.time.ZoneOffset
import java.util.UUID

@RunWith(AndroidJUnit4::class)
class WorshipCoordinatorTest {

    private lateinit var context: Context

    private lateinit var database: MuslimCultureDatabase

    private lateinit var prayerRepository: PrayerRepository

    private lateinit var streakRepository: StreakRepository

    private lateinit var preferencesRepository:
            PreferencesRepository

    private lateinit var databaseName: String

    private lateinit var preferencesFile: File

    private lateinit var dataStoreJob: Job

    private val profileId = "worship_test_user"

    private val locationKey = "test-location"

    private val prayerDate =
        LocalDate.of(2026, 12, 23)

    private val zone =
        ZoneId.of("Asia/Jakarta")

    private val prayerTimes = listOf(

        PrayerType.SUBUH to LocalTime.of(4, 30),

        PrayerType.DZUHUR to LocalTime.of(12, 0),

        PrayerType.ASHAR to LocalTime.of(15, 0),

        PrayerType.MAGHRIB to LocalTime.of(18, 0),

        PrayerType.ISYA to LocalTime.of(19, 0)
    )

    // ==================================================
    // SETUP DATABASE DAN DATASTORE
    // ==================================================

    @Before
    fun setUp(): Unit = runBlocking {

        context = InstrumentationRegistry
            .getInstrumentation()
            .targetContext

        val id = UUID.randomUUID().toString()

        databaseName = "worship_$id.db"

        preferencesFile = File(
            context.cacheDir,
            "worship_$id.preferences_pb"
        )

        database = Room.databaseBuilder(

            context,

            MuslimCultureDatabase::class.java,

            databaseName

        ).build()

        prayerRepository =
            PrayerRepository(database)

        streakRepository =
            StreakRepository(database)

        dataStoreJob = SupervisorJob()

        val dataStore =
            PreferenceDataStoreFactory.create(

                scope = CoroutineScope(
                    Dispatchers.IO + dataStoreJob
                ),

                produceFile = {
                    preferencesFile
                }
            )

        preferencesRepository =
            PreferencesRepository(dataStore)

        seedSchedules(prayerDate)

        seedSchedules(prayerDate.plusDays(1))
    }

    @After
    fun tearDown(): Unit = runBlocking {

        database.close()

        dataStoreJob.cancelAndJoin()

        context.deleteDatabase(databaseName)

        preferencesFile.delete()
    }

    // ==================================================
    // TEST HELPERS
    // ==================================================

    private fun timestamp(

        date: LocalDate,

        time: LocalTime

    ): Long {

        return date.atTime(time)
            .atZone(zone)
            .toInstant()
            .toEpochMilli()
    }

    private fun coordinator(

        hour: Int,

        minute: Int,

        date: LocalDate = prayerDate

    ): WorshipCoordinator {

        val instant = date

            .atTime(hour, minute)

            .atZone(zone)

            .toInstant()

        return WorshipCoordinator(

            database = database,

            preferencesRepository =
                preferencesRepository,

            clock = Clock.fixed(
                instant,
                ZoneOffset.UTC
            )
        )
    }

    private suspend fun seedSchedules(
        date: LocalDate
    ) {

        val schedules = prayerTimes.map {
                (type, time) ->

            PrayerScheduleEntity(

                profileId = profileId,

                prayerDate = date.toString(),

                prayerType = type.name,

                scheduledAtMillis =
                    timestamp(date, time),

                zoneId = zone.id,

                locationKey = locationKey,

                calculatedAtMillis =
                    timestamp(date, LocalTime.MIDNIGHT),

                sunriseMillis = if (type == PrayerType.SUBUH) {
                    timestamp(date, LocalTime.of(5, 45))
                } else {
                    null
                }
            )
        }

        prayerRepository.saveSchedules(schedules)
    }

    private fun recoveryContext() =
        WorshipRecoveryContext(

            firstTrackedDate = prayerDate,

            currentZone = zone,

            resolveLocationKey = {
                locationKey
            }
        )

    private suspend fun checkIn(

        type: PrayerType,

        hour: Int,

        minute: Int,

        date: LocalDate = prayerDate,

        recovery: WorshipRecoveryContext? = null

    ): WorshipActionResult<CheckInResult> {

        return coordinator(
            hour,
            minute,
            date
        ).checkIn(

            profileId = profileId,

            prayerDate = date,

            prayerType = type,

            locationKey = locationKey,

            isCongregation = false,

            recoveryContext = recovery
        )
    }

    // ==================================================
    // TEST 1: CHECK-IN + API BIRU + DUPLIKASI
    // ==================================================

    @Test
    fun checkInUpdatesBlueAndRejectsDuplicate():
            Unit = runBlocking {

        val first = checkIn(
            PrayerType.DZUHUR,
            12,
            10
        )

        assertEquals(
            CheckInResult.SUCCESS,
            first.result
        )

        assertNotNull(first.streakRefresh)

        assertFalse(
            first.streakRefresh!!.hasFailure
        )

        assertEquals(
            WorshipRefreshAttempt.NotRequested,
            first.streakRefresh!!.orange
        )

        assertEquals(
            1,
            streakRepository.getState(profileId)
                .onTimeBlueStreak
        )

        val duplicate = checkIn(
            PrayerType.DZUHUR,
            12,
            15
        )

        assertEquals(
            CheckInResult.ALREADY_CHECKED_IN,
            duplicate.result
        )

        assertNull(duplicate.streakRefresh)

        assertEquals(
            1,
            prayerRepository
                .getAllCheckIns(profileId)
                .size
        )

        assertEquals(
            1,
            streakRepository.getState(profileId)
                .onTimeBlueStreak
        )
    }

    // ==================================================
    // TEST 2: CHECK-IN TERLALU AWAL
    // ==================================================

    @Test
    fun earlyCheckInDoesNotUpdateStreak():
            Unit = runBlocking {

        val result = checkIn(
            PrayerType.DZUHUR,
            11,
            50
        )

        assertEquals(
            CheckInResult.TOO_EARLY,
            result.result
        )

        assertNull(result.streakRefresh)

        assertTrue(
            prayerRepository
                .getAllCheckIns(profileId)
                .isEmpty()
        )

        assertEquals(
            0,
            streakRepository.getState(profileId)
                .onTimeBlueStreak
        )
    }

    // ==================================================
    // TEST 3: JAMA' TAQDIM DAN API BIRU
    // ==================================================

    @Test
    fun successfulJamaUpdatesBothPrayersAndBlue():
            Unit = runBlocking {

        val coordinator = coordinator(12, 10)

        coordinator.setSafarActive(
            profileId,
            true
        )

        val preview = coordinator.previewJama(

            profileId = profileId,

            prayerDate = prayerDate,

            pair = JamaPair.DZUHUR_ASHAR,

            locationKey = locationKey
        )

        assertEquals(
            JamaCheckInStatus.PREVIEW_READY,
            preview.status
        )

        assertEquals(
            JamaType.TAQDIM,
            preview.jamaType
        )

        val result = coordinator.checkInJama(

            profileId = profileId,

            prayerDate = prayerDate,

            pair = JamaPair.DZUHUR_ASHAR,

            locationKey = locationKey,

            expectedJamaType = JamaType.TAQDIM
        )

        assertEquals(
            JamaCheckInStatus.SUCCESS,
            result.result.status
        )

        assertNotNull(result.streakRefresh)

        assertFalse(
            result.streakRefresh!!.hasFailure
        )

        val saved = prayerRepository
            .getAllCheckIns(profileId)

        assertEquals(2, saved.size)

        assertTrue(
            saved.all {
                it.jamaType == JamaType.TAQDIM.name
            }
        )

        // Hanya Dzuhur yang berada pada jendela
        // On-Time 0-30 menit.
        assertEquals(
            1,
            streakRepository.getState(profileId)
                .onTimeBlueStreak
        )
    }

    // ==================================================
    // TEST 4: JENIS JAMA' BERUBAH
    // ==================================================

    @Test
    fun changedJamaTypeRequiresNewConfirmation():
            Unit = runBlocking {

        coordinator(12, 10)
            .setSafarActive(profileId, true)

        val initialPreview =
            coordinator(12, 10).previewJama(

                profileId,

                prayerDate,

                JamaPair.DZUHUR_ASHAR,

                locationKey
            )

        assertEquals(
            JamaType.TAQDIM,
            initialPreview.jamaType
        )

        // Pengguna baru menekan konfirmasi
        // setelah memasuki waktu Ashar.
        val result =
            coordinator(15, 10).checkInJama(

                profileId = profileId,

                prayerDate = prayerDate,

                pair = JamaPair.DZUHUR_ASHAR,

                locationKey = locationKey,

                expectedJamaType = JamaType.TAQDIM
            )

        assertEquals(
            JamaCheckInStatus.JAMA_TYPE_CHANGED,
            result.result.status
        )

        assertEquals(
            JamaType.TAKHIR,
            result.result.jamaType
        )

        assertNull(result.streakRefresh)

        assertTrue(
            prayerRepository
                .getAllCheckIns(profileId)
                .isEmpty()
        )
    }

    // ==================================================
    // TEST 5: MODE SAFAR DINONAKTIFKAN
    // ==================================================

    @Test
    fun inactiveSafarRejectsJamaAfterPreview():
            Unit = runBlocking {

        val coordinator = coordinator(12, 10)

        coordinator.setSafarActive(
            profileId,
            true
        )

        val preview = coordinator.previewJama(

            profileId,

            prayerDate,

            JamaPair.DZUHUR_ASHAR,

            locationKey
        )

        assertEquals(
            JamaCheckInStatus.PREVIEW_READY,
            preview.status
        )

        coordinator.setSafarActive(
            profileId,
            false
        )

        val result = coordinator.checkInJama(

            profileId = profileId,

            prayerDate = prayerDate,

            pair = JamaPair.DZUHUR_ASHAR,

            locationKey = locationKey,

            expectedJamaType = JamaType.TAQDIM
        )

        assertEquals(
            JamaCheckInStatus.SAFAR_INACTIVE,
            result.result.status
        )

        assertNull(result.streakRefresh)

        assertTrue(
            prayerRepository
                .getAllCheckIns(profileId)
                .isEmpty()
        )
    }

    // ==================================================
    // TEST 6: UDZUR MEMBEKUKAN STREAK
    // ==================================================

    @Test
    fun udzurFreezesStreakAndResumesAfterDeactivation():
            Unit = runBlocking {

        streakRepository.updateState(profileId) {
            it.copy(

                dailyOrangeStreak = 4,

                lastFinalizedPrayerDate =
                    prayerDate.minusDays(1)
                        .toString()
            )
        }

        coordinator(11, 50)
            .setUdzurActive(
                profileId,
                true
            )

        val frozenCheckIn = checkIn(
            PrayerType.DZUHUR,
            12,
            10
        )

        assertEquals(
            CheckInResult.SUCCESS,
            frozenCheckIn.result
        )

        assertEquals(
            0,
            streakRepository.getState(profileId)
                .onTimeBlueStreak
        )

        assertEquals(
            4,
            streakRepository.getState(profileId)
                .dailyOrangeStreak
        )

        coordinator(14, 0)
            .setUdzurActive(
                profileId,
                false
            )

        // Check-in selama Udzur tidak dihitung
        // menjadi Api Biru setelah mode nonaktif.
        assertEquals(
            0,
            streakRepository.getState(profileId)
                .onTimeBlueStreak
        )

        val normalCheckIn = checkIn(
            PrayerType.ASHAR,
            15,
            10
        )

        assertEquals(
            CheckInResult.SUCCESS,
            normalCheckIn.result
        )

        assertEquals(
            1,
            streakRepository.getState(profileId)
                .onTimeBlueStreak
        )

        // Recovery setelah hari ibadah berakhir.
        coordinator(
            6,
            0,
            prayerDate.plusDays(1)
        ).refreshStreaks(

            profileId,

            recoveryContext()
        )

        val finalState =
            streakRepository.getState(profileId)

        assertEquals(
            4,
            finalState.dailyOrangeStreak
        )

        assertEquals(
            prayerDate.toString(),
            finalState.lastFinalizedPrayerDate
        )
    }

    // ==================================================
    // TEST 7: API ORANYE + PERGANTIAN HARI
    // ==================================================

    @Test
    fun completeDayIncreasesOrangeOnlyOnce():
            Unit = runBlocking {

        for ((type, time) in prayerTimes) {

            val result = checkIn(

                type,

                time.hour,

                time.minute
            )

            assertEquals(
                CheckInResult.SUCCESS,
                result.result
            )
        }

        // Hari ibadah belum selesai.
        assertEquals(
            0,
            streakRepository.getState(profileId)
                .dailyOrangeStreak
        )

        assertEquals(
            5,
            streakRepository.getState(profileId)
                .onTimeBlueStreak
        )

        val tomorrow = prayerDate.plusDays(1)

        // Sudah berganti tanggal kalender,
        // tetapi belum memasuki Subuh esok.
        coordinator(
            4,
            0,
            tomorrow
        ).refreshStreaks(

            profileId,
            recoveryContext()
        )

        assertEquals(
            0,
            streakRepository.getState(profileId)
                .dailyOrangeStreak
        )

        val nextCoordinator =
            coordinator(5, 0, tomorrow)

        nextCoordinator.refreshStreaks(

            profileId,
            recoveryContext()
        )

        assertEquals(
            1,
            streakRepository.getState(profileId)
                .dailyOrangeStreak
        )

        // Recovery berulang tidak menggandakan streak.
        nextCoordinator.refreshStreaks(

            profileId,
            recoveryContext()
        )

        assertEquals(
            1,
            streakRepository.getState(profileId)
                .dailyOrangeStreak
        )
    }

    // ==================================================
    // TEST 8: GAGAL REFRESH TIDAK MENGHAPUS CHECK-IN
    // ==================================================

    @Test
    fun refreshFailurePreservesSuccessfulCheckIn():
            Unit = runBlocking {

        val tomorrow = prayerDate.plusDays(1)

        val brokenRecovery =
            WorshipRecoveryContext(

                firstTrackedDate = prayerDate,

                currentZone = zone,

                resolveLocationKey = {
                    error("Simulasi kegagalan recovery")
                }
            )

        val result = checkIn(

            type = PrayerType.DZUHUR,

            hour = 12,

            minute = 10,

            date = tomorrow,

            recovery = brokenRecovery
        )

        assertEquals(
            CheckInResult.SUCCESS,
            result.result
        )

        assertNotNull(result.streakRefresh)

        assertTrue(
            result.streakRefresh!!.hasFailure
        )

        assertTrue(
            result.streakRefresh!!.orange
                    is WorshipRefreshAttempt.Failed
        )

        assertEquals(
            1,
            prayerRepository
                .getAllCheckIns(profileId)
                .size
        )

        assertEquals(
            1,
            streakRepository.getState(profileId)
                .onTimeBlueStreak
        )

        // Recovery dapat dicoba kembali.
        val retry =
            coordinator(12, 15, tomorrow)
                .refreshStreaks(
                    profileId,
                    recoveryContext()
                )

        assertFalse(retry.hasFailure)

        assertEquals(
            1,
            prayerRepository
                .getAllCheckIns(profileId)
                .size
        )
    }

    // ==================================================
    // TEST 9: CHECK-IN BERSAMAAN
    // ==================================================

    @Test
    fun concurrentCheckInsDoNotDuplicateData():
            Unit = runBlocking {

        val results = listOf(

            async(Dispatchers.Default) {

                checkIn(
                    PrayerType.DZUHUR,
                    12,
                    10
                )
            },

            async(Dispatchers.Default) {

                checkIn(
                    PrayerType.DZUHUR,
                    12,
                    10
                )
            }

        ).awaitAll()

        assertEquals(

            1,

            results.count {
                it.result == CheckInResult.SUCCESS
            }
        )

        assertEquals(

            1,

            results.count {
                it.result ==
                        CheckInResult.ALREADY_CHECKED_IN
            }
        )

        assertEquals(

            1,

            prayerRepository
                .getAllCheckIns(profileId)
                .size
        )

        assertEquals(
            1,
            streakRepository.getState(profileId)
                .onTimeBlueStreak
        )
    }

    // ==================================================
    // TEST 10: MUTEX MENAHAN PERUBAHAN MODE
    // ==================================================

    @Test
    fun modeChangeWaitsForRunningRecovery():
            Unit = runBlocking {

        withTimeout(30_000L) {

            val recoveryEntered =
                CompletableDeferred<Unit>()

            val allowRecovery =
                CompletableDeferred<Unit>()

            val tomorrow = prayerDate.plusDays(1)

            val context =
                WorshipRecoveryContext(

                    firstTrackedDate = prayerDate,

                    currentZone = zone,

                    resolveLocationKey = {

                        recoveryEntered.complete(Unit)

                        allowRecovery.await()

                        locationKey
                    }
                )

            val refresh = async {

                coordinator(6, 0, tomorrow)
                    .refreshStreaks(
                        profileId,
                        context
                    )
            }

            recoveryEntered.await()

            val change = async(
                start = CoroutineStart.UNDISPATCHED
            ) {

                // Instance coordinator berbeda,
                // tetapi memiliki mutex bersama.
                coordinator(6, 0, tomorrow)
                    .setSafarActive(
                        profileId,
                        true
                    )
            }

            try {

                val completedWhileLocked =
                    withTimeoutOrNull(1_000L) {

                        change.await()

                        true
                    }

                assertNull(completedWhileLocked)

                assertFalse(
                    preferencesRepository
                        .observePreferences(profileId)
                        .first()
                        .isSafarActive
                )

            } finally {

                allowRecovery.complete(Unit)
            }

            assertFalse(
                refresh.await().hasFailure
            )

            change.await()

            assertTrue(
                preferencesRepository
                    .observePreferences(profileId)
                    .first()
                    .isSafarActive
            )
        }
    }
}