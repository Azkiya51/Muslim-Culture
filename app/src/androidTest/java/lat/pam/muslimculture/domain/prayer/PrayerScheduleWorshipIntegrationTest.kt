package lat.pam.muslimculture.domain.prayer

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
import lat.pam.muslimculture.domain.checkin.CheckInResult
import lat.pam.muslimculture.domain.worship.WorshipCoordinator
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
class PrayerScheduleWorshipIntegrationTest {
    private lateinit var database: MuslimCultureDatabase
    private lateinit var repository: PrayerRepository
    private lateinit var store: PrayerScheduleStore
    private lateinit var preferences: PreferencesRepository
    private lateinit var preferencesFile: File
    private lateinit var dataStoreJob: Job

    private val profile = "prayer_worship_integration"
    private val otherProfile = "other_profile"
    private val date = LocalDate.of(2026, 2, 19)
    private val jakarta = UserLocation(-6.17, 106.82, "Asia/Jakarta")
    private val makassar = UserLocation(-5.14, 119.43, "Asia/Makassar")

    @Before
    fun setUp() {
        val context = InstrumentationRegistry.getInstrumentation().targetContext
        database = Room.inMemoryDatabaseBuilder(
            context, MuslimCultureDatabase::class.java
        ).build()
        repository = PrayerRepository(database)
        store = PrayerScheduleStore(repository)
        preferencesFile = File(
            context.cacheDir, "prayer_worship_${UUID.randomUUID()}.preferences_pb"
        )
        dataStoreJob = SupervisorJob()
        val dataStore = PreferenceDataStoreFactory.create(
            scope = CoroutineScope(Dispatchers.IO + dataStoreJob),
            produceFile = { preferencesFile }
        )
        preferences = PreferencesRepository(dataStore)
    }

    @After
    fun tearDown(): Unit = runBlocking {
        dataStoreJob.cancelAndJoin()
        database.close()
        preferencesFile.delete()
        Unit
    }

    private fun coordinatorAt(nowMillis: Long) = WorshipCoordinator(
        database = database,
        preferencesRepository = preferences,
        clock = Clock.fixed(Instant.ofEpochMilli(nowMillis), ZoneOffset.UTC)
    )

    @Test
    fun calculatedScheduleSupportsCheckInAndRejectsWrongProfileOrLocation(): Unit =
        runBlocking {
            val timeline = PrayerTimeCalculator.timeline(jakarta, date)
            store.save(profile, timeline)
            val dzuhur = timeline.today.prayers.first { it.type == PrayerType.DZUHUR }
            val now = dzuhur.timeMillis + 60_000L
            val active = requireNotNull(timeline.statusAt(now).active)
            assertEquals(PrayerType.DZUHUR, active.schedule.type)
            assertEquals(timeline.locationKey, active.locationKey)

            val coordinator = coordinatorAt(now)
            val wrongLocation = PrayerTimeCalculator.timeline(makassar, date).locationKey
            assertNotEquals(active.locationKey, wrongLocation)
            assertEquals(
                CheckInResult.SCHEDULE_NOT_FOUND,
                coordinator.checkIn(
                    otherProfile, active.date, active.schedule.type,
                    active.locationKey, isCongregation = true
                ).result
            )
            assertEquals(
                CheckInResult.SCHEDULE_NOT_FOUND,
                coordinator.checkIn(
                    profile, active.date, active.schedule.type,
                    wrongLocation, isCongregation = true
                ).result
            )
            assertTrue(repository.getCheckIns(profile, date.toString()).isEmpty())
            assertTrue(repository.getCheckIns(otherProfile, date.toString()).isEmpty())

            assertEquals(
                CheckInResult.SUCCESS,
                coordinator.checkIn(
                    profile, active.date, active.schedule.type,
                    active.locationKey, isCongregation = true
                ).result
            )
            val saved = requireNotNull(repository.findCheckIn(
                profile, active.date.toString(), active.schedule.type.name
            ))
            assertEquals(profile, saved.profileId)
            assertEquals(dzuhur.timeMillis, saved.scheduledAtMillis)
            assertEquals(now, saved.checkedInAtMillis)
            assertEquals(timeline.today.zoneId, saved.zoneId)
            assertTrue(saved.isCongregation)

            assertEquals(
                CheckInResult.ALREADY_CHECKED_IN,
                coordinator.checkIn(
                    profile, active.date, active.schedule.type,
                    active.locationKey, isCongregation = true
                ).result
            )
            assertEquals(1, repository.getCheckIns(profile, date.toString()).size)
            assertTrue(repository.getCheckIns(otherProfile, date.toString()).isEmpty())
        }

    @Test
    fun movingLocationRejectsStaleKeyAndUsesUpdatedSchedule(): Unit = runBlocking {
        val previous = PrayerTimeCalculator.timeline(jakarta, date)
        val moved = PrayerTimeCalculator.timeline(makassar, date)
        store.save(profile, previous)
        store.save(profile, moved)

        val prayer = moved.today.prayers.first { it.type == PrayerType.ASHAR }
        val now = prayer.timeMillis + 60_000L
        val active = requireNotNull(moved.statusAt(now).active)
        assertEquals(PrayerType.ASHAR, active.schedule.type)
        val coordinator = coordinatorAt(now)

        assertEquals(
            CheckInResult.SCHEDULE_NOT_FOUND,
            coordinator.checkIn(
                profile, active.date, active.schedule.type,
                previous.locationKey, isCongregation = false
            ).result
        )
        assertEquals(
            CheckInResult.SUCCESS,
            coordinator.checkIn(
                profile, active.date, active.schedule.type,
                active.locationKey, isCongregation = false
            ).result
        )
        val saved = requireNotNull(repository.findCheckIn(
            profile, active.date.toString(), active.schedule.type.name
        ))
        assertEquals(prayer.timeMillis, saved.scheduledAtMillis)
        assertEquals(moved.today.zoneId, saved.zoneId)
        assertEquals(5, repository.getSchedules(
            profile, previous.yesterday.date.toString(), previous.locationKey
        ).size)
        assertTrue(repository.getSchedules(
            profile, previous.yesterday.date.toString(), moved.locationKey
        ).isEmpty())
    }

    @Test
    fun isyaAfterMidnightUsesPreviousDateAndStoredNextSubuh(): Unit = runBlocking {
        val timeline = PrayerTimeCalculator.timeline(jakarta, date)
        store.save(profile, timeline)
        val now = date.plusDays(1).atStartOfDay(ZoneId.of(timeline.today.zoneId))
            .plusMinutes(1).toInstant().toEpochMilli()
        val nextDay = PrayerTimeCalculator.timelineAt(jakarta, now)
        val status = nextDay.statusAt(now)
        val active = requireNotNull(status.active)
        val next = requireNotNull(status.next)
        assertEquals(date, active.date)
        assertEquals(PrayerType.ISYA, active.schedule.type)
        assertEquals(date.plusDays(1), next.date)
        assertEquals(PrayerType.SUBUH, next.schedule.type)
        assertEquals(timeline.locationKey, active.locationKey)
        assertEquals(timeline.tomorrow.prayers.first().timeMillis, next.schedule.timeMillis)

        assertEquals(
            CheckInResult.SUCCESS,
            coordinatorAt(now).checkIn(
                profile, active.date, active.schedule.type,
                active.locationKey, isCongregation = false
            ).result
        )
        val saved = requireNotNull(repository.findCheckIn(
            profile, date.toString(), PrayerType.ISYA.name
        ))
        assertEquals(active.schedule.timeMillis, saved.scheduledAtMillis)
        assertEquals(date.toString(), saved.prayerDate)
        assertTrue(repository.getCheckIns(profile, date.plusDays(1).toString()).isEmpty())
    }
}
