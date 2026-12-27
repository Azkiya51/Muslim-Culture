package lat.pam.muslimculture.ui.home

import androidx.room.Room
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import kotlinx.coroutines.runBlocking
import lat.pam.muslimculture.data.local.database.MuslimCultureDatabase
import lat.pam.muslimculture.data.local.entity.PrayerCheckInEntity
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
import java.time.LocalDate
import java.time.ZoneId

@RunWith(AndroidJUnit4::class)
class HomeRecoveryTest {
    private lateinit var database: MuslimCultureDatabase
    private lateinit var repository: PrayerRepository
    private lateinit var recovery: HomeRecovery

    private val profile = "local-test"
    private val otherProfile = "account-test"
    private val today = LocalDate.of(2026, 12, 27)
    private val zone = ZoneId.of("Asia/Jakarta")
    private val location = UserLocation(
        -6.17, 106.82, zone.id
    )

    @Before
    fun setUp() {
        val context = InstrumentationRegistry
            .getInstrumentation().targetContext

        database = Room.inMemoryDatabaseBuilder(
            context, MuslimCultureDatabase::class.java
        ).build()

        repository = PrayerRepository(database)
        recovery = HomeRecovery(database)
    }

    @After
    fun tearDown() {
        database.close()
    }

    private suspend fun seedCheckIn(
        id: String,
        date: LocalDate
    ) {
        val time = date.atTime(12, 0)
            .atZone(zone).toInstant().toEpochMilli()

        assertTrue(repository.recordCheckIn(
            PrayerCheckInEntity(
                profileId = id,
                prayerDate = date.toString(),
                prayerType = PrayerType.DZUHUR.name,
                scheduledAtMillis = time,
                checkedInAtMillis = time + 60000L,
                zoneId = zone.id,
                isOnTime = true,
                isCongregation = false,
                updatedAtMillis = time + 60000L,
                isSynced = false
            )
        ))
    }

    @Test
    fun newProfileStartsToday(): Unit = runBlocking {
        val result = recovery.contextFor(
            profile, today, zone
        )
        assertEquals(today, result.firstTrackedDate)
    }

    @Test
    fun earliestCheckInDefinesTrackingStart(): Unit = runBlocking {
        seedCheckIn(profile, today.minusDays(2))
        seedCheckIn(profile, today.minusDays(5))

        val result = recovery.contextFor(
            profile, today, zone
        )
        assertEquals(
            today.minusDays(5), result.firstTrackedDate
        )
    }

    @Test
    fun futureCheckInIsIgnored(): Unit = runBlocking {
        seedCheckIn(profile, today.plusDays(2))

        val result = recovery.contextFor(
            profile, today, zone
        )
        assertEquals(today, result.firstTrackedDate)
    }

    @Test
    fun validHistoricalScheduleResolvesLocation(): Unit = runBlocking {
        val timeline = PrayerTimeCalculator.timeline(
            location, today
        )
        PrayerScheduleStore(repository).save(
            profile, timeline
        )

        val result = recovery.contextFor(
            profile, today, zone
        )
        assertEquals(
            timeline.locationKey,
            result.resolveLocationKey(today.minusDays(1))
        )
    }

    @Test
    fun missingScheduleReturnsNull(): Unit = runBlocking {
        val result = recovery.contextFor(
            profile, today, zone
        )
        assertNull(
            result.resolveLocationKey(today.minusDays(5))
        )
    }

    @Test
    fun profileHistoryRemainsIsolated(): Unit = runBlocking {
        seedCheckIn(otherProfile, today.minusDays(10))

        val timeline = PrayerTimeCalculator.timeline(
            location, today
        )
        PrayerScheduleStore(repository).save(
            otherProfile, timeline
        )

        val result = recovery.contextFor(
            profile, today, zone
        )
        assertEquals(today, result.firstTrackedDate)
        assertNull(result.resolveLocationKey(today))
    }

    @Test
    fun historicalLocationSurvivesMove(): Unit = runBlocking {
        val original = PrayerTimeCalculator.timeline(
            location, today
        )
        val moved = PrayerTimeCalculator.timeline(
            UserLocation(-5.14, 119.43, "Asia/Makassar"),
            today
        )

        val store = PrayerScheduleStore(repository)
        store.save(profile, original)
        store.save(profile, moved)

        val result = recovery.contextFor(
            profile, today, ZoneId.of("Asia/Makassar")
        )

        assertEquals(
            original.locationKey,
            result.resolveLocationKey(today.minusDays(1))
        )
        assertEquals(
            moved.locationKey,
            result.resolveLocationKey(today)
        )
    }
}