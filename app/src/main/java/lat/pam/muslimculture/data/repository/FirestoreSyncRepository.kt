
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
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlin.coroutines.resume
import kotlin.coroutines.resumeWithException
import lat.pam.muslimculture.data.local.entity.PrayerCheckInEntity
import lat.pam.muslimculture.data.local.entity.StreakStateEntity

data class SyncSummary(
    val uploadedCheckIns: Int,
    val uploadedStreak: Boolean
)

private data class CloudWriteResult(
    val uploaded: Boolean,
    val cloudData: Map<String, Any?>? = null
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
    ): SyncSummary = syncMutex.withLock {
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

            val result = uploadCheckIn(checkIn, expectedUid)

            currentCoroutineContext().ensureActive()
            ensureExpectedUser(expectedUid)

            if (result.uploaded) {
                val markedAsSynced =
                    prayerRepository.markCheckInSyncedIfUnchanged(checkIn)

                if (markedAsSynced) {
                    uploadedCheckIns++
                }
            } else if (result.cloudData != null) {
                val cloudCheckIn = parseCloudCheckIn(
                    profileId,
                    result.cloudData
                )

                ensureExpectedUser(expectedUid)

                prayerRepository.restoreCheckInFromCloud(
                    profileId,
                    cloudCheckIn
                )

                ensureExpectedUser(expectedUid)
            }
        }

        currentCoroutineContext().ensureActive()
        ensureExpectedUser(expectedUid)

        val pendingStreak = streakRepository.getPendingSync(profileId)
        var uploadedStreak = false

        if (pendingStreak != null) {
            currentCoroutineContext().ensureActive()
            ensureExpectedUser(expectedUid)

            val result = uploadStreak(
                profileId,
                pendingStreak,
                expectedUid
            )

            currentCoroutineContext().ensureActive()
            ensureExpectedUser(expectedUid)

            if (result.uploaded) {
                uploadedStreak = streakRepository.markSyncedIfUnchanged(
                    profileId = profileId,
                    uploadedUpdatedAtMillis = pendingStreak.updatedAtMillis
                )
            } else if (result.cloudData != null) {
                val cloudStreak = parseCloudStreak(
                    profileId,
                    result.cloudData
                )

                ensureExpectedUser(expectedUid)

                streakRepository.restoreStreakFromCloud(
                    profileId,
                    cloudStreak
                )

                ensureExpectedUser(expectedUid)
            }
        }

        currentCoroutineContext().ensureActive()
        ensureExpectedUser(expectedUid)

        SyncSummary(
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
    ): CloudWriteResult {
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

        val result = writeIfNewer(
            documentReference = documentReference,
            updatedAtMillis = checkIn.updatedAtMillis,
            data = data
        )

        ensureExpectedUser(expectedUid)
        return result
    }

    private suspend fun uploadStreak(
        profileId: String,
        streak: StreakStateEntity,
        expectedUid: String
    ): CloudWriteResult {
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

        val result = writeIfNewer(
            documentReference = documentReference,
            updatedAtMillis = streak.updatedAtMillis,
            data = data
        )

        ensureExpectedUser(expectedUid)
        return result
    }

    private suspend fun writeIfNewer(
        documentReference: DocumentReference,
        updatedAtMillis: Long,
        data: Map<String, Any?>
    ): CloudWriteResult {
        val injectedWriter = transactionWriter

        if (injectedWriter != null) {
            val uploaded = injectedWriter(
                documentReference,
                updatedAtMillis,
                data
            )

            return CloudWriteResult(uploaded = uploaded)
        }

        return firestore.runTransaction { transaction: Transaction ->
            val snapshot = transaction.get(documentReference)
            val cloudUpdatedAtMillis =
                snapshot.getLong("updatedAtMillis")

            val cloudIsStrictlyNewer =
                snapshot.exists() &&
                    cloudUpdatedAtMillis != null &&
                    cloudUpdatedAtMillis > updatedAtMillis

            if (cloudIsStrictlyNewer) {
                CloudWriteResult(
                    uploaded = false,
                    cloudData = snapshot.data
                )
            } else {
                transaction.set(documentReference, data)

                CloudWriteResult(
                    uploaded = true
                )
            }
        }.awaitResult()
    }

    private fun parseCloudCheckIn(
        profileId: String,
        data: Map<String, Any?>
    ): PrayerCheckInEntity {
        val prayerDate = data.requiredString("prayerDate")
        val prayerType = data.requiredString("prayerType")

        return PrayerCheckInEntity(
            profileId = profileId,
            prayerDate = prayerDate,
            prayerType = prayerType,
            scheduledAtMillis = data.requiredLong("scheduledAtMillis"),
            checkedInAtMillis = data.requiredLong("checkedInAtMillis"),
            zoneId = data.requiredString("zoneId"),
            isOnTime = data.requiredBoolean("isOnTime"),
            isCongregation = data.requiredBoolean("isCongregation"),
            jamaType = data["jamaType"] as? String,
            updatedAtMillis = data.requiredLong("updatedAtMillis"),
            isSynced = true
        )
    }

    private fun parseCloudStreak(
        profileId: String,
        data: Map<String, Any?>
    ): StreakStateEntity {
        return StreakStateEntity(
            profileId = profileId,
            dailyOrangeStreak = data.requiredLong(
                "dailyOrangeStreak"
            ).toInt(),
            onTimeBlueStreak = data.requiredLong(
                "onTimeBlueStreak"
            ).toInt(),
            lastFinalizedPrayerDate =
                data["lastFinalizedPrayerDate"] as? String,
            updatedAtMillis = data.requiredLong("updatedAtMillis"),
            isSynced = true
        )
    }

    private fun Map<String, Any?>.requiredString(
        key: String
    ): String {
        return this[key] as? String
            ?: throw IllegalStateException(
                "Data Cloud tidak valid: $key tidak tersedia."
            )
    }

    private fun Map<String, Any?>.requiredLong(
        key: String
    ): Long {
        return (this[key] as? Number)?.toLong()
            ?: throw IllegalStateException(
                "Data Cloud tidak valid: $key tidak tersedia."
            )
    }

    private fun Map<String, Any?>.requiredBoolean(
        key: String
    ): Boolean {
        return this[key] as? Boolean
            ?: throw IllegalStateException(
                "Data Cloud tidak valid: $key tidak tersedia."
            )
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

    private companion object {
        val syncMutex = Mutex()
    }
}
