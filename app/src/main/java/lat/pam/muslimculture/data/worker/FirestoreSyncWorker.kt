package lat.pam.muslimculture.data.worker

import android.content.Context
import androidx.work.CoroutineWorker
import androidx.work.ListenableWorker
import androidx.work.WorkerParameters
import com.google.firebase.auth.FirebaseAuth
import kotlinx.coroutines.CancellationException
import lat.pam.muslimculture.data.local.database.MuslimCultureDatabase
import lat.pam.muslimculture.data.repository.FirestoreSyncRepository
import lat.pam.muslimculture.data.repository.PrayerRepository
import lat.pam.muslimculture.data.repository.StreakRepository

internal suspend fun executeSyncWithRetry(
    syncAction: suspend () -> Boolean
): ListenableWorker.Result {
    return try {
        if (syncAction()) {
            ListenableWorker.Result.retry()
        } else {
            ListenableWorker.Result.success()
        }
    } catch (exception: CancellationException) {
        throw exception
    } catch (exception: Exception) {
        ListenableWorker.Result.retry()
    }
}

class FirestoreSyncWorker(
    appContext: Context,
    workerParams: WorkerParameters
) : CoroutineWorker(appContext, workerParams) {

    override suspend fun doWork(): Result {
        return executeSyncWithRetry {
            val firebaseUser = FirebaseAuth.getInstance().currentUser

            if (firebaseUser == null) {
                return@executeSyncWithRetry false
            }

            val expectedUid = firebaseUser.uid

            if (
                expectedUid.isBlank() ||
                expectedUid.startsWith("local-") ||
                SyncScheduler.isDeletionInProgress(applicationContext, expectedUid)
            ) {
                return@executeSyncWithRetry false
            }

            val database = MuslimCultureDatabase.getInstance(
                applicationContext
            )

            val prayerRepository = PrayerRepository(database)
            val streakRepository = StreakRepository(database)

            val syncRepository = FirestoreSyncRepository(
                context = applicationContext,
                prayerRepository = prayerRepository,
                streakRepository = streakRepository
            )

            syncRepository.syncPendingData(
                profileId = expectedUid,
                expectedUid = expectedUid
            )

            val currentUid = FirebaseAuth.getInstance()
                .currentUser
                ?.uid

            if (
                currentUid != expectedUid ||
                SyncScheduler.isDeletionInProgress(applicationContext, expectedUid)
            ) {
                return@executeSyncWithRetry false
            }

            val hasPendingCheckIns =
                prayerRepository.getPendingSync(expectedUid).isNotEmpty()

            val hasPendingStreak =
                streakRepository.getPendingSync(expectedUid) != null

            hasPendingCheckIns || hasPendingStreak
        }
    }
}