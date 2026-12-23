package lat.pam.muslimculture.domain.streak

import android.content.Context
import androidx.room.Room
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.runBlocking
import lat.pam.muslimculture.data.local.database.MuslimCultureDatabase
import lat.pam.muslimculture.data.local.entity.PrayerCheckInEntity
import lat.pam.muslimculture.data.local.entity.PrayerScheduleEntity
import lat.pam.muslimculture.data.model.PrayerType
import lat.pam.muslimculture.data.repository.PrayerRepository
import lat.pam.muslimculture.data.repository.StreakRepository
import org.junit.After
import org.junit.Assert.*
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import java.time.Clock
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneId
import java.time.ZoneOffset
import java.util.UUID

@RunWith(AndroidJUnit4::class)
class OrangeStreakUseCaseTest {

    private lateinit var context: Context
    private lateinit var database: MuslimCultureDatabase
    private lateinit var databaseName: String

    private val profileId = "mc08_test_user"
    private val locationKey = "test_location"

    private val zone = ZoneId.of("Asia/Jakarta")

    private val prayerDate =
        LocalDate.of(2026, 12, 23)

    @Before
    fun setup() {

        context = InstrumentationRegistry
            .getInstrumentation()
            .targetContext

        databaseName = "mc08_test_${UUID.randomUUID()}.db"
        database = openDatabase()
    }

    @After
    fun tearDown() {

        database.close()
        context.deleteDatabase(databaseName)
    }

    private fun openDatabase(): MuslimCultureDatabase {

        return Room.databaseBuilder(
            context,
            MuslimCultureDatabase::class.java,
            databaseName
        ).build()
    }

    private fun reopenDatabase() {

        database.close()
        database = openDatabase()
    }

    private fun prayerRepository() =
        PrayerRepository(database)

    private fun streakRepository() =
        StreakRepository(database)

    private fun timestamp(
        date: LocalDate,
        hour: Int,
        minute: Int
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

    private fun fixedClock(now: Long): Clock {

        return Clock.fixed(
            Instant.ofEpochMilli(now),
            ZoneOffset.UTC
        )
    }

    private fun useCase(now: Long) =
        OrangeStreakUseCase(
            database,
            fixedClock(now)
        )

    private suspend fun seedStreak() {

        streakRepository().updateState(profileId) {
                current ->

            current.copy(
                dailyOrangeStreak = 14,
                onTimeBlueStreak = 9,
                lastFinalizedPrayerDate =
                    prayerDate.minusDays(1).toString()
            )
        }
    }

    private fun prayerTimes(date: LocalDate) =
        mapOf(
            PrayerType.SUBUH to timestamp(date, 4, 30),
            PrayerType.DZUHUR to timestamp(date, 12, 0),
            PrayerType.ASHAR to timestamp(date, 15, 0),
            PrayerType.MAGHRIB to timestamp(date, 18, 0),
            PrayerType.ISYA to timestamp(date, 19, 0)
        )

    private suspend fun seedSchedules(date: LocalDate) {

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
                    timestamp(date, 0, 0)
            )
        }

        prayerRepository().saveSchedules(schedules)
    }

    private suspend fun seedCheckIns(
        date: LocalDate,
        completedCount: Int = 5
    ) {

        val repository = prayerRepository()

        val selectedPrayers =
            PrayerType.entries.take(completedCount)

        val times = prayerTimes(date)

        selectedPrayers.forEach { type ->

            val scheduledTime =
                requireNotNull(times[type])

            val entry = PrayerCheckInEntity(
                profileId = profileId,
                prayerDate = date.toString(),
                prayerType = type.name,
                scheduledAtMillis = scheduledTime,
                checkedInAtMillis =
                    scheduledTime + 60_000L,
                zoneId = zone.id,
                isOnTime = true,
                isCongregation = false,
                updatedAtMillis =
                    scheduledTime + 60_000L,
                isSynced = false
            )

            assertTrue(
                repository.recordCheckIn(entry)
            )
        }
    }

    private suspend fun recover(
        now: Long,
        maxDays: Int = 31,
        resolver: suspend (LocalDate) ->
        OrangeStreakDayContext? = {
            OrangeStreakDayContext(
                locationKey = locationKey,
                freezeDay = false
            )
        }
    ): OrangeStreakRecoveryResult {

        return OrangeStreakRecoveryUseCase(
            database = database,
            clock = fixedClock(now)
        ).recover(
            profileId = profileId,
            firstTrackedDate = prayerDate,
            currentZone = zone,
            maxDaysPerRun = maxDays,
            resolveDayContext = resolver
        )
    }

    // Test 1: Streak bertambah dan tersimpan.
    @Test
    fun completedDayPersistsAfterDatabaseReopen() = runBlocking {

        seedStreak()
        seedCheckIns(prayerDate)
        seedSchedules(prayerDate.plusDays(1))

        val result = useCase(
            endOfDay(prayerDate)
        ).evaluateDay(
            profileId,
            prayerDate,
            locationKey,
            false
        )

        assertEquals(
            OrangeStreakStatus.COMPLETED,
            result.status
        )

        reopenDatabase()

        val saved = streakRepository().getState(profileId)

        assertEquals(15, saved.dailyOrangeStreak)
        assertEquals(9, saved.onTimeBlueStreak)
        assertEquals(
            prayerDate.toString(),
            saved.lastFinalizedPrayerDate
        )
    }

    // Test 2: Finalisasi berulang tidak menambah streak.
    @Test
    fun duplicateFinalizationIsRejected() = runBlocking {

        seedStreak()
        seedCheckIns(prayerDate)
        seedSchedules(prayerDate.plusDays(1))

        val now = endOfDay(prayerDate)

        useCase(now).evaluateDay(
            profileId, prayerDate, locationKey, false
        )

        reopenDatabase()

        val before =
            streakRepository().getState(profileId)

        val result = useCase(now).evaluateDay(
            profileId, prayerDate, locationKey, false
        )

        assertEquals(
            OrangeStreakStatus.ALREADY_FINALIZED,
            result.status
        )

        assertEquals(
            before,
            streakRepository().getState(profileId)
        )

        assertEquals(15, result.state.count)
    }

    // Test 3: Hari belum berakhir tidak mereset streak.
    @Test
    fun incompleteOpenDayPreservesStreak() = runBlocking {

        seedStreak()
        seedCheckIns(prayerDate, 4)
        seedSchedules(prayerDate.plusDays(1))

        val before =
            streakRepository().getState(profileId)

        val result = useCase(
            endOfDay(prayerDate) - 1L
        ).evaluateDay(
            profileId, prayerDate, locationKey, false
        )

        assertEquals(
            OrangeStreakStatus.WAITING_FOR_DAY_END,
            result.status
        )

        assertEquals(
            before,
            streakRepository().getState(profileId)
        )
    }

    // Test 4: Hari tidak lengkap mereset Api Oranye saja.
    @Test
    fun missedDayResetsOnlyOrangeStreak() = runBlocking {

        seedStreak()
        seedCheckIns(prayerDate, 4)
        seedSchedules(prayerDate.plusDays(1))

        val result = useCase(
            endOfDay(prayerDate)
        ).evaluateDay(
            profileId, prayerDate, locationKey, false
        )

        val saved =
            streakRepository().getState(profileId)

        assertEquals(
            OrangeStreakStatus.MISSED,
            result.status
        )

        assertEquals(0, saved.dailyOrangeStreak)
        assertEquals(9, saved.onTimeBlueStreak)
    }

    // Test 5: Freeze mempertahankan streak.
    @Test
    fun frozenDayPreservesStoredStreak() = runBlocking {

        seedStreak()
        seedSchedules(prayerDate.plusDays(1))

        val result = useCase(
            endOfDay(prayerDate)
        ).evaluateDay(
            profileId, prayerDate, locationKey, true
        )

        val saved =
            streakRepository().getState(profileId)

        assertEquals(
            OrangeStreakStatus.FROZEN,
            result.status
        )

        assertEquals(14, saved.dailyOrangeStreak)
        assertEquals(9, saved.onTimeBlueStreak)

        assertEquals(
            prayerDate.toString(),
            saved.lastFinalizedPrayerDate
        )
    }

    // Test 6: Jadwal tidak tersedia tidak mengubah streak.
    @Test
    fun missingScheduleDoesNotChangeDatabase() = runBlocking {

        seedStreak()
        seedCheckIns(prayerDate, 4)

        val before =
            streakRepository().getState(profileId)

        val result = useCase(
            endOfDay(prayerDate)
        ).evaluateDay(
            profileId, prayerDate, locationKey, false
        )

        assertEquals(
            OrangeStreakStatus.INVALID_DAY_WINDOW,
            result.status
        )

        assertEquals(
            before,
            streakRepository().getState(profileId)
        )
    }

    // Test 7: Recovery tiga hari secara berurutan.
    @Test
    fun recoveryProcessesMultipleOfflineDays() = runBlocking {

        seedStreak()

        for (offset in 0L..2L) {

            val date = prayerDate.plusDays(offset)

            seedCheckIns(
                date,
                if (offset == 1L) 4 else 5
            )

            seedSchedules(date.plusDays(1))
        }

        val result = recover(
            now = endOfDay(prayerDate.plusDays(2))
        )

        assertEquals(
            OrangeStreakRecoveryStatus.UP_TO_DATE,
            result.status
        )

        assertEquals(3, result.finalizedDays)
        assertEquals(1, result.state.count)

        reopenDatabase()

        val saved =
            streakRepository().getState(profileId)

        assertEquals(1, saved.dailyOrangeStreak)
        assertEquals(9, saved.onTimeBlueStreak)

        assertEquals(
            prayerDate.plusDays(2).toString(),
            saved.lastFinalizedPrayerDate
        )
    }

    // Test 8: Recovery dilanjutkan setelah batas batch.
    @Test
    fun recoveryResumesAfterBatchLimit() = runBlocking {

        seedStreak()

        for (offset in 0L..2L) {

            val date = prayerDate.plusDays(offset)

            seedCheckIns(date)
            seedSchedules(date.plusDays(1))
        }

        val now = endOfDay(prayerDate.plusDays(2))

        val first = recover(
            now = now,
            maxDays = 1
        )

        assertEquals(
            OrangeStreakRecoveryStatus.BATCH_LIMIT_REACHED,
            first.status
        )

        assertEquals(15, first.state.count)

        assertEquals(
            prayerDate.plusDays(1),
            first.nextPendingDate
        )

        reopenDatabase()

        val second = recover(now)

        assertEquals(
            OrangeStreakRecoveryStatus.UP_TO_DATE,
            second.status
        )

        assertEquals(2, second.finalizedDays)
        assertEquals(17, second.state.count)
    }

    // Test 9: Recovery tidak melompati konteks yang hilang.
    @Test
    fun recoveryStopsWhenDayContextIsMissing() = runBlocking {

        seedStreak()
        seedCheckIns(prayerDate)
        seedSchedules(prayerDate.plusDays(1))

        val missingDate = prayerDate.plusDays(1)

        val result = recover(
            now = endOfDay(missingDate)
        ) { date ->

            if (date == missingDate) {
                null
            } else {
                OrangeStreakDayContext(
                    locationKey,
                    false
                )
            }
        }

        assertEquals(
            OrangeStreakRecoveryStatus.MISSING_DAY_CONTEXT,
            result.status
        )

        assertEquals(1, result.finalizedDays)
        assertEquals(15, result.state.count)
        assertEquals(missingDate, result.nextPendingDate)
    }

    // Test 10: Jadwal historis tidak tersedia.
    @Test
    fun recoveryStopsWhenHistoricalScheduleIsMissing() =
        runBlocking {

            seedStreak()
            seedCheckIns(prayerDate)
            seedSchedules(prayerDate.plusDays(1))

            val result = recover(
                now = endOfDay(prayerDate.plusDays(1))
            )

            assertEquals(
                OrangeStreakRecoveryStatus
                    .MISSING_OR_INVALID_SCHEDULE,
                result.status
            )

            assertEquals(1, result.finalizedDays)
            assertEquals(15, result.state.count)

            assertEquals(
                prayerDate.plusDays(1),
                result.nextPendingDate
            )
        }

    // Test 11: Recovery sebelum Subuh berikutnya.
    @Test
    fun recoveryWaitsUntilNextSubuh() = runBlocking {

        seedStreak()
        seedCheckIns(prayerDate, 4)
        seedSchedules(prayerDate.plusDays(1))

        val result = recover(
            now = timestamp(
                prayerDate.plusDays(1),
                1,
                0
            )
        )

        assertEquals(
            OrangeStreakRecoveryStatus.WAITING_FOR_DAY_END,
            result.status
        )

        assertEquals(0, result.finalizedDays)
        assertEquals(14, result.state.count)
    }

    // Test 12: Dua finalisasi bersamaan tidak menambah ganda.
    @Test
    fun concurrentFinalizationOnlyIncreasesOnce() = runBlocking {

        seedStreak()
        seedCheckIns(prayerDate)
        seedSchedules(prayerDate.plusDays(1))

        val now = endOfDay(prayerDate)

        val results = (1..2).map {
            async {
                useCase(now).evaluateDay(
                    profileId,
                    prayerDate,
                    locationKey,
                    false
                )
            }
        }.awaitAll()

        assertEquals(
            1,
            results.count {
                it.status == OrangeStreakStatus.COMPLETED
            }
        )

        assertEquals(
            1,
            results.count {
                it.status ==
                        OrangeStreakStatus.ALREADY_FINALIZED
            }
        )

        assertEquals(
            15,
            streakRepository().getState(profileId)
                .dailyOrangeStreak
        )
    }
}