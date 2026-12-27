
package lat.pam.muslimculture.data.worker

import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import androidx.work.ListenableWorker
import androidx.work.testing.TestListenableWorkerBuilder
import com.google.android.gms.tasks.Tasks
import com.google.firebase.auth.FirebaseAuth
import com.google.firebase.firestore.FirebaseFirestore
import lat.pam.muslimculture.data.local.database.MuslimCultureDatabase
import lat.pam.muslimculture.data.local.entity.PrayerCheckInEntity
import lat.pam.muslimculture.data.repository.FirestoreSyncRepository
import lat.pam.muslimculture.data.repository.PrayerRepository
import lat.pam.muslimculture.data.repository.StreakRepository
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import java.util.UUID
import java.util.concurrent.atomic.AtomicBoolean

@RunWith(AndroidJUnit4::class)
class FirestoreSyncWorkerTest {

    private lateinit var auth: FirebaseAuth
    private lateinit var firestore: FirebaseFirestore

    @Before
    fun setUp() {
        auth = FirebaseAuth.getInstance()
        firestore = FirebaseFirestore.getInstance()
        auth.signOut()
    }

    @After
    fun tearDown() {
        auth.signOut()
    }

    private fun createAccount(): String {
        val email = "worker-${UUID.randomUUID()}@example.test"

        val result = Tasks.await(
            auth.createUserWithEmailAndPassword(
                email,
                "TestPassword123!"
            )
        )

        return result.user!!.uid
    }

    private fun createCheckIn(
        uid: String,
        date: String,
        scheduledAtMillis: Long,
        checkedInAtMillis: Long
    ) = PrayerCheckInEntity(
        profileId = uid,
        prayerDate = date,
        prayerType = "SUBUH",
        scheduledAtMillis = scheduledAtMillis,
        checkedInAtMillis = checkedInAtMillis,
        zoneId = "Asia/Jakarta",
        isOnTime = true,
        isCongregation = false,
        jamaType = null,
        updatedAtMillis = checkedInAtMillis,
        isSynced = false
    )

    @Test
    fun workerReturnsSuccessWhenNoUserIsLoggedIn(): Unit = runBlocking {
        assertEquals(null, auth.currentUser)

        val context = InstrumentationRegistry
            .getInstrumentation()
            .targetContext

        val worker = TestListenableWorkerBuilder<FirestoreSyncWorker>(
            context
        ).build()

        val result = worker.doWork()

        assertEquals(
            ListenableWorker.Result.success(),
            result
        )
    }

    @Test
    fun workerReturnsRetryWhenSyncThrowsException(): Unit = runBlocking {
        val result = executeSyncWithRetry {
            throw IllegalStateException("Simulated sync failure")
        }

        assertEquals(
            ListenableWorker.Result.retry(),
            result
        )
    }

    @Test
    fun workerUploadsPendingCheckInForAuthenticatedUser(): Unit =
        runBlocking {
            val context = InstrumentationRegistry
                .getInstrumentation()
                .targetContext

            val uid = createAccount()

            val database = MuslimCultureDatabase.getInstance(context)
            val prayerRepository = PrayerRepository(database)

            val checkIn = createCheckIn(
                uid = uid,
                date = "2026-12-25",
                scheduledAtMillis = 1798150000000L,
                checkedInAtMillis = 1798150100000L
            )

            assertTrue(
                "Check-in pending harus berhasil disimpan ke Room.",
                prayerRepository.recordCheckIn(checkIn)
            )

            val worker = TestListenableWorkerBuilder<FirestoreSyncWorker>(
                context
            ).build()

            val result = worker.doWork()

            assertEquals(
                ListenableWorker.Result.success(),
                result
            )

            val cloudCheckIn = Tasks.await(
                firestore
                    .collection("users")
                    .document(uid)
                    .collection("prayerCheckIns")
                    .document("2026-12-25_SUBUH")
                    .get()
            )

            assertTrue(
                "Check-in harus berhasil diunggah ke Firestore.",
                cloudCheckIn.exists()
            )

            assertEquals(
                "SUBUH",
                cloudCheckIn.getString("prayerType")
            )

            assertEquals(
                "2026-12-25",
                cloudCheckIn.getString("prayerDate")
            )

            assertTrue(
                "Check-in lokal seharusnya sudah tidak pending.",
                prayerRepository.getPendingSync(uid).isEmpty()
            )

            assertEquals(uid, auth.currentUser?.uid)
        }

    @Test
    fun newCheckInDuringSyncRemainsPendingAndIsUploadedOnRetry(): Unit =
        runBlocking {
            val context = InstrumentationRegistry
                .getInstrumentation()
                .targetContext

            val uid = createAccount()

            val database = MuslimCultureDatabase.getInstance(context)
            val prayerRepository = PrayerRepository(database)
            val streakRepository = StreakRepository(database)

            val firstCheckIn = createCheckIn(
                uid = uid,
                date = "2026-12-25",
                scheduledAtMillis = 1798150000000L,
                checkedInAtMillis = 1798150100000L
            )

            val secondCheckIn = createCheckIn(
                uid = uid,
                date = "2026-12-26",
                scheduledAtMillis = 1798236400000L,
                checkedInAtMillis = 1798236500000L
            )

            assertTrue(
                prayerRepository.recordCheckIn(firstCheckIn)
            )

            val secondCheckInInserted = AtomicBoolean(false)

            val syncRepository = FirestoreSyncRepository(
                context = context,
                prayerRepository = prayerRepository,
                streakRepository = streakRepository,
                firebaseAuth = auth,
                firestore = firestore,
                transactionWriter = { _, _, _ ->
                    if (
                        secondCheckInInserted.compareAndSet(
                            false,
                            true
                        )
                    ) {
                        assertTrue(
                            "Check-in baru harus berhasil disimpan saat sync berjalan.",
                            prayerRepository.recordCheckIn(secondCheckIn)
                        )
                    }

                    true
                }
            )

            val firstAttempt = executeSyncWithRetry {
                syncRepository.syncPendingData(
                    profileId = uid,
                    expectedUid = uid
                )

                prayerRepository.getPendingSync(uid).isNotEmpty() ||
                    streakRepository.getPendingSync(uid) != null
            }

            assertEquals(
                "Worker harus meminta retry karena ada data baru yang masih pending.",
                ListenableWorker.Result.retry(),
                firstAttempt
            )

            val pendingAfterFirstAttempt =
                prayerRepository.getPendingSync(uid)

            assertTrue(
                "Check-in pertama harus sudah tersinkron.",
                pendingAfterFirstAttempt.none {
                    it.prayerDate == "2026-12-25"
                }
            )

            assertTrue(
                "Check-in kedua harus masih pending.",
                pendingAfterFirstAttempt.any {
                    it.prayerDate == "2026-12-26"
                }
            )

            val secondAttempt = executeSyncWithRetry {
                syncRepository.syncPendingData(
                    profileId = uid,
                    expectedUid = uid
                )

                prayerRepository.getPendingSync(uid).isNotEmpty() ||
                    streakRepository.getPendingSync(uid) != null
            }

            assertEquals(
                "Retry berikutnya harus berhasil setelah semua data terunggah.",
                ListenableWorker.Result.success(),
                secondAttempt
            )

            assertTrue(
                "Semua check-in harus sudah tidak pending.",
                prayerRepository.getPendingSync(uid).isEmpty()
            )

            assertTrue(secondCheckInInserted.get())
            assertEquals(uid, auth.currentUser?.uid)
        }
}
