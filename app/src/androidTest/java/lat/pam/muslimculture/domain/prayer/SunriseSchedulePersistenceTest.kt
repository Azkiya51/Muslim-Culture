package lat.pam.muslimculture.domain.prayer

import androidx.room.Room
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import kotlinx.coroutines.runBlocking
import lat.pam.muslimculture.data.local.database.MuslimCultureDatabase
import lat.pam.muslimculture.data.model.PrayerType
import lat.pam.muslimculture.data.model.UserLocation
import lat.pam.muslimculture.data.repository.PrayerRepository
import org.junit.After
import org.junit.Assert.*
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import java.time.LocalDate

@RunWith(AndroidJUnit4::class)
class SunriseSchedulePersistenceTest {

    private lateinit var database: MuslimCultureDatabase
    private lateinit var repository: PrayerRepository
    private lateinit var store: PrayerScheduleStore

    private val profileId = "sunrise_test"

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

    @Before
    fun setup() {
        val context = InstrumentationRegistry
            .getInstrumentation()
            .targetContext

        database = Room.inMemoryDatabaseBuilder(
            context,
            MuslimCultureDatabase::class.java
        ).build()

        repository = PrayerRepository(database)
        store = PrayerScheduleStore(repository)
    }

    @After
    fun tearDown() {
        database.close()
    }

    @Test
    fun sunriseIsStoredForThreeDays(): Unit = runBlocking {

        val timeline = PrayerTimeCalculator.timeline(
            jakarta,
            date
        )

        store.save(profileId, timeline)

        for (day in listOf(
            timeline.yesterday,
            timeline.today,
            timeline.tomorrow
        )) {

            val schedules = repository.getSchedules(
                profileId,
                day.date.toString(),
                day.locationKey
            )

            assertEquals(5, schedules.size)

            val subuh = schedules.first {
                it.prayerType == PrayerType.SUBUH.name
            }

            assertEquals(
                day.sunriseMillis,
                requireNotNull(subuh.sunriseMillis)
            )

            assertTrue(
                subuh.sunriseMillis!! >
                    subuh.scheduledAtMillis
            )

            assertTrue(
                schedules.filter {
                    it.prayerType != PrayerType.SUBUH.name
                }.all {
                    it.sunriseMillis == null
                }
            )
        }
    }

    @Test
    fun movingLocationUpdatesTodayButPreservesYesterday():
        Unit = runBlocking {

        val original = PrayerTimeCalculator.timeline(
            jakarta,
            date
        )

        val moved = PrayerTimeCalculator.timeline(
            makassar,
            date
        )

        store.save(profileId, original)
        store.save(profileId, moved)

        val today = repository.getSchedules(
            profileId,
            date.toString(),
            moved.locationKey
        )

        val todaySubuh = today.first {
            it.prayerType == PrayerType.SUBUH.name
        }

        assertEquals(
            moved.today.sunriseMillis,
            requireNotNull(todaySubuh.sunriseMillis)
        )

        val historical = repository.getSchedules(
            profileId,
            original.yesterday.date.toString(),
            original.locationKey
        )

        val historicalSubuh = historical.first {
            it.prayerType == PrayerType.SUBUH.name
        }

        assertEquals(
            original.yesterday.sunriseMillis,
            requireNotNull(historicalSubuh.sunriseMillis)
        )
    }

    @Test
    fun invalidSunriseIsRejected(): Unit = runBlocking {

        val timeline = PrayerTimeCalculator.timeline(
            jakarta,
            date
        )

        store.save(profileId, timeline)

        val schedules = repository.getSchedules(
            profileId,
            date.toString(),
            timeline.locationKey
        )

        val invalidSchedules = schedules.map {

            if (it.prayerType == PrayerType.SUBUH.name) {
                it.copy(
                    sunriseMillis =
                        it.scheduledAtMillis - 60_000L
                )
            } else {
                it
            }
        }

        val result = runCatching {
            repository.saveSchedules(invalidSchedules)
        }

        assertTrue(
            result.exceptionOrNull()
                is IllegalArgumentException
        )

        // Jadwal valid sebelumnya tidak boleh tertimpa.
        val saved = repository.getSchedules(
            profileId,
            date.toString(),
            timeline.locationKey
        ).first {
            it.prayerType == PrayerType.SUBUH.name
        }

        assertEquals(
            timeline.today.sunriseMillis,
            requireNotNull(saved.sunriseMillis)
        )
    }
}