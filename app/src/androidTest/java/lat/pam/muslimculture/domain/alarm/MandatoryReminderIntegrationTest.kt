package lat.pam.muslimculture.domain.alarm

import androidx.datastore.preferences.core.PreferenceDataStoreFactory
import androidx.room.Room
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancelAndJoin
import kotlinx.coroutines.runBlocking
import lat.pam.muslimculture.data.local.database.MuslimCultureDatabase
import lat.pam.muslimculture.data.local.preferences.PreferencesRepository
import lat.pam.muslimculture.data.model.PrayerType
import lat.pam.muslimculture.data.model.UserLocation
import lat.pam.muslimculture.data.repository.PrayerRepository
import lat.pam.muslimculture.domain.checkin.CheckInResult
import lat.pam.muslimculture.domain.prayer.PrayerScheduleStore
import lat.pam.muslimculture.domain.prayer.PrayerTimeCalculator
import lat.pam.muslimculture.domain.udzur.MandatoryReminderGate
import lat.pam.muslimculture.domain.worship.WorshipCoordinator
import org.junit.Assert.*
import org.junit.Test
import org.junit.runner.RunWith
import java.io.File
import java.time.Clock
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneOffset
import java.util.UUID

@RunWith(AndroidJUnit4::class)
class MandatoryReminderIntegrationTest {
    @Test fun udzurCheckInAndOtherProfilesGateRemindersCorrectly(): Unit = runBlocking {
        val context = InstrumentationRegistry.getInstrumentation().targetContext
        val db = Room.inMemoryDatabaseBuilder(context, MuslimCultureDatabase::class.java).build()
        val job = SupervisorJob()
        val file = File(context.cacheDir, "alarm_gate_${UUID.randomUUID()}.preferences_pb")
        try {
            val store = PreferenceDataStoreFactory.create(
                scope = CoroutineScope(Dispatchers.IO + job),
                produceFile = { file }
            )
            val preferences = PreferencesRepository(store)
            val repository = PrayerRepository(db)
            val gate = MandatoryReminderGate(preferences)
            val eligibility = MandatoryReminderEligibility(gate, repository)
            val profile = "profile-a"
            val anotherProfile = "profile-b"
            val date = LocalDate.of(2026, 2, 19)
            val type = PrayerType.DZUHUR
            val timeline = PrayerTimeCalculator.timeline(
                UserLocation(-6.1667, 106.8167, "Asia/Jakarta"), date
            )
            PrayerScheduleStore(repository).save(profile, timeline)
            val ts = timeline.today.prayers.first { it.type == type }.timeMillis
            fun worshipAt(millis: Long) = WorshipCoordinator(
                db, preferences, Clock.fixed(Instant.ofEpochMilli(millis), ZoneOffset.UTC)
            )

            preferences.setNotificationsEnabled(profile, true)
            preferences.setNotificationsEnabled(anotherProfile, true)
            assertTrue(eligibility.canSend(profile, date, type))

            worshipAt(ts + 60_000).setUdzurActive(profile, true)
            assertFalse(eligibility.canSend(profile, date, type))
            assertTrue(eligibility.canSend(anotherProfile, date, type))

            worshipAt(ts + 120_000).setUdzurActive(profile, false)
            assertTrue(eligibility.canSend(profile, date, type))

            val result = worshipAt(ts + 180_000).checkIn(
                profileId = profile, prayerDate = date, prayerType = type,
                locationKey = timeline.locationKey, isCongregation = false
            )
            assertEquals(CheckInResult.SUCCESS, result.result)
            assertNotNull(repository.findCheckIn(profile, date.toString(), type.name))
            assertFalse(eligibility.canSend(profile, date, type))
            assertTrue(eligibility.canSend(anotherProfile, date, type))
            preferences.setNotificationsEnabled(anotherProfile, false)
            assertFalse(eligibility.canSend(anotherProfile, date, type))
        } finally {
            db.close()
            job.cancelAndJoin()
            file.delete()
        }
    }
}
