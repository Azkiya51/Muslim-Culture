package lat.pam.muslimculture.domain.worship

import android.content.Context
import androidx.room.Room
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import kotlinx.coroutines.runBlocking
import lat.pam.muslimculture.data.local.database.MuslimCultureDatabase
import lat.pam.muslimculture.data.local.entity.PrayerCheckInEntity
import lat.pam.muslimculture.data.model.PrayerType
import lat.pam.muslimculture.data.model.UserLocation
import lat.pam.muslimculture.data.repository.PrayerRepository
import lat.pam.muslimculture.data.repository.StreakRepository
import lat.pam.muslimculture.domain.prayer.PrayerScheduleStore
import lat.pam.muslimculture.domain.prayer.PrayerTimeCalculator
import org.junit.After
import org.junit.Assert.*
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import java.time.Clock
import java.time.LocalDate
import java.time.ZoneId
import java.time.ZoneOffset
import java.util.UUID

@RunWith(AndroidJUnit4::class)
class WorshipRecoveryContextProviderTest {

    private lateinit var context: Context

    private lateinit var database: MuslimCultureDatabase

    private lateinit var repository: PrayerRepository

    private lateinit var store: PrayerScheduleStore

    private lateinit var databaseName: String

    private val profileId = "recovery_user"

    private val otherProfile = "other_user"

    private val date = LocalDate.of(
        2026, 12, 27
    )

    private val zone = ZoneId.of("Asia/Jakarta")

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

    private val clock = Clock.fixed(
        date.plusDays(1)
            .atTime(8, 0)
            .atZone(zone)
            .toInstant(),
        ZoneOffset.UTC
    )

    @Before
    fun setup() {

        context = InstrumentationRegistry
            .getInstrumentation()
            .targetContext

        databaseName =
            "recovery-context-${UUID.randomUUID()}.db"

        openDatabase()
    }

    @After
    fun tearDown() {

        database.close()

        context.deleteDatabase(databaseName)
    }

    private fun openDatabase() {

        database = Room.databaseBuilder(
            context,
            MuslimCultureDatabase::class.java,
            databaseName
        ).build()

        repository = PrayerRepository(database)

        store = PrayerScheduleStore(repository)
    }

    private fun provider() =
        WorshipRecoveryContextProvider(
            database = database,
            clock = clock
        )

    private suspend fun seedCheckIn(
        owner: String,
        prayerDate: LocalDate
    ) {

        val timeline = PrayerTimeCalculator.timeline(
            jakarta,
            prayerDate
        )

        val subuh = timeline.today.prayers.first {
            it.type == PrayerType.SUBUH
        }

        val saved = repository.recordCheckIn(
            PrayerCheckInEntity(
                profileId = owner,
                prayerDate = prayerDate.toString(),
                prayerType = PrayerType.SUBUH.name,
                scheduledAtMillis = subuh.timeMillis,
                checkedInAtMillis =
                    subuh.timeMillis + 60_000L,
                zoneId = zone.id,
                isOnTime = true,
                isCongregation = false,
                updatedAtMillis =
                    subuh.timeMillis + 60_000L
            )
        )

        assertTrue(saved)
    }

    @Test
    fun scheduleAloneDoesNotStartTracking():
        Unit = runBlocking {

        val timeline = PrayerTimeCalculator.timeline(
            jakarta,
            date
        )

        store.save(profileId, timeline)

        // Jadwal tersedia tetapi belum pernah check-in.
        assertNull(
            provider().create(
                profileId,
                zone
            )
        )
    }

    @Test
    fun firstCheckInDeterminesTrackingDate():
        Unit = runBlocking {

        val timeline = PrayerTimeCalculator.timeline(
            jakarta,
            date
        )

        store.save(profileId, timeline)

        seedCheckIn(profileId, date)

        val recovery = requireNotNull(
            provider().create(
                profileId,
                zone
            )
        )

        assertEquals(
            date,
            recovery.firstTrackedDate
        )

        assertEquals(
            timeline.locationKey,
            recovery.resolveLocationKey(date)
        )
    }

    @Test
    fun profilesHaveIndependentTrackingDates():
        Unit = runBlocking {

        val previous = date.minusDays(2)

        seedCheckIn(profileId, date)

        seedCheckIn(otherProfile, previous)

        val first = requireNotNull(
            provider().create(
                profileId,
                zone
            )
        )

        val second = requireNotNull(
            provider().create(
                otherProfile,
                zone
            )
        )

        assertEquals(
            date,
            first.firstTrackedDate
        )

        assertEquals(
            previous,
            second.firstTrackedDate
        )
    }

    @Test
    fun recoveryContextSurvivesDatabaseReopen():
        Unit = runBlocking {

        val timeline = PrayerTimeCalculator.timeline(
            jakarta,
            date
        )

        store.save(profileId, timeline)

        seedCheckIn(profileId, date)

        // Menyimulasikan proses aplikasi ditutup.
        database.close()

        // Membuka kembali database yang sama.
        openDatabase()

        val recovery = requireNotNull(
            provider().create(
                profileId,
                zone
            )
        )

        assertEquals(
            date,
            recovery.firstTrackedDate
        )

        assertEquals(
            timeline.locationKey,
            recovery.resolveLocationKey(date)
        )
    }

    @Test
    fun missingHistoricalScheduleReturnsNull():
        Unit = runBlocking {

        // Menyimulasikan riwayat check-in yang belum
        // memiliki jadwal historis lengkap.
        seedCheckIn(profileId, date)

        val recovery = requireNotNull(
            provider().create(
                profileId,
                zone
            )
        )

        assertNull(
            recovery.resolveLocationKey(date)
        )
    }

    @Test
    fun differentLocationAcrossDaysDefersRecovery():
        Unit = runBlocking {

        val original = PrayerTimeCalculator.timeline(
            jakarta,
            date
        )

        val moved = PrayerTimeCalculator.timeline(
            makassar,
            date.plusDays(1)
        )

        store.save(profileId, original)

        seedCheckIn(profileId, date)

        store.save(profileId, moved)

        val recovery = requireNotNull(
            provider().create(
                profileId,
                ZoneId.of("Asia/Makassar")
            )
        )

        // Hari ibadah dan hari berikutnya menggunakan
        // lokasi berbeda. Jangan menebak batas hari.
        assertNull(
            recovery.resolveLocationKey(date)
        )
    }

    @Test
    fun finalizedDateDeterminesNextRecoveryDate():
        Unit = runBlocking {

        val streakRepository =
            StreakRepository(database)

        streakRepository.updateState(profileId) {

            it.copy(
                dailyOrangeStreak = 5,
                lastFinalizedPrayerDate =
                    date.minusDays(1).toString()
            )
        }

        val recovery = requireNotNull(
            provider().create(
                profileId,
                zone
            )
        )

        assertEquals(
            date,
            recovery.firstTrackedDate
        )

        assertEquals(
            5,
            streakRepository.getState(profileId)
                .dailyOrangeStreak
        )
    }
}