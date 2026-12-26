package lat.pam.muslimculture.domain.prayer

import androidx.room.Room
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import kotlinx.coroutines.runBlocking
import lat.pam.muslimculture.data.local.database.MuslimCultureDatabase
import lat.pam.muslimculture.data.model.UserLocation
import lat.pam.muslimculture.data.repository.PrayerRepository
import org.junit.Assert.*
import org.junit.Test
import org.junit.runner.RunWith
import java.time.LocalDate

@RunWith(AndroidJUnit4::class)
class PrayerScheduleStoreTest {
    @Test fun storesFiveTimesPerDayAndUpdatesFutureWithoutOverwritingHistory() = runBlocking {
        val db = Room.inMemoryDatabaseBuilder(
            InstrumentationRegistry.getInstrumentation().targetContext,
            MuslimCultureDatabase::class.java
        ).build()
        try {
            val profile = "profile_location_test"
            val repository = PrayerRepository(db)
            val store = PrayerScheduleStore(repository)
            val date = LocalDate.of(2026, 2, 19)
            val jakarta = PrayerTimeCalculator.timeline(
                UserLocation(-6.17, 106.82, "Asia/Jakarta"), date
            )
            store.save(profile, jakarta)
            for (day in listOf(jakarta.yesterday, jakarta.today, jakarta.tomorrow)) {
                val saved = repository.getSchedules(profile, day.date.toString(), day.locationKey)
                assertEquals(5, saved.size)
                assertEquals(day.prayers.map { it.timeMillis }, saved.map { it.scheduledAtMillis })
                assertEquals(day.prayers.map { it.type.name }, saved.map { it.prayerType })
                assertTrue(saved.all { it.zoneId == day.zoneId })
            }

            // Re-saving is an upsert, not duplication.
            store.save(profile, jakarta)
            assertEquals(5, repository.getSchedules(profile, date.toString(), jakarta.locationKey).size)

            val moved = PrayerTimeCalculator.timeline(
                UserLocation(-5.14, 119.43, "Asia/Makassar"), date
            )
            store.save(profile, moved)
            assertEquals(5, repository.getSchedules(profile, date.toString(), moved.locationKey).size)
            assertEquals(0, repository.getSchedules(profile, date.toString(), jakarta.locationKey).size)
            assertEquals(5, repository.getSchedules(
                profile, date.minusDays(1).toString(), jakarta.locationKey).size)
            assertEquals(0, repository.getSchedules(
                profile, date.minusDays(1).toString(), moved.locationKey).size)
            assertTrue(repository.getSchedules("other_profile", date.toString(), moved.locationKey).isEmpty())
        } finally {
            db.close()
        }
    }
}
