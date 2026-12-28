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
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.TimeUnit

object SyncScheduler {

    private const val ONE_TIME_SYNC_WORK = "firestore_pending_sync"
    private const val PERIODIC_SYNC_WORK = "firestore_periodic_sync"
    private const val PREFS_NAME = "muslim_culture_sync_guard"
    private const val KEY_DELETING_UIDS = "deleting_uids"

    private val deletingUids: MutableSet<String> = ConcurrentHashMap.newKeySet()

    fun markDeletionInProgress(uid: String) {
        if (uid.isNotBlank()) {
            deletingUids.add(uid)
        }
    }

    fun markDeletionInProgress(context: Context, uid: String) {
        if (uid.isBlank()) return
        deletingUids.add(uid)
        val prefs = context.applicationContext.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
        val updated = HashSet(prefs.getStringSet(KEY_DELETING_UIDS, emptySet()).orEmpty())
        updated.add(uid)
        prefs.edit().putStringSet(KEY_DELETING_UIDS, updated).apply()
    }

    fun clearDeletionInProgress(uid: String) {
        deletingUids.remove(uid)
    }

    fun clearDeletionInProgress(context: Context, uid: String) {
        deletingUids.remove(uid)
        val prefs = context.applicationContext.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
        val current = prefs.getStringSet(KEY_DELETING_UIDS, emptySet()).orEmpty()
        if (current.contains(uid)) {
            val updated = HashSet(current)
            updated.remove(uid)
            prefs.edit().putStringSet(KEY_DELETING_UIDS, updated).apply()
        }
    }

    fun isDeletionInProgress(uid: String): Boolean =
        uid.isNotBlank() && deletingUids.contains(uid)

    fun isDeletionInProgress(context: Context, uid: String): Boolean {
        if (uid.isBlank()) return false
        if (deletingUids.contains(uid)) return true
        val prefs = context.applicationContext.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
        val persisted = prefs.getStringSet(KEY_DELETING_UIDS, emptySet()).orEmpty()
        if (persisted.contains(uid)) {
            deletingUids.add(uid)
            return true
        }
        return false
    }

    fun cancelSyncForAccount(context: Context, uid: String) {
        markDeletionInProgress(context, uid)
        val wm = WorkManager.getInstance(context.applicationContext)
        // Work names are global, but the persisted guard is per UID. A later
        // login for another UID can enqueue the same unique work normally.
        if (FirebaseAuth.getInstance().currentUser?.uid == uid) {
            wm.cancelUniqueWork(ONE_TIME_SYNC_WORK)
            wm.cancelUniqueWork(PERIODIC_SYNC_WORK)
        }
    }

    /**
     * Restores WorkManager sync ONLY when account deletion definitely failed
     * BEFORE the server acquired a deletion lock (e.g., wrong password or
     * re-authentication failure).
     */
    fun restoreSyncAfterAbortedDeletion(context: Context, uid: String) {
        restoreSyncAfterAbortedDeletion(
            context = context,
            uid = uid,
            activeUid = FirebaseAuth.getInstance().currentUser?.uid
        )
    }

    internal fun restoreSyncAfterAbortedDeletion(
        context: Context,
        uid: String,
        activeUid: String?
    ) {
        clearDeletionInProgress(context, uid)
        if (activeUid == uid) {
            enqueuePeriodicSyncForUid(context, uid)
            enqueueOneTimeSyncForUid(context, uid)
        }
    }

    private fun networkConstraints(): Constraints =
        Constraints.Builder()
            .setRequiredNetworkType(NetworkType.CONNECTED)
            .build()

    fun enqueueOneTimeSync(context: Context) {
        val currentUid = FirebaseAuth.getInstance().currentUser?.uid
        if (currentUid != null) enqueueOneTimeSyncForUid(context, currentUid)
    }

    internal fun enqueueOneTimeSyncForUid(context: Context, uid: String) {
        if (uid.isBlank() || isDeletionInProgress(context, uid)) return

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
        if (currentUid != null) enqueuePeriodicSyncForUid(context, currentUid)
    }

    internal fun enqueuePeriodicSyncForUid(context: Context, uid: String) {
        if (uid.isBlank() || isDeletionInProgress(context, uid)) return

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
