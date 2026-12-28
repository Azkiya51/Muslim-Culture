package lat.pam.muslimculture.data.repository

import android.content.Context
import android.os.SystemClock
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.work.WorkInfo
import androidx.work.WorkManager
import com.google.android.gms.tasks.Tasks
import com.google.firebase.auth.FirebaseAuth
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import lat.pam.muslimculture.data.local.database.MuslimCultureDatabase
import lat.pam.muslimculture.data.local.entity.PrayerCheckInEntity
import lat.pam.muslimculture.data.local.entity.PrayerScheduleEntity
import lat.pam.muslimculture.data.local.entity.StreakStateEntity
import lat.pam.muslimculture.data.local.preferences.PreferencesRepository
import lat.pam.muslimculture.data.worker.SyncScheduler
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import java.util.UUID
import java.util.concurrent.CountDownLatch
import java.util.concurrent.TimeUnit

@RunWith(AndroidJUnit4::class)
class AccountDeletionRecoveryFlowTest {
    private lateinit var context: Context
    private lateinit var auth: FirebaseAuth

    @Before
    fun setUp() {
        context = ApplicationProvider.getApplicationContext()
        auth = FirebaseAuth.getInstance()
        auth.signOut()
    }

    @After
    fun tearDown() {
        auth.signOut()
    }

    @Test
    fun wrongPasswordRestoresSyncAndAmbiguousSuccessReconcilesLocalDeletion() = runBlocking {
        val password = "TestPassword123!"
        val emailA = "delete-a-${UUID.randomUUID()}@example.test"
        val emailB = "delete-b-${UUID.randomUUID()}@example.test"
        val guestUid = "local-delete-flow-${UUID.randomUUID()}"
        val uidB = Tasks.await(auth.createUserWithEmailAndPassword(emailB, password)).user!!.uid
        auth.signOut()
        val uidA = Tasks.await(auth.createUserWithEmailAndPassword(emailA, password)).user!!.uid

        val database = MuslimCultureDatabase.getInstance(context)
        val date = "2026-12-28"
        val now = System.currentTimeMillis()
        val checkIns = database.prayerCheckInDao()
        val streaks = database.streakStateDao()
        for (uid in listOf(uidA, uidB, guestUid)) {
            checkIns.upsert(
                PrayerCheckInEntity(
                    profileId = uid,
                    prayerDate = date,
                    prayerType = "SUBUH",
                    scheduledAtMillis = now,
                    checkedInAtMillis = now,
                    zoneId = "Asia/Jakarta",
                    isOnTime = true,
                    updatedAtMillis = now,
                    isSynced = false
                )
            )
            streaks.upsert(
                StreakStateEntity(
                    profileId = uid,
                    dailyOrangeStreak = 2,
                    onTimeBlueStreak = 1,
                    lastFinalizedPrayerDate = date,
                    updatedAtMillis = now,
                    isSynced = false
                )
            )
        }
        database.prayerScheduleDao().upsertAll(
            listOf(
                PrayerScheduleEntity(
                    profileId = uidA,
                    prayerDate = date,
                    prayerType = "SUBUH",
                    scheduledAtMillis = now,
                    zoneId = "Asia/Jakarta",
                    locationKey = "local-cache-key",
                    calculatedAtMillis = now
                )
            )
        )
        val preferences = PreferencesRepository(context)
        preferences.setUdzurActive(uidA, true, now)
        preferences.setSafarActive(uidA, true)
        preferences.setUdzurActive(guestUid, true, now)
        preferences.setSafarActive(uidB, true)

        val repository = UserRepository(context)
        val failureLatch = CountDownLatch(1)
        var wrongPasswordError: String? = null
        repository.deleteCurrentAccount("wrong-password") { result ->
            wrongPasswordError = result.exceptionOrNull()?.message
            failureLatch.countDown()
        }
        assertTrue(failureLatch.await(30, TimeUnit.SECONDS))
        assertNotNull(wrongPasswordError)
        assertFalse(SyncScheduler.isDeletionInProgress(context, uidA))
        assertTrue(auth.currentUser?.uid == uidA)

        // Model process death after the request was sent but before its response
        // was received. The recreated repository resumes from persisted IN_FLIGHT.
        val recoveryStore = AccountDeletionRecoveryStore(context)
        val recoveryRecord = recoveryStore.begin(uidA).copy(state = AccountDeletionRecoveryState.IN_FLIGHT)
        recoveryStore.set(uidA, recoveryRecord)
        SyncScheduler.markDeletionInProgress(context, uidA)
        val ignoredResponseLatch = CountDownLatch(1)
        var ignoredResponseError: String? = null
        FirebaseAuthRepository(auth).retryAccountDeletion(
            uidA,
            recoveryRecord.requestId,
            recoveryRecord.recoveryToken
        ) { result ->
            ignoredResponseError = result.exceptionOrNull()?.message
            ignoredResponseLatch.countDown()
        }
        assertTrue("Server deletion request should finish.", ignoredResponseLatch.await(30, TimeUnit.SECONDS))
        assertNull("Server deletion should succeed: $ignoredResponseError", ignoredResponseError)
        // Simulate the server response being lost and Firebase session expiring
        // before the application is opened again.
        auth.signOut()

        // Leave the persisted state IN_FLIGHT as if the process lost the success
        // response, then have the recreated repository reconcile idempotently.
        UserRepository(context).resumePendingAccountDeletion()

        val deadline = SystemClock.elapsedRealtime() + TimeUnit.SECONDS.toMillis(60)
        while (SystemClock.elapsedRealtime() < deadline && auth.currentUser?.uid == uidA) {
            SystemClock.sleep(250)
        }

        while (SystemClock.elapsedRealtime() < deadline && checkIns.getAllByProfile(uidA).isNotEmpty()) {
            SystemClock.sleep(250)
        }
        assertNull("Sesi harus tetap hilang setelah rekonsiliasi.", auth.currentUser)
        assertEquals(0, checkIns.getAllByProfile(uidA).size)
        assertNull(streaks.getState(uidA))
        assertFalse(preferences.getUdzurHistory(uidA).isActive)
        assertFalse(preferences.observePreferences(uidA).first().isSafarActive)

        assertEquals(1, checkIns.getAllByProfile(uidB).size)
        assertNotNull(streaks.getState(uidB))
        assertTrue(preferences.observePreferences(uidB).first().isSafarActive)
        assertEquals(1, checkIns.getAllByProfile(guestUid).size)
        assertNotNull(streaks.getState(guestUid))
        assertTrue(preferences.getUdzurHistory(guestUid).isActive)
        assertEquals(1, database.prayerScheduleDao().countByDate(uidA, date))

        // A new authenticated UID can schedule both unique works immediately,
        // while the deleted UID's persisted guard remains in place.
        Tasks.await(auth.signInWithEmailAndPassword(emailB, password))
        repository.scheduleSyncForAuthenticatedAccount(uidB)
        assertTrue(SyncScheduler.isDeletionInProgress(context, uidA))
        val workManager = WorkManager.getInstance(context)
        val oneTime = workManager.getWorkInfosForUniqueWork("firestore_pending_sync")
            .get(10, TimeUnit.SECONDS)
        val periodic = workManager.getWorkInfosForUniqueWork("firestore_periodic_sync")
            .get(10, TimeUnit.SECONDS)
        assertTrue(oneTime.any {
            it.state in setOf(WorkInfo.State.ENQUEUED, WorkInfo.State.RUNNING, WorkInfo.State.SUCCEEDED)
        })
        assertTrue(periodic.any {
            it.state == WorkInfo.State.ENQUEUED || it.state == WorkInfo.State.RUNNING
        })
    }
}
