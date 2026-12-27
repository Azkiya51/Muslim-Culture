package lat.pam.muslimculture.domain.streak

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
import java.time.LocalDate

@RunWith(AndroidJUnit4::class)
class OrangeStreakDayWindowResolverTest {

    private lateinit var database: MuslimCultureDatabase
    private lateinit var store: PrayerScheduleStore
    private lateinit var resolver: OrangeStreakDayWindowResolver

    private val profileId = "cross_location_test"
    private val date = LocalDate.of(2026, 12, 27)

    private val jakarta =
        UserLocation(-6.17, 106.82, "Asia/Jakarta")

    private val bandung =
        UserLocation(-6.9175, 107.6191, "Asia/Jakarta")

    private val makassar =
        UserLocation(-5.14, 119.43, "Asia/Makassar")

    @Before
    fun setup() {
        val context = InstrumentationRegistry
            .getInstrumentation()
            .targetContext

        database = Room.inMemoryDatabaseBuilder(
            context,
            MuslimCultureDatabase::class.java
        ).build()

        store = PrayerScheduleStore(
            PrayerRepository(database)
        )

        resolver = OrangeStreakDayWindowResolver(database)
    }

    @After
    fun tearDown() {
        database.close()
    }

    @Test
    fun sameLocationResolvesValidWindow(): Unit =
        runBlocking {

            val timeline =
                PrayerTimeCalculator.timeline(jakarta, date)

            store.save(profileId, timeline)

            val window = requireNotNull(
                resolver.resolve(profileId, date)
            )

            assertEquals(
                timeline.locationKey,
                window.currentLocationKey
            )

            assertEquals(
                timeline.locationKey,
                window.nextLocationKey
            )

            assertTrue(
                window.nextSubuhMillis > window.dayStartMillis
            )
        }

    @Test
    fun differentCitiesResolveValidWindow(): Unit =
        runBlocking {

            val original =
                PrayerTimeCalculator.timeline(bandung, date)

            val moved =
                PrayerTimeCalculator.timeline(
                    jakarta,
                    date.plusDays(1)
                )

            store.save(profileId, original)
            store.save(profileId, moved)

            val window = requireNotNull(
                resolver.resolve(profileId, date)
            )

            assertNotEquals(
                window.currentLocationKey,
                window.nextLocationKey
            )

            assertEquals(
                original.locationKey,
                window.currentLocationKey
            )

            assertEquals(
                moved.locationKey,
                window.nextLocationKey
            )

            assertEquals(
                moved.today.prayers.first {
                    it.type == PrayerType.SUBUH
                }.timeMillis,
                window.nextSubuhMillis
            )
        }

    @Test
    fun differentTimeZonesResolveActualTimestamps(): Unit =
        runBlocking {

            val original =
                PrayerTimeCalculator.timeline(jakarta, date)

            val moved =
                PrayerTimeCalculator.timeline(
                    makassar,
                    date.plusDays(1)
                )

            store.save(profileId, original)
            store.save(profileId, moved)

            val window = requireNotNull(
                resolver.resolve(profileId, date)
            )

            assertEquals(
                "Asia/Jakarta",
                window.currentZoneId
            )

            assertEquals(
                "Asia/Makassar",
                window.nextZoneId
            )

            assertEquals(
                moved.today.prayers.first {
                    it.type == PrayerType.SUBUH
                }.timeMillis,
                window.nextSubuhMillis
            )

            assertTrue(
                window.nextSubuhMillis >
                    original.today.prayers.last().timeMillis
            )
        }

    @Test
    fun smallGpsChangesDoNotBlockRecovery(): Unit =
        runBlocking {

            val updatedLocation =
                UserLocation(-6.1701, 106.8201, "Asia/Jakarta")

            val original =
                PrayerTimeCalculator.timeline(jakarta, date)

            val moved =
                PrayerTimeCalculator.timeline(
                    updatedLocation,
                    date.plusDays(1)
                )

            store.save(profileId, original)
            store.save(profileId, moved)

            val window = requireNotNull(
                resolver.resolve(profileId, date)
            )

            assertNotEquals(
                window.currentLocationKey,
                window.nextLocationKey
            )

            assertEquals(
                window.currentZoneId,
                window.nextZoneId
            )
        }

    @Test
    fun missingNextDayReturnsNull(): Unit =
        runBlocking {

            val timeline =
                PrayerTimeCalculator.timeline(jakarta, date)

            store.save(profileId, timeline)

            assertNull(
                resolver.resolve(
                    profileId,
                    date.plusDays(1)
                )
            )
        }

    @Test
    fun otherProfileCannotUseStoredSchedules(): Unit =
        runBlocking {

            val timeline =
                PrayerTimeCalculator.timeline(jakarta, date)

            store.save(profileId, timeline)

            assertNull(
                resolver.resolve(
                    "different_profile",
                    date
                )
            )
        }
}