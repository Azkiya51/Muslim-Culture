package lat.pam.muslimculture.data.local

import android.content.Context
import androidx.room.Room
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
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
import java.time.LocalDate
import java.time.ZoneId
import java.util.UUID

@RunWith(AndroidJUnit4::class)
class RoomPersistenceTest {

    private lateinit var context: Context
    private lateinit var database: MuslimCultureDatabase
    private lateinit var databaseName: String

    private val profileId = "local"
    private val prayerDate = "2026-12-22"
    private val zoneId = "Asia/Jakarta"

    private val baseTime = LocalDate.parse(prayerDate)
        .atStartOfDay(ZoneId.of(zoneId))
        .toInstant()
        .toEpochMilli()

    @Before
    fun setup() {
        context = InstrumentationRegistry
            .getInstrumentation()
            .targetContext

        databaseName = "mc02_test_${UUID.randomUUID()}.db"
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

    private fun sampleCheckIn(
        type: PrayerType,
        owner: String = profileId
    ): PrayerCheckInEntity {

        val scheduledTime = baseTime +
                (4L + type.ordinal * 3L) * 3_600_000L

        return PrayerCheckInEntity(
            profileId = owner,
            prayerDate = prayerDate,
            prayerType = type.name,
            scheduledAtMillis = scheduledTime,
            checkedInAtMillis = scheduledTime + 300_000L,
            zoneId = zoneId,
            isOnTime = true,
            isCongregation = false,
            updatedAtMillis = scheduledTime + 300_000L,
            isSynced = false
        )
    }

    private fun sampleSchedules(): List<PrayerScheduleEntity> {
        return PrayerType.entries.map { type ->
            PrayerScheduleEntity(
                profileId = profileId,
                prayerDate = prayerDate,
                prayerType = type.name,
                scheduledAtMillis = baseTime +
                        (4L + type.ordinal * 3L) * 3_600_000L,
                zoneId = zoneId,
                locationKey = "test_location",
                calculatedAtMillis = baseTime
            )
        }
    }

    @Test
    fun duplicateCheckInIsRejected() = runBlocking {
        val repository = PrayerRepository(database)
        val original = sampleCheckIn(PrayerType.SUBUH)

        assertTrue(repository.recordCheckIn(original))

        val duplicate = original.copy(
            checkedInAtMillis =
                original.checkedInAtMillis + 60_000L
        )

        assertFalse(repository.recordCheckIn(duplicate))

        val saved = repository.getCheckIns(
            profileId,
            prayerDate
        )

        assertEquals(1, saved.size)
        assertEquals(
            original.checkedInAtMillis,
            saved.first().checkedInAtMillis
        )
    }

    @Test
    fun atomicCheckInBatchSucceeds() = runBlocking {
        val repository = PrayerRepository(database)

        val entries = listOf(
            sampleCheckIn(PrayerType.DZUHUR),
            sampleCheckIn(PrayerType.ASHAR)
        )

        assertTrue(
            repository.recordCheckInsAtomically(entries)
        )

        assertEquals(
            2,
            repository.getCheckIns(
                profileId,
                prayerDate
            ).size
        )

        assertEquals(
            2,
            repository.getPendingSync(profileId).size
        )
    }

    @Test
    fun conflictingBatchIsRejected() = runBlocking {
        val repository = PrayerRepository(database)

        repository.recordCheckIn(
            sampleCheckIn(PrayerType.ASHAR)
        )

        val entries = listOf(
            sampleCheckIn(PrayerType.DZUHUR),
            sampleCheckIn(PrayerType.ASHAR)
        )

        assertFalse(
            repository.recordCheckInsAtomically(entries)
        )

        assertNull(
            repository.findCheckIn(
                profileId,
                prayerDate,
                PrayerType.DZUHUR.name
            )
        )

        assertEquals(
            1,
            repository.getCheckIns(
                profileId,
                prayerDate
            ).size
        )
    }

    @Test
    fun daoTransactionRollsBackOnConflict() = runBlocking {
        val dao = database.prayerCheckInDao()

        val existing = sampleCheckIn(PrayerType.ASHAR)
        dao.insert(existing)

        val result = runCatching {
            dao.insertBatch(
                listOf(
                    sampleCheckIn(PrayerType.DZUHUR),
                    existing
                )
            )
        }

        assertTrue(result.isFailure)

        assertEquals(
            1,
            dao.getByDate(profileId, prayerDate).size
        )

        assertNull(
            dao.findCheckIn(
                profileId,
                prayerDate,
                PrayerType.DZUHUR.name
            )
        )
    }

    @Test
    fun dataPersistsAfterDatabaseReopened() = runBlocking {
        val prayerRepository = PrayerRepository(database)
        val streakRepository = StreakRepository(database)

        val checkIn = sampleCheckIn(PrayerType.SUBUH)

        assertTrue(
            prayerRepository.recordCheckIn(checkIn)
        )

        prayerRepository.saveSchedules(sampleSchedules())

        streakRepository.updateState(profileId) {
            it.copy(
                dailyOrangeStreak = 5,
                onTimeBlueStreak = 8
            )
        }

        database.close()
        database = openDatabase()

        val reopenedPrayer = PrayerRepository(database)
        val reopenedStreak = StreakRepository(database)

        assertEquals(
            1,
            reopenedPrayer.getCheckIns(
                profileId,
                prayerDate
            ).size
        )

        assertEquals(
            5,
            reopenedPrayer.getSchedules(
                profileId,
                prayerDate,
                "test_location"
            ).size
        )

        val streak = reopenedStreak.getState(profileId)

        assertEquals(5, streak.dailyOrangeStreak)
        assertEquals(8, streak.onTimeBlueStreak)
    }

    @Test
    fun profilesHaveSeparateCheckIns() = runBlocking {
        val repository = PrayerRepository(database)

        assertTrue(
            repository.recordCheckIn(
                sampleCheckIn(PrayerType.SUBUH, "user_a")
            )
        )

        assertTrue(
            repository.recordCheckIn(
                sampleCheckIn(PrayerType.SUBUH, "user_b")
            )
        )

        val userA = repository.getCheckIns(
            "user_a",
            prayerDate
        )

        val userB = repository.getCheckIns(
            "user_b",
            prayerDate
        )

        assertEquals(1, userA.size)
        assertEquals(1, userB.size)
        assertEquals("user_a", userA.first().profileId)
        assertEquals("user_b", userB.first().profileId)
    }
}