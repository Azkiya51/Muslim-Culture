
package lat.pam.muslimculture.data.worker

import android.os.SystemClock
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import androidx.work.WorkInfo
import androidx.work.WorkManager
import com.google.android.gms.tasks.Tasks
import com.google.firebase.auth.FirebaseAuth
import com.google.firebase.firestore.FirebaseFirestore
import lat.pam.muslimculture.data.local.database.MuslimCultureDatabase
import lat.pam.muslimculture.data.local.entity.PrayerCheckInEntity
import lat.pam.muslimculture.data.repository.PrayerRepository
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import java.util.UUID
import java.util.concurrent.TimeUnit

@RunWith(AndroidJUnit4::class)
class FirestoreSyncWorkManagerTest {

    private lateinit var auth: FirebaseAuth
    private lateinit var firestore: FirebaseFirestore
    private lateinit var workManager: WorkManager

    private val uniqueWorkName = "firestore_pending_sync"

    @Before
    fun setUp() {
        val context = InstrumentationRegistry
            .getInstrumentation()
            .targetContext

        auth = FirebaseAuth.getInstance()
        firestore = FirebaseFirestore.getInstance()
        workManager = WorkManager.getInstance(context)

        auth.signOut()

        workManager
            .cancelUniqueWork(uniqueWorkName)
            .result
            .get(10, TimeUnit.SECONDS)
    }

    @After
    fun tearDown() {
        auth.signOut()
    }

    private fun createAccount(): String {
        val email = "workmanager-${UUID.randomUUID()}@example.test"

        return Tasks.await(
            auth.createUserWithEmailAndPassword(
                email,
                "TestPassword123!"
            )
        ).user!!.uid
    }

    private fun createPendingCheckIn(
        uid: String,
        date: String,
        prayerType: String
    ): PrayerCheckInEntity {
        val timestamp = System.currentTimeMillis()

        return PrayerCheckInEntity(
            profileId = uid,
            prayerDate = date,
            prayerType = prayerType,
            scheduledAtMillis = timestamp,
            checkedInAtMillis = timestamp,
            zoneId = "Asia/Jakarta",
            isOnTime = true,
            isCongregation = false,
            jamaType = null,
            updatedAtMillis = timestamp,
            isSynced = false
        )
    }

    private fun waitForWorkState(
        expectedState: WorkInfo.State,
        timeoutMinutes: Long
    ): WorkInfo? {
        val deadline = SystemClock.elapsedRealtime() +
            TimeUnit.MINUTES.toMillis(timeoutMinutes)

        while (SystemClock.elapsedRealtime() < deadline) {
            val workInfo = workManager
                .getWorkInfosForUniqueWork(uniqueWorkName)
                .get(10, TimeUnit.SECONDS)
                .firstOrNull()

            if (workInfo?.state == expectedState) {
                return workInfo
            }

            if (
                workInfo?.state == WorkInfo.State.FAILED ||
                workInfo?.state == WorkInfo.State.CANCELLED
            ) {
                return workInfo
            }

            SystemClock.sleep(500)
        }

        return workManager
            .getWorkInfosForUniqueWork(uniqueWorkName)
            .get(10, TimeUnit.SECONDS)
            .firstOrNull()
    }

    @Test
    fun scheduledWorkUploadsPendingCheckInSuccessfully() = runBlocking {
        val context = InstrumentationRegistry
            .getInstrumentation()
            .targetContext

        val uid = createAccount()
        val prayerRepository = PrayerRepository(
            MuslimCultureDatabase.getInstance(context)
        )

        val checkIn = createPendingCheckIn(
            uid = uid,
            date = "2026-12-27",
            prayerType = "SUBUH"
        )

        assertTrue(
            prayerRepository.recordCheckIn(checkIn)
        )

        SyncScheduler.enqueueOneTimeSync(context)

        val finalWorkInfo = waitForWorkState(
            WorkInfo.State.SUCCEEDED,
            2
        )

        assertEquals(
            WorkInfo.State.SUCCEEDED,
            finalWorkInfo?.state
        )

        val cloudCheckIn = Tasks.await(
            firestore
                .collection("users")
                .document(uid)
                .collection("prayerCheckIns")
                .document("2026-12-27_SUBUH")
                .get()
        )

        assertTrue(cloudCheckIn.exists())

        assertEquals(
            "2026-12-27",
            cloudCheckIn.getString("prayerDate")
        )

        assertTrue(
            prayerRepository.getPendingSync(uid).isEmpty()
        )
    }

    @Test
    fun scheduledWorkWaitsForNetworkAndUploadsWhenOnline() = runBlocking {
        val context = InstrumentationRegistry
            .getInstrumentation()
            .targetContext

        val uid = createAccount()
        val prayerRepository = PrayerRepository(
            MuslimCultureDatabase.getInstance(context)
        )

        val checkIn = createPendingCheckIn(
            uid = uid,
            date = "2026-12-27",
            prayerType = "DZUHUR"
        )

        assertTrue(
            prayerRepository.recordCheckIn(checkIn)
        )

        SyncScheduler.enqueueOneTimeSync(context)

        val enqueuedWork = waitForWorkState(
            WorkInfo.State.ENQUEUED,
            1
        )

        assertEquals(
            "Worker harus tetap ENQUEUED ketika perangkat offline.",
            WorkInfo.State.ENQUEUED,
            enqueuedWork?.state
        )

        val completedWork = waitForWorkState(
            WorkInfo.State.SUCCEEDED,
            3
        )

        assertEquals(
            "Worker harus SUCCEEDED setelah koneksi dipulihkan.",
            WorkInfo.State.SUCCEEDED,
            completedWork?.state
        )

        val cloudCheckIn = Tasks.await(
            firestore
                .collection("users")
                .document(uid)
                .collection("prayerCheckIns")
                .document("2026-12-27_DZUHUR")
                .get()
        )

        assertTrue(
            "Check-in harus berhasil masuk ke Firestore.",
            cloudCheckIn.exists()
        )

        assertTrue(
            "Tidak boleh ada check-in yang tertinggal pending.",
            prayerRepository.getPendingSync(uid).isEmpty()
        )
    }
}
