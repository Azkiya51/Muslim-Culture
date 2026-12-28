package lat.pam.muslimculture

import android.content.Context
import androidx.room.Room
import androidx.room.withTransaction
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import kotlinx.coroutines.runBlocking
import lat.pam.muslimculture.data.local.database.MuslimCultureDatabase
import lat.pam.muslimculture.data.local.entity.PrayerCheckInEntity
import lat.pam.muslimculture.data.local.entity.PrayerScheduleEntity
import lat.pam.muslimculture.data.local.entity.StreakStateEntity
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith

@RunWith(AndroidJUnit4::class)
class LocalAccountDeletionIsolationTest {

    private lateinit var database: MuslimCultureDatabase

    @Before
    fun setUp() {
        val context = ApplicationProvider.getApplicationContext<Context>()
        database = Room.inMemoryDatabaseBuilder(
            context,
            MuslimCultureDatabase::class.java
        )
            .allowMainThreadQueries()
            .build()
    }

    @After
    fun tearDown() {
        database.close()
    }

    private suspend fun cleanupAccountData(uid: String) {
        require(uid.isNotBlank() && !uid.startsWith("local-")) {
            "Tidak boleh menghapus data profil guest atau ID kosong."
        }
        database.withTransaction {
            database.prayerCheckInDao().deleteByProfile(uid)
            database.streakStateDao().deleteByProfile(uid)
        }
    }

    @Test
    fun deleteByProfileRemovesOnlyTargetUidAndPreservesGuestOtherUidAndSchedules() = runBlocking {
        val deletedUid = "uid-deleted"
        val guestUid = "local-guest-test"
        val otherUid = "uid-other"
        val date = "2026-12-27"
        val now = 1_766_600_000_000L

        val checkInDao = database.prayerCheckInDao()
        val streakDao = database.streakStateDao()
        val scheduleDao = database.prayerScheduleDao()

        listOf(deletedUid, guestUid, otherUid).forEach { profileId ->
            checkInDao.upsert(
                PrayerCheckInEntity(
                    profileId = profileId,
                    prayerDate = date,
                    prayerType = "SUBUH",
                    scheduledAtMillis = now,
                    checkedInAtMillis = now + 60_000L,
                    zoneId = "Asia/Jakarta",
                    isOnTime = true,
                    updatedAtMillis = now,
                    isSynced = false
                )
            )
            streakDao.upsert(
                StreakStateEntity(
                    profileId = profileId,
                    dailyOrangeStreak = 3,
                    onTimeBlueStreak = 2,
                    lastFinalizedPrayerDate = date,
                    updatedAtMillis = now,
                    isSynced = false
                )
            )
            scheduleDao.upsertAll(
                listOf(
                    PrayerScheduleEntity(
                        profileId = profileId,
                        prayerDate = date,
                        prayerType = "SUBUH",
                        scheduledAtMillis = now,
                        zoneId = "Asia/Jakarta",
                        locationKey = "jakarta",
                        calculatedAtMillis = now
                    )
                )
            )
        }

        cleanupAccountData(deletedUid)

        // Target UID check-ins and streak removed
        assertEquals(0, checkInDao.getAllByProfile(deletedUid).size)
        assertNull(streakDao.getState(deletedUid))

        // Guest and other UID check-ins and streaks intact
        assertEquals(1, checkInDao.getAllByProfile(guestUid).size)
        assertNotNull(streakDao.getState(guestUid))
        assertEquals(1, checkInDao.getAllByProfile(otherUid).size)
        assertNotNull(streakDao.getState(otherUid))

        // PrayerScheduleEntity untouched for all three profiles
        assertEquals(1, scheduleDao.countByDate(deletedUid, date))
        assertEquals(1, scheduleDao.countByDate(guestUid, date))
        assertEquals(1, scheduleDao.countByDate(otherUid, date))
    }

    @Test(expected = IllegalArgumentException::class)
    fun cleanupRejectsBlankProfileId() = runBlocking {
        cleanupAccountData("   ")
    }

    @Test(expected = IllegalArgumentException::class)
    fun cleanupRejectsLocalGuestProfileId() = runBlocking {
        cleanupAccountData("local-guest-test")
    }
}
