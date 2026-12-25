package lat.pam.muslimculture.data.repository

import androidx.room.Room
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import com.google.android.gms.tasks.Tasks
import com.google.firebase.auth.FirebaseAuth
import com.google.firebase.firestore.DocumentReference
import com.google.firebase.firestore.FirebaseFirestore
import lat.pam.muslimculture.data.local.database.MuslimCultureDatabase
import lat.pam.muslimculture.data.local.entity.PrayerCheckInEntity
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.async
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.BeforeClass
import org.junit.Test
import org.junit.runner.RunWith
import java.util.UUID

@RunWith(AndroidJUnit4::class)
class FirestoreSyncRepositoryTest {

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

    private fun createDatabase(): MuslimCultureDatabase {
        val context = InstrumentationRegistry
            .getInstrumentation()
            .targetContext

        return Room.inMemoryDatabaseBuilder(
            context,
            MuslimCultureDatabase::class.java
        ).build()
    }

    private fun createAccount(): String {
        val email = "sync-${UUID.randomUUID()}@example.test"

        val result = Tasks.await(
            auth.createUserWithEmailAndPassword(
                email,
                "TestPassword123!"
            )
        )

        return result.user!!.uid
    }

    private fun createRepository(
        database: MuslimCultureDatabase
    ): FirestoreSyncRepository {
        return FirestoreSyncRepository(
            context = InstrumentationRegistry
                .getInstrumentation()
                .targetContext,
            prayerRepository = PrayerRepository(database),
            streakRepository = StreakRepository(database),
            firebaseAuth = auth,
            firestore = firestore
        )
    }

    private fun createPendingCheckIn(
        uid: String
    ): PrayerCheckInEntity {
        return PrayerCheckInEntity(
            profileId = uid,
            prayerDate = "2026-12-25",
            prayerType = "SUBUH",
            scheduledAtMillis = 1798150000000L,
            checkedInAtMillis = 1798150100000L,
            zoneId = "Asia/Jakarta",
            isOnTime = true,
            isCongregation = false,
            jamaType = null,
            updatedAtMillis = 1798150100000L,
            isSynced = false
        )
    }

    @Test
    fun authenticatedUserUploadsPendingCheckInsAndStreak(): Unit =
        runBlocking {
            val database = createDatabase()

            try {
                val uid = createAccount()

                val prayerRepository = PrayerRepository(database)
                val streakRepository = StreakRepository(database)

                assertTrue(
                    prayerRepository.recordCheckIn(
                        createPendingCheckIn(uid)
                    )
                )

                streakRepository.updateState(uid) {
                    it.copy(
                        dailyOrangeStreak = 3,
                        onTimeBlueStreak = 2
                    )
                }

                val repository = createRepository(database)
                val summary = repository.syncPendingData(uid)

                assertEquals(1, summary.uploadedCheckIns)
                assertTrue(summary.uploadedStreak)

                val checkInDocument = Tasks.await(
                    firestore
                        .collection("users")
                        .document(uid)
                        .collection("prayerCheckIns")
                        .document("2026-12-25_SUBUH")
                        .get()
                )

                assertTrue(checkInDocument.exists())
                assertEquals(
                    "SUBUH",
                    checkInDocument.getString("prayerType")
                )

                val streakDocument = Tasks.await(
                    firestore
                        .collection("users")
                        .document(uid)
                        .collection("streak")
                        .document("current")
                        .get()
                )

                assertTrue(streakDocument.exists())
                assertEquals(
                    3L,
                    streakDocument.getLong("dailyOrangeStreak")
                )
                assertEquals(
                    2L,
                    streakDocument.getLong("onTimeBlueStreak")
                )

                assertTrue(
                    prayerRepository.getPendingSync(uid).isEmpty()
                )

                assertNull(
                    streakRepository.getPendingSync(uid)
                )
            } finally {
                database.close()
            }
        }

    @Test
    fun newerCloudDataIsNotOverwrittenByPendingLocalData(): Unit =
        runBlocking {
            val database = createDatabase()

            try {
                val uid = createAccount()

                val prayerRepository = PrayerRepository(database)
                val streakRepository = StreakRepository(database)

                assertTrue(
                    prayerRepository.recordCheckIn(
                        createPendingCheckIn(uid)
                    )
                )

                streakRepository.updateState(uid) {
                    it.copy(
                        dailyOrangeStreak = 3,
                        onTimeBlueStreak = 2
                    )
                }

                val newerCloudTimestamp = Long.MAX_VALUE

                val checkInReference = firestore
                    .collection("users")
                    .document(uid)
                    .collection("prayerCheckIns")
                    .document("2026-12-25_SUBUH")

                Tasks.await(
                    checkInReference.set(
                        mapOf(
                            "prayerDate" to "2026-12-25",
                            "prayerType" to "SUBUH",
                            "checkedInAtMillis" to 999L,
                            "updatedAtMillis" to newerCloudTimestamp
                        )
                    )
                )

                val streakReference = firestore
                    .collection("users")
                    .document(uid)
                    .collection("streak")
                    .document("current")

                Tasks.await(
                    streakReference.set(
                        mapOf(
                            "dailyOrangeStreak" to 99,
                            "onTimeBlueStreak" to 88,
                            "updatedAtMillis" to newerCloudTimestamp
                        )
                    )
                )

                val repository = createRepository(database)
                val summary = repository.syncPendingData(uid)

                assertEquals(0, summary.uploadedCheckIns)
                assertFalse(summary.uploadedStreak)

                val cloudCheckIn = Tasks.await(checkInReference.get())

                assertEquals(
                    999L,
                    cloudCheckIn.getLong("checkedInAtMillis")
                )
                assertEquals(
                    newerCloudTimestamp,
                    cloudCheckIn.getLong("updatedAtMillis")
                )

                val cloudStreak = Tasks.await(streakReference.get())

                assertEquals(
                    99L,
                    cloudStreak.getLong("dailyOrangeStreak")
                )
                assertEquals(
                    88L,
                    cloudStreak.getLong("onTimeBlueStreak")
                )
                assertEquals(
                    newerCloudTimestamp,
                    cloudStreak.getLong("updatedAtMillis")
                )

                assertEquals(
                    1,
                    prayerRepository.getPendingSync(uid).size
                )

                assertNotNull(
                    streakRepository.getPendingSync(uid)
                )
            } finally {
                database.close()
            }
        }

    @Test
    fun anonymousProfileCannotBeUploaded(): Unit = runBlocking {
        val database = createDatabase()

        try {
            val repository = createRepository(database)

            try {
                repository.syncPendingData("local-test-profile")
                throw AssertionError(
                    "Profil anonim seharusnya ditolak."
                )
            } catch (expected: IllegalArgumentException) {
                assertTrue(
                    expected.message!!.contains("anonim")
                )
            }
        } finally {
            database.close()
        }
    }

    @Test
    fun unauthenticatedUserCannotSync(): Unit = runBlocking {
        val database = createDatabase()

        try {
            val repository = createRepository(database)

            try {
                repository.syncPendingData("firebase-test-user")
                throw AssertionError(
                    "Pengguna tanpa login seharusnya ditolak."
                )
            } catch (expected: IllegalStateException) {
                assertTrue(
                    expected.message!!.contains("belum login")
                )
            }
        } finally {
            database.close()
        }
    }

    @Test
    fun differentFirebaseUidCannotSync(): Unit = runBlocking {
        val database = createDatabase()

        try {
            val actualUid = createAccount()
            val repository = createRepository(database)

            try {
                repository.syncPendingData(
                    profileId = actualUid,
                    expectedUid = "another-firebase-user"
                )

                throw AssertionError(
                    "UID yang diharapkan berbeda seharusnya ditolak."
                )
            } catch (expected: IllegalArgumentException) {
                assertTrue(
                    expected.message!!.contains("tidak sesuai")
                )
            }

            assertFalse(actualUid == "another-firebase-user")
        } finally {
            database.close()
        }
    }

    @Test
    fun syncRejectsWhenUserLogsOutAfterExpectedUidIsCaptured(): Unit =
        runBlocking {
            val database = createDatabase()

            try {
                val expectedUid = createAccount()
                val repository = createRepository(database)

                auth.signOut()

                try {
                    repository.syncPendingData(
                        profileId = expectedUid,
                        expectedUid = expectedUid
                    )

                    throw AssertionError(
                        "Sinkronisasi seharusnya ditolak setelah logout."
                    )
                } catch (expected: IllegalStateException) {
                    assertTrue(
                        expected.message!!.contains("belum login")
                    )
                }
            } finally {
                database.close()
            }
        }

    @Test
    fun syncDoesNotMarkLocalDataSyncedWhenAccountChangesDuringUpload(): Unit =
        runBlocking {
            val database = createDatabase()

            try {
                val firstUid = createAccount()

                val prayerRepository = PrayerRepository(database)
                val checkIn = createPendingCheckIn(firstUid)

                assertTrue(
                    prayerRepository.recordCheckIn(checkIn)
                )

                val uploadStarted = CompletableDeferred<Unit>()
                val finishUpload = CompletableDeferred<Boolean>()

                val repository = FirestoreSyncRepository(
                    context = InstrumentationRegistry
                        .getInstrumentation()
                        .targetContext,
                    prayerRepository = prayerRepository,
                    streakRepository = StreakRepository(database),
                    firebaseAuth = auth,
                    firestore = firestore,
                    transactionWriter = { _: DocumentReference,
                                           _: Long,
                                           _: Map<String, Any?> ->
                        uploadStarted.complete(Unit)
                        finishUpload.await()
                    }
                )

                // Tangkap exception di dalam child coroutine.
                // Dengan begitu, exception tidak membatalkan runBlocking.
                val syncJob = async {
                    runCatching {
                        repository.syncPendingData(
                            profileId = firstUid,
                            expectedUid = firstUid
                        )
                    }
                }

                // Tunggu sampai upload benar-benar sedang berlangsung.
                uploadStarted.await()

                // Ganti sesi dari akun pertama ke akun kedua.
                auth.signOut()
                val secondUid = createAccount()

                assertFalse(firstUid == secondUid)
                assertEquals(secondUid, auth.currentUser?.uid)

                // Lepaskan operasi upload yang sebelumnya ditahan.
                finishUpload.complete(true)

                val syncResult = syncJob.await()

                // Sinkronisasi harus gagal karena akun berubah.
                assertTrue(
                    "Sinkronisasi seharusnya gagal setelah akun berubah.",
                    syncResult.isFailure
                )

                val syncError = syncResult.exceptionOrNull()

                assertTrue(
                    "Exception yang diharapkan adalah IllegalStateException.",
                    syncError is IllegalStateException
                )

                assertTrue(
                    syncError!!.message!!.contains("akun berubah")
                )

                // Data milik akun pertama harus tetap pending.
                val pendingCheckIns =
                    prayerRepository.getPendingSync(firstUid)

                assertEquals(1, pendingCheckIns.size)
                assertEquals(firstUid, pendingCheckIns.first().profileId)
                assertFalse(pendingCheckIns.first().isSynced)
            } finally {
                database.close()
            }
        }

    companion object {
        @BeforeClass
        @JvmStatic
        fun configureFirebaseEmulators() {
            FirebaseAuth.getInstance().useEmulator(
                "127.0.0.1",
                9099
            )

            FirebaseFirestore.getInstance().useEmulator(
                "127.0.0.1",
                8080
            )
        }
    }
}