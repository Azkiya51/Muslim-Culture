
package lat.pam.muslimculture.data.repository

import android.content.Context
import android.net.ConnectivityManager
import android.net.NetworkCapabilities
import com.google.android.gms.tasks.Task
import com.google.firebase.auth.FirebaseAuth
import com.google.firebase.firestore.DocumentReference
import com.google.firebase.firestore.FirebaseFirestore
import com.google.firebase.firestore.Transaction
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlin.coroutines.resume
import kotlin.coroutines.resumeWithException
import lat.pam.muslimculture.data.local.entity.PrayerCheckInEntity
import lat.pam.muslimculture.data.local.entity.StreakStateEntity

data class SyncSummary(
    val uploadedCheckIns: Int,
    val uploadedStreak: Boolean
)

class FirestoreSyncRepository(
    context: Context,
    private val prayerRepository: PrayerRepository,
    private val streakRepository: StreakRepository,
    private val firebaseAuth: FirebaseAuth = FirebaseAuth.getInstance(),
    private val firestore: FirebaseFirestore = FirebaseFirestore.getInstance(),
    private val transactionWriter: (suspend (
        DocumentReference,
        Long,
        Map<String, Any?>
    ) -> Boolean)? = null
) {
    private val appContext = context.applicationContext

    suspend fun syncPendingData(
        profileId: String,
        expectedUid: String = profileId
    ): SyncSummary {
        require(profileId.isNotBlank()) {
            "Profile ID tidak boleh kosong."
        }

        require(!profileId.startsWith("local-")) {
            "Profil lokal anonim tidak boleh disinkronkan ke cloud."
        }

        require(expectedUid == profileId) {
            "Profile ID tidak sesuai dengan akun yang diharapkan."
        }

        ensureExpectedUser(expectedUid)

        check(isNetworkAvailable()) {
            "Tidak ada koneksi internet yang tersedia."
        }

        var uploadedCheckIns = 0

        val pendingCheckIns = prayerRepository.getPendingSync(profileId)

        for (checkIn in pendingCheckIns) {
            currentCoroutineContext().ensureActive()
            ensureExpectedUser(expectedUid)

            val uploaded = uploadCheckIn(checkIn, expectedUid)

            currentCoroutineContext().ensureActive()
            ensureExpectedUser(expectedUid)

            if (uploaded) {
                val markedAsSynced =
                    prayerRepository.markCheckInSyncedIfUnchanged(checkIn)

                if (markedAsSynced) {
                    uploadedCheckIns++
                }
            }
        }

        currentCoroutineContext().ensureActive()
        ensureExpectedUser(expectedUid)

        val pendingStreak = streakRepository.getPendingSync(profileId)
        var uploadedStreak = false

        if (pendingStreak != null) {
            currentCoroutineContext().ensureActive()
            ensureExpectedUser(expectedUid)

            val uploaded = uploadStreak(
                profileId,
                pendingStreak,
                expectedUid
            )

            currentCoroutineContext().ensureActive()
            ensureExpectedUser(expectedUid)

            if (uploaded) {
                uploadedStreak = streakRepository.markSyncedIfUnchanged(
                    profileId = profileId,
                    uploadedUpdatedAtMillis = pendingStreak.updatedAtMillis
                )
            }
        }

        currentCoroutineContext().ensureActive()
        ensureExpectedUser(expectedUid)

        return SyncSummary(
            uploadedCheckIns = uploadedCheckIns,
            uploadedStreak = uploadedStreak
        )
    }

    private fun ensureExpectedUser(expectedUid: String) {
        val currentUser = firebaseAuth.currentUser
            ?: throw IllegalStateException("Pengguna belum login.")

        check(currentUser.uid == expectedUid) {
            "Sinkronisasi dibatalkan karena akun berubah."
        }
    }

    private suspend fun uploadCheckIn(
        checkIn: PrayerCheckInEntity,
        expectedUid: String
    ): Boolean {
        ensureExpectedUser(expectedUid)

        val documentId = "${checkIn.prayerDate}_${checkIn.prayerType}"

        val documentReference = firestore
            .collection("users")
            .document(checkIn.profileId)
            .collection("prayerCheckIns")
            .document(documentId)

        val data = mapOf(
            "prayerDate" to checkIn.prayerDate,
            "prayerType" to checkIn.prayerType,
            "scheduledAtMillis" to checkIn.scheduledAtMillis,
            "checkedInAtMillis" to checkIn.checkedInAtMillis,
            "zoneId" to checkIn.zoneId,
            "isOnTime" to checkIn.isOnTime,
            "isCongregation" to checkIn.isCongregation,
            "jamaType" to checkIn.jamaType,
            "updatedAtMillis" to checkIn.updatedAtMillis
        )

        val uploaded = writeIfNewer(
            documentReference = documentReference,
            updatedAtMillis = checkIn.updatedAtMillis,
            data = data
        )

        ensureExpectedUser(expectedUid)
        return uploaded
    }

    private suspend fun uploadStreak(
        profileId: String,
        streak: StreakStateEntity,
        expectedUid: String
    ): Boolean {
        ensureExpectedUser(expectedUid)

        val documentReference = firestore
            .collection("users")
            .document(profileId)
            .collection("streak")
            .document("current")

        val data = mapOf(
            "dailyOrangeStreak" to streak.dailyOrangeStreak,
            "onTimeBlueStreak" to streak.onTimeBlueStreak,
            "lastFinalizedPrayerDate" to streak.lastFinalizedPrayerDate,
            "updatedAtMillis" to streak.updatedAtMillis
        )

        val uploaded = writeIfNewer(
            documentReference = documentReference,
            updatedAtMillis = streak.updatedAtMillis,
            data = data
        )

        ensureExpectedUser(expectedUid)
        return uploaded
    }

    private suspend fun writeIfNewer(
        documentReference: DocumentReference,
        updatedAtMillis: Long,
        data: Map<String, Any?>
    ): Boolean {
        val injectedWriter = transactionWriter

        if (injectedWriter != null) {
            return injectedWriter(
                documentReference,
                updatedAtMillis,
                data
            )
        }

        return firestore.runTransaction { transaction: Transaction ->
            val snapshot = transaction.get(documentReference)
            val cloudUpdatedAtMillis =
                snapshot.getLong("updatedAtMillis")

            val cloudIsNewerOrEqual =
                snapshot.exists() &&
                    cloudUpdatedAtMillis != null &&
                    cloudUpdatedAtMillis >= updatedAtMillis

            if (cloudIsNewerOrEqual) {
                false
            } else {
                transaction.set(documentReference, data)
                true
            }
        }.awaitResult()
    }

    private fun isNetworkAvailable(): Boolean {
        val connectivityManager =
            appContext.getSystemService(Context.CONNECTIVITY_SERVICE)
                as? ConnectivityManager ?: return false

        val network = connectivityManager.activeNetwork ?: return false

        val capabilities =
            connectivityManager.getNetworkCapabilities(network) ?: return false

        return capabilities.hasCapability(
            NetworkCapabilities.NET_CAPABILITY_INTERNET
        ) && capabilities.hasCapability(
            NetworkCapabilities.NET_CAPABILITY_VALIDATED
        )
    }

    private suspend fun <T> Task<T>.awaitResult(): T {
        return suspendCancellableCoroutine { continuation ->
            addOnCompleteListener { task ->
                if (!continuation.isActive) return@addOnCompleteListener

                if (task.isSuccessful) {
                    @Suppress("UNCHECKED_CAST")
                    continuation.resume(task.result as T)
                } else {
                    continuation.resumeWithException(
                        task.exception
                            ?: Exception("Gagal mengunggah data ke Firestore.")
                    )
                }
            }
        }
    }
}
