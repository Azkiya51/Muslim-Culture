package lat.pam.muslimculture.domain.checkin

import android.content.Context
import androidx.room.Room
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import kotlinx.coroutines.runBlocking
import lat.pam.muslimculture.data.local.database.MuslimCultureDatabase
import lat.pam.muslimculture.data.local.entity.PrayerScheduleEntity
import lat.pam.muslimculture.data.model.PrayerType
import lat.pam.muslimculture.data.repository.PrayerRepository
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
class CheckInUseCaseTest {

    private lateinit var context: Context
    private lateinit var database: MuslimCultureDatabase
    private lateinit var databaseName: String

    private val profileId = "mc07_test_user"
    private val locationKey = "test_location"

    private val zone = ZoneId.of("Asia/Jakarta")

    private val prayerDate =
        LocalDate.of(2026, 12, 23)

    @Before
    fun setup() {
        context = InstrumentationRegistry
            .getInstrumentation()
            .targetContext

        databaseName = "mc07_test_${UUID.randomUUID()}.db"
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

    private fun repository(): PrayerRepository {
        return PrayerRepository(database)
    }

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

    private fun useCase(
        nowMillis: Long
    ): CheckInUseCase {

        val clock = Clock.fixed(
            Instant.ofEpochMilli(nowMillis),
            ZoneOffset.UTC
        )

        return CheckInUseCase(
            prayerRepository = repository(),
            clock = clock
        )
    }

    private suspend fun seedSchedules(date: LocalDate) {

        val prayerTimes = mapOf(
            PrayerType.SUBUH to timestamp(date, 4, 30),
            PrayerType.DZUHUR to timestamp(date, 12, 0),
            PrayerType.ASHAR to timestamp(date, 15, 0),
            PrayerType.MAGHRIB to timestamp(date, 18, 0),
            PrayerType.ISYA to timestamp(date, 19, 0)
        )

        val schedules = prayerTimes.map { (type, time) ->
            PrayerScheduleEntity(
                profileId = profileId,
                prayerDate = date.toString(),
                prayerType = type.name,
                scheduledAtMillis = time,
                zoneId = zone.id,
                locationKey = locationKey,
                calculatedAtMillis = timestamp(date, 0, 0),
                sunriseMillis = if (type == PrayerType.SUBUH) {
                    timestamp(date, 5, 45)
                } else {
                    null
                }
            )
        }

        repository().saveSchedules(schedules)
    }

    // Test 1: Check-in sendiri dan persistensi database.
    @Test
    fun validCheckInPersistsAfterReopen() = runBlocking {

        seedSchedules(prayerDate)

        val now = timestamp(prayerDate, 12, 10)

        val result = useCase(now).execute(
            profileId = profileId,
            prayerDate = prayerDate,
            prayerType = PrayerType.DZUHUR,
            locationKey = locationKey,
            isCongregation = false
        )

        assertEquals(CheckInResult.SUCCESS, result)

        database.close()
        database = openDatabase()

        val saved = repository().getCheckIns(
            profileId,
            prayerDate.toString()
        )

        assertEquals(1, saved.size)
        assertEquals(PrayerType.DZUHUR.name, saved.first().prayerType)
        assertEquals(now, saved.first().checkedInAtMillis)
        assertTrue(saved.first().isOnTime)
        assertFalse(saved.first().isCongregation)
        assertFalse(saved.first().isSynced)
    }

    // Test 2: Check-in berjamaah setelah batas On-Time.
    @Test
    fun congregationCheckInIsSaved() = runBlocking {

        seedSchedules(prayerDate)

        val result = useCase(
            timestamp(prayerDate, 12, 30) + 1L
        ).execute(
            profileId,
            prayerDate,
            PrayerType.DZUHUR,
            locationKey,
            true
        )

        assertEquals(CheckInResult.SUCCESS, result)

        val saved = repository().getCheckIns(
            profileId,
            prayerDate.toString()
        )

        assertEquals(1, saved.size)
        assertTrue(saved.first().isCongregation)
        assertFalse(saved.first().isOnTime)
    }

    // Test 3: Check-in sebelum masuk waktu.
    @Test
    fun earlyCheckInIsRejected() = runBlocking {

        seedSchedules(prayerDate)

        val result = useCase(
            timestamp(prayerDate, 11, 59)
        ).execute(
            profileId,
            prayerDate,
            PrayerType.DZUHUR,
            locationKey,
            false
        )

        assertEquals(CheckInResult.TOO_EARLY, result)

        assertTrue(
            repository().getCheckIns(
                profileId,
                prayerDate.toString()
            ).isEmpty()
        )
    }

    // Test 4: Check-in saat waktu shalat berikutnya.
    @Test
    fun lateCheckInIsRejected() = runBlocking {

        seedSchedules(prayerDate)

        val result = useCase(
            timestamp(prayerDate, 15, 0)
        ).execute(
            profileId,
            prayerDate,
            PrayerType.DZUHUR,
            locationKey,
            false
        )

        assertEquals(CheckInResult.TOO_LATE, result)

        assertTrue(
            repository().getCheckIns(
                profileId,
                prayerDate.toString()
            ).isEmpty()
        )
    }

    // Test 5: Mencegah check-in ganda setelah restart database.
    @Test
    fun duplicateCheckInIsRejected() = runBlocking {

        seedSchedules(prayerDate)

        val firstResult = useCase(
            timestamp(prayerDate, 12, 10)
        ).execute(
            profileId,
            prayerDate,
            PrayerType.DZUHUR,
            locationKey,
            false
        )

        database.close()
        database = openDatabase()

        val secondResult = useCase(
            timestamp(prayerDate, 12, 15)
        ).execute(
            profileId,
            prayerDate,
            PrayerType.DZUHUR,
            locationKey,
            true
        )

        assertEquals(CheckInResult.SUCCESS, firstResult)
        assertEquals(CheckInResult.ALREADY_CHECKED_IN, secondResult)

        val saved = repository().getCheckIns(
            profileId,
            prayerDate.toString()
        )

        assertEquals(1, saved.size)
        assertFalse(saved.first().isCongregation)
        assertEquals(
            timestamp(prayerDate, 12, 10),
            saved.first().checkedInAtMillis
        )
    }

    // Test 6: Isya setelah tengah malam.
    @Test
    fun isyaCheckInAfterMidnightUsesOriginalPrayerDate() = runBlocking {

        val tomorrow = prayerDate.plusDays(1)

        seedSchedules(prayerDate)
        seedSchedules(tomorrow)

        val result = useCase(
            timestamp(tomorrow, 1, 0)
        ).execute(
            profileId,
            prayerDate,
            PrayerType.ISYA,
            locationKey,
            false
        )

        assertEquals(CheckInResult.SUCCESS, result)

        val saved = repository().getCheckIns(
            profileId,
            prayerDate.toString()
        )

        assertEquals(1, saved.size)
        assertEquals(prayerDate.toString(), saved.first().prayerDate)
        assertEquals(PrayerType.ISYA.name, saved.first().prayerType)
        assertFalse(saved.first().isOnTime)

        assertTrue(
            repository().getCheckIns(
                profileId,
                tomorrow.toString()
            ).isEmpty()
        )
    }

    // Test 7: Isya ditolak ketika sudah masuk Subuh esok.
    @Test
    fun isyaCheckInAtNextSubuhIsRejected() = runBlocking {

        val tomorrow = prayerDate.plusDays(1)

        seedSchedules(prayerDate)
        seedSchedules(tomorrow)

        val result = useCase(
            timestamp(tomorrow, 4, 30)
        ).execute(
            profileId,
            prayerDate,
            PrayerType.ISYA,
            locationKey,
            false
        )

        assertEquals(CheckInResult.TOO_LATE, result)

        assertTrue(
            repository().getCheckIns(
                profileId,
                prayerDate.toString()
            ).isEmpty()
        )
    }

    // Test 8: Jadwal shalat belum tersedia.
    @Test
    fun missingScheduleIsRejected() = runBlocking {

        val result = useCase(
            timestamp(prayerDate, 12, 10)
        ).execute(
            profileId,
            prayerDate,
            PrayerType.DZUHUR,
            locationKey,
            false
        )

        assertEquals(CheckInResult.SCHEDULE_NOT_FOUND, result)

        assertTrue(
            repository().getCheckIns(
                profileId,
                prayerDate.toString()
            ).isEmpty()
        )
    }

    // Test 9: Jadwal Subuh esok belum tersedia.
    @Test
    fun missingNextDayScheduleIsRejected() = runBlocking {

        seedSchedules(prayerDate)

        val result = useCase(
            timestamp(prayerDate, 19, 10)
        ).execute(
            profileId,
            prayerDate,
            PrayerType.ISYA,
            locationKey,
            false
        )

        assertEquals(CheckInResult.SCHEDULE_NOT_FOUND, result)

        assertTrue(
            repository().getCheckIns(
                profileId,
                prayerDate.toString()
            ).isEmpty()
        )
    }

    // Test 10: Tepat pada batas 30 menit masih On-Time.
    @Test
    fun exactThirtyMinutesIsOnTime() = runBlocking {

        seedSchedules(prayerDate)

        val result = useCase(
            timestamp(prayerDate, 12, 30)
        ).execute(
            profileId,
            prayerDate,
            PrayerType.DZUHUR,
            locationKey,
            false
        )

        assertEquals(CheckInResult.SUCCESS, result)

        val saved = repository().getCheckIns(
            profileId,
            prayerDate.toString()
        )

        assertEquals(1, saved.size)
        assertTrue(saved.first().isOnTime)
    }
}