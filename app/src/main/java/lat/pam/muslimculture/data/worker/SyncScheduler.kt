package lat.pam.muslimculture.data.worker

import android.content.Context
import androidx.work.BackoffPolicy
import androidx.work.Constraints
import androidx.work.ExistingPeriodicWorkPolicy
import androidx.work.ExistingWorkPolicy
import androidx.work.NetworkType
import androidx.work.OneTimeWorkRequestBuilder
import androidx.work.PeriodicWorkRequestBuilder
import androidx.work.WorkManager
import com.google.firebase.auth.FirebaseAuth
import java.util.concurrent.TimeUnit

object SyncScheduler {

    private const val ONE_TIME_SYNC_WORK = "firestore_pending_sync"
    private const val PERIODIC_SYNC_WORK = "firestore_periodic_sync"

    @Volatile
    private var deletingUid: String? = null

    fun markDeletionInProgress(uid: String) {
        deletingUid = uid
    }

    fun clearDeletionInProgress(uid: String) {
        if (deletingUid == uid) {
            deletingUid = null
        }
    }

    fun isDeletionInProgress(uid: String): Boolean =
        deletingUid != null && deletingUid == uid

    fun cancelSyncForAccount(context: Context, uid: String) {
        markDeletionInProgress(uid)
        val wm = WorkManager.getInstance(context.applicationContext)
        wm.cancelUniqueWork(ONE_TIME_SYNC_WORK)
        wm.cancelUniqueWork(PERIODIC_SYNC_WORK)
    }

    private fun networkConstraints(): Constraints =
        Constraints.Builder()
            .setRequiredNetworkType(NetworkType.CONNECTED)
            .build()

    fun enqueueOneTimeSync(context: Context) {
        val currentUid = FirebaseAuth.getInstance().currentUser?.uid
        if (currentUid != null && isDeletionInProgress(currentUid)) {
            return
        }

        val request = OneTimeWorkRequestBuilder<FirestoreSyncWorker>()
            .setConstraints(networkConstraints())
            .setBackoffCriteria(
                BackoffPolicy.EXPONENTIAL,
                30,
                TimeUnit.SECONDS
            )
            .build()

        WorkManager.getInstance(context.applicationContext)
            .enqueueUniqueWork(
                ONE_TIME_SYNC_WORK,
                ExistingWorkPolicy.KEEP,
                request
            )
    }

    fun enqueuePeriodicSync(context: Context) {
        val currentUid = FirebaseAuth.getInstance().currentUser?.uid
        if (currentUid != null && isDeletionInProgress(currentUid)) {
            return
        }

        val request = PeriodicWorkRequestBuilder<FirestoreSyncWorker>(
            15,
            TimeUnit.MINUTES
        )
            .setConstraints(networkConstraints())
            .setBackoffCriteria(
                BackoffPolicy.EXPONENTIAL,
                30,
                TimeUnit.SECONDS
            )
            .build()

        WorkManager.getInstance(context.applicationContext)
            .enqueueUniquePeriodicWork(
                PERIODIC_SYNC_WORK,
                ExistingPeriodicWorkPolicy.KEEP,
                request
            )
    }
}
