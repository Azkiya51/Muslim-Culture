package lat.pam.muslimculture.domain.checkin

import androidx.room.Room
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import kotlinx.coroutines.runBlocking
import lat.pam.muslimculture.data.local.database.MuslimCultureDatabase
import lat.pam.muslimculture.data.model.PrayerType
import lat.pam.muslimculture.data.model.UserLocation
import lat.pam.muslimculture.data.repository.PrayerRepository
import lat.pam.muslimculture.domain.prayer.PrayerScheduleStore
import lat.pam.muslimculture.domain.prayer.PrayerTimeCalculator
import org.junit.After
import org.junit.Assert.*
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import java.time.Clock
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneOffset

@RunWith(AndroidJUnit4::class)
class SubuhCutoffTest {

    private lateinit var database: MuslimCultureDatabase

    private lateinit var repository: PrayerRepository

    private lateinit var store: PrayerScheduleStore

    private val profileId = "subuh_cutoff_test"

    private val date = LocalDate.of(2026, 12, 27)

    private val location = UserLocation(
        -6.17,
        106.82,
        "Asia/Jakarta"
    )

    private val timeline =
        PrayerTimeCalculator.timeline(location, date)

    private val subuhStart = timeline.today.prayers
        .first {
            it.type == PrayerType.SUBUH
        }.timeMillis

    private val sunrise =
        timeline.today.sunriseMillis

    @Before
    fun setup(): Unit = runBlocking {

        val context = InstrumentationRegistry
            .getInstrumentation()
            .targetContext

        database = Room.inMemoryDatabaseBuilder(
            context,
            MuslimCultureDatabase::class.java
        ).build()

        repository = PrayerRepository(database)

        store = PrayerScheduleStore(repository)

        store.save(profileId, timeline)
    }

    @After
    fun tearDown() {
        database.close()
    }

    private suspend fun checkInAt(
        currentTime: Long
    ): CheckInResult {

        val clock = Clock.fixed(
            Instant.ofEpochMilli(currentTime),
            ZoneOffset.UTC
        )

        return CheckInUseCase(
            prayerRepository = repository,
            clock = clock
        ).execute(
            profileId = profileId,
            prayerDate = date,
            prayerType = PrayerType.SUBUH,
            locationKey = timeline.locationKey,
            isCongregation = false
        )
    }

    private suspend fun assertNoCheckIn() {

        assertTrue(
            repository.getCheckIns(
                profileId,
                date.toString()
            ).isEmpty()
        )
    }

    @Test
    fun beforeSubuhIsRejected(): Unit = runBlocking {

        assertEquals(
            CheckInResult.TOO_EARLY,
            checkInAt(subuhStart - 1L)
        )

        assertNoCheckIn()
    }

    @Test
    fun exactSubuhStartIsAccepted(): Unit = runBlocking {

        assertEquals(
            CheckInResult.SUCCESS,
            checkInAt(subuhStart)
        )

        val saved = repository.getCheckIns(
            profileId,
            date.toString()
        ).single()

        assertEquals("SUBUH", saved.prayerType)
        assertTrue(saved.isOnTime)
    }

    @Test
    fun oneMillisecondBeforeSunriseIsAccepted():
        Unit = runBlocking {

        assertEquals(
            CheckInResult.SUCCESS,
            checkInAt(sunrise - 1L)
        )

        val saved = repository.getCheckIns(
            profileId,
            date.toString()
        ).single()

        assertEquals(
            sunrise - 1L,
            saved.checkedInAtMillis
        )
    }

    @Test
    fun exactSunriseIsRejected(): Unit = runBlocking {

        assertEquals(
            CheckInResult.TOO_LATE,
            checkInAt(sunrise)
        )

        assertNoCheckIn()
    }

    @Test
    fun afterSunriseBeforeDzuhurIsRejected():
        Unit = runBlocking {

        assertEquals(
            CheckInResult.TOO_LATE,
            checkInAt(sunrise + 60_000L)
        )

        assertNoCheckIn()
    }

    @Test
    fun missingSunriseIsRejectedWithoutDzuhurFallback():
        Unit = runBlocking {

        val schedules = repository.getSchedules(
            profileId,
            date.toString(),
            timeline.locationKey
        )

        // Menyimulasikan jadwal lama hasil migrasi database.
        repository.saveSchedules(
            schedules.map {
                it.copy(sunriseMillis = null)
            }
        )

        assertEquals(
            CheckInResult.INVALID_SCHEDULE,
            checkInAt(subuhStart + 60_000L)
        )

        assertNoCheckIn()

        // Setelah jadwal diperbarui, check-in kembali tersedia.
        store.save(profileId, timeline)

        assertEquals(
            CheckInResult.SUCCESS,
            checkInAt(subuhStart + 60_000L)
        )
    }

    @Test
    fun invalidStoredSunriseIsRejected(): Unit = runBlocking {

        val schedules = repository.getSchedules(
            profileId,
            date.toString(),
            timeline.locationKey
        )

        // Menyimulasikan metadata jadwal rusak secara langsung.
        database.prayerScheduleDao().upsertAll(
            schedules.map { schedule ->
                if (
                    schedule.prayerType == PrayerType.SUBUH.name
                ) {
                    schedule.copy(
                        sunriseMillis = subuhStart - 1L
                    )
                } else {
                    schedule
                }
            }
        )

        assertEquals(
            CheckInResult.INVALID_SCHEDULE,
            checkInAt(subuhStart + 60_000L)
        )

        assertNoCheckIn()
    }
}