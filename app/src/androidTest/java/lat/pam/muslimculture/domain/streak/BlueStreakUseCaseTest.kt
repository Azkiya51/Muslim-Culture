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
class BlueStreakUseCaseTest {

    private lateinit var context: Context
    private lateinit var database: MuslimCultureDatabase
    private lateinit var databaseName: String

    private val profileId = "mc09_test_user"

    private val prayerDate =
        LocalDate.of(2026, 12, 23)

    private val zone = ZoneId.of("Asia/Jakarta")

    @Before
    fun setup() {

        context = InstrumentationRegistry
            .getInstrumentation()
            .targetContext

        databaseName =
            "mc09_test_${UUID.randomUUID()}.db"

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

    private suspend fun recalculate(
        owner: String = profileId,
        freezeActive: Boolean = false
    ): BlueStreakResult {

        return BlueStreakUseCase(database)
            .recalculate(
                profileId = owner,
                freezeActive = freezeActive
            )
    }

    private suspend fun seedStreak(
        blueCount: Int = 0
    ) {

        streakRepository().updateState(profileId) {
                current ->

            current.copy(
                dailyOrangeStreak = 14,
                onTimeBlueStreak = blueCount,
                lastFinalizedPrayerDate =
                    prayerDate.minusDays(1).toString()
            )
        }
    }

    private fun sampleCheckIn(
        type: PrayerType,
        date: LocalDate = prayerDate,
        offsetMillis: Long = 0L,
        owner: String = profileId,
        storedOnTime: Boolean = true
    ): PrayerCheckInEntity {

        val hour = when (type) {
            PrayerType.SUBUH -> 4
            PrayerType.DZUHUR -> 12
            PrayerType.ASHAR -> 15
            PrayerType.MAGHRIB -> 18
            PrayerType.ISYA -> 19
        }

        val scheduledTime = date
            .atTime(hour, 0)
            .atZone(zone)
            .toInstant()
            .toEpochMilli()

        return PrayerCheckInEntity(
            profileId = owner,
            prayerDate = date.toString(),
            prayerType = type.name,
            scheduledAtMillis = scheduledTime,
            checkedInAtMillis =
                scheduledTime + offsetMillis,
            zoneId = zone.id,
            isOnTime = storedOnTime,
            isCongregation = false,
            updatedAtMillis =
                scheduledTime + offsetMillis,
            isSynced = false
        )
    }

    private suspend fun insertCheckIn(
        entry: PrayerCheckInEntity
    ) {

        assertTrue(
            prayerRepository().recordCheckIn(entry)
        )
    }

    // Test 1: Batas waktu On-Time dan Api Oranye tetap.
    @Test
    fun onTimeBoundariesAreCountedCorrectly() = runBlocking {

        seedStreak()

        insertCheckIn(
            sampleCheckIn(PrayerType.SUBUH)
        )

        insertCheckIn(
            sampleCheckIn(
                PrayerType.DZUHUR,
                offsetMillis = 15 * 60_000L
            )
        )

        insertCheckIn(
            sampleCheckIn(
                PrayerType.ASHAR,
                offsetMillis = 30 * 60_000L
            )
        )

        insertCheckIn(
            sampleCheckIn(
                PrayerType.MAGHRIB,
                offsetMillis = 30 * 60_000L + 1L
            )
        )

        insertCheckIn(
            sampleCheckIn(
                PrayerType.ISYA,
                offsetMillis = -1L
            )
        )

        val result = recalculate()

        val saved =
            streakRepository().getState(profileId)

        assertEquals(BlueStreakStatus.UPDATED, result.status)
        assertEquals(3, result.currentCount)
        assertEquals(3, saved.onTimeBlueStreak)
        assertEquals(14, saved.dailyOrangeStreak)

        assertEquals(
            prayerDate.minusDays(1).toString(),
            saved.lastFinalizedPrayerDate
        )

        assertFalse(saved.isSynced)
    }

    // Test 2: Counter tersimpan setelah database dibuka ulang.
    @Test
    fun blueStreakPersistsAfterDatabaseReopen() = runBlocking {

        insertCheckIn(
            sampleCheckIn(PrayerType.SUBUH)
        )

        val first = recalculate()

        assertEquals(1, first.currentCount)

        reopenDatabase()

        val before =
            streakRepository().getState(profileId)

        val second = recalculate()

        assertEquals(
            BlueStreakStatus.UNCHANGED,
            second.status
        )

        assertEquals(1, second.currentCount)

        assertEquals(
            before,
            streakRepository().getState(profileId)
        )
    }

    // Test 3: Duplikat tidak menambah counter.
    @Test
    fun duplicateCheckInDoesNotIncreaseCounter() = runBlocking {

        val entry = sampleCheckIn(PrayerType.DZUHUR)

        insertCheckIn(entry)

        assertEquals(1, recalculate().currentCount)

        assertFalse(
            prayerRepository().recordCheckIn(
                entry.copy(isSynced = true)
            )
        )

        val result = recalculate()

        assertEquals(
            BlueStreakStatus.UNCHANGED,
            result.status
        )

        assertEquals(1, result.currentCount)
    }

    // Test 4: Terlambat tidak mereset Api Biru.
    @Test
    fun lateCheckInDoesNotResetCounter() = runBlocking {

        insertCheckIn(
            sampleCheckIn(PrayerType.SUBUH)
        )

        insertCheckIn(
            sampleCheckIn(PrayerType.DZUHUR)
        )

        assertEquals(2, recalculate().currentCount)

        insertCheckIn(
            sampleCheckIn(
                PrayerType.ASHAR,
                offsetMillis = 45 * 60_000L
            )
        )

        val result = recalculate()

        assertEquals(
            BlueStreakStatus.UNCHANGED,
            result.status
        )

        assertEquals(2, result.currentCount)
    }

    // Test 5: Api Biru bersifat kumulatif lintas tanggal.
    @Test
    fun onTimeCheckInsAcrossDatesAreCumulative() = runBlocking {

        for (offset in 0L..2L) {

            insertCheckIn(
                sampleCheckIn(
                    type = PrayerType.SUBUH,
                    date = prayerDate.plusDays(offset)
                )
            )
        }

        val result = recalculate()

        assertEquals(3, result.currentCount)
    }

    // Test 6: Mode freeze mempertahankan counter.
    @Test
    fun freezePreservesStoredCounter() = runBlocking {

        seedStreak(blueCount = 5)

        val before =
            streakRepository().getState(profileId)

        val result = recalculate(
            freezeActive = true
        )

        assertEquals(
            BlueStreakStatus.FROZEN,
            result.status
        )

        assertEquals(5, result.currentCount)

        assertEquals(
            before,
            streakRepository().getState(profileId)
        )
    }

    // Test 7: Evaluasi riwayat yang tertunda setelah freeze.
    @Test
    fun recalculationResumesAfterFreeze() = runBlocking {

        insertCheckIn(
            sampleCheckIn(PrayerType.SUBUH)
        )

        // Data sudah tersedia sebelum freeze.
        val frozen = recalculate(
            freezeActive = true
        )

        assertEquals(0, frozen.currentCount)

        val resumed = recalculate(
            freezeActive = false
        )

        assertEquals(
            BlueStreakStatus.UPDATED,
            resumed.status
        )

        assertEquals(1, resumed.currentCount)

        assertEquals(
            1,
            recalculate().currentCount
        )
    }

    // Test 8: Riwayat lokal tidak lengkap.
    @Test
    fun historyMismatchDoesNotDecreaseCounter() = runBlocking {

        seedStreak(blueCount = 5)

        insertCheckIn(
            sampleCheckIn(PrayerType.SUBUH)
        )

        val before =
            streakRepository().getState(profileId)

        val result = recalculate()

        assertEquals(
            BlueStreakStatus.HISTORY_MISMATCH,
            result.status
        )

        assertEquals(5, result.currentCount)

        assertEquals(
            before,
            streakRepository().getState(profileId)
        )
    }

    // Test 9: Isolasi data antarprofil.
    @Test
    fun otherProfilesDoNotAffectCounter() = runBlocking {

        insertCheckIn(
            sampleCheckIn(PrayerType.DZUHUR)
        )

        insertCheckIn(
            sampleCheckIn(
                PrayerType.SUBUH,
                owner = "other_user"
            )
        )

        insertCheckIn(
            sampleCheckIn(
                PrayerType.ASHAR,
                owner = "other_user"
            )
        )

        assertEquals(
            1,
            recalculate(owner = profileId).currentCount
        )

        assertEquals(
            2,
            recalculate(owner = "other_user").currentCount
        )
    }

    // Test 10: Timestamp aktual menjadi sumber perhitungan.
    @Test
    fun incorrectStoredFlagsDoNotAffectCalculation() =
        runBlocking {

            insertCheckIn(
                sampleCheckIn(
                    PrayerType.SUBUH,
                    offsetMillis = 15 * 60_000L,
                    storedOnTime = false
                )
            )

            insertCheckIn(
                sampleCheckIn(
                    PrayerType.DZUHUR,
                    offsetMillis = 45 * 60_000L,
                    storedOnTime = true
                )
            )

            assertEquals(
                1,
                recalculate().currentCount
            )
        }

    // Test 11: Pengguna baru tanpa riwayat.
    @Test
    fun emptyHistoryReturnsZero() = runBlocking {

        val result = recalculate()

        assertEquals(
            BlueStreakStatus.UNCHANGED,
            result.status
        )

        assertEquals(0, result.currentCount)
    }

    // Test 12: Dua evaluasi bersamaan tidak menambah ganda.
    @Test
    fun concurrentRecalculationsDoNotDuplicateCount() =
        runBlocking {

            insertCheckIn(
                sampleCheckIn(PrayerType.SUBUH)
            )

            val results = (1..2).map {
                async {
                    recalculate()
                }
            }.awaitAll()

            assertEquals(
                1,
                results.count {
                    it.status == BlueStreakStatus.UPDATED
                }
            )

            assertEquals(
                1,
                results.count {
                    it.status == BlueStreakStatus.UNCHANGED
                }
            )

            val saved =
                streakRepository().getState(profileId)

            assertEquals(1, saved.onTimeBlueStreak)
        }
}