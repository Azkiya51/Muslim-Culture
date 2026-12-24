package lat.pam.muslimculture.data.repository

import android.content.Context
import android.net.ConnectivityManager
import android.net.NetworkCapabilities
import com.google.firebase.auth.FirebaseAuth
import com.google.firebase.firestore.FirebaseFirestore
import com.google.android.gms.tasks.Task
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
    private val firestore: FirebaseFirestore = FirebaseFirestore.getInstance()
) {
    private val appContext = context.applicationContext

    suspend fun syncPendingData(profileId: String): SyncSummary {
        require(profileId.isNotBlank()) {
            "Profile ID tidak boleh kosong."
        }

        require(!profileId.startsWith("local-")) {
            "Profil lokal anonim tidak boleh disinkronkan ke cloud."
        }

        val currentUser = firebaseAuth.currentUser
            ?: throw IllegalStateException("Pengguna belum login.")

        require(currentUser.uid == profileId) {
            "Profile ID tidak sesuai dengan akun yang sedang login."
        }

        check(isNetworkAvailable()) {
            "Tidak ada koneksi internet yang tersedia."
        }

        var uploadedCheckIns = 0

        val pendingCheckIns = prayerRepository.getPendingSync(profileId)

        for (checkIn in pendingCheckIns) {
            uploadCheckIn(checkIn)

            val markedAsSynced =
                prayerRepository.markCheckInSyncedIfUnchanged(checkIn)

            if (markedAsSynced) {
                uploadedCheckIns++
            }
        }

        val pendingStreak = streakRepository.getPendingSync(profileId)
        var uploadedStreak = false

        if (pendingStreak != null) {
            uploadStreak(profileId, pendingStreak)

            uploadedStreak = streakRepository.markSyncedIfUnchanged(
                profileId = profileId,
                uploadedUpdatedAtMillis = pendingStreak.updatedAtMillis
            )
        }

        return SyncSummary(
            uploadedCheckIns = uploadedCheckIns,
            uploadedStreak = uploadedStreak
        )
    }

    private suspend fun uploadCheckIn(checkIn: PrayerCheckInEntity) {
        val documentId = "${checkIn.prayerDate}_${checkIn.prayerType}"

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

        firestore
            .collection("users")
            .document(checkIn.profileId)
            .collection("prayerCheckIns")
            .document(documentId)
            .set(data)
            .awaitCompletion()
    }

    private suspend fun uploadStreak(
        profileId: String,
        streak: StreakStateEntity
    ) {
        val data = mapOf(
            "dailyOrangeStreak" to streak.dailyOrangeStreak,
            "onTimeBlueStreak" to streak.onTimeBlueStreak,
            "lastFinalizedPrayerDate" to streak.lastFinalizedPrayerDate,
            "updatedAtMillis" to streak.updatedAtMillis
        )

        firestore
            .collection("users")
            .document(profileId)
            .collection("streak")
            .document("current")
            .set(data)
            .awaitCompletion()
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

    private suspend fun Task<Void>.awaitCompletion() {
        suspendCancellableCoroutine<Unit> { continuation ->
            addOnCompleteListener { task ->
                if (!continuation.isActive) return@addOnCompleteListener

                if (task.isSuccessful) {
                    continuation.resume(Unit)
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
