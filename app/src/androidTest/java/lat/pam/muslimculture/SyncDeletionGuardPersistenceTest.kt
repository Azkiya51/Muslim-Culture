package lat.pam.muslimculture

import android.content.Context
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.work.WorkInfo
import androidx.work.WorkManager
import lat.pam.muslimculture.data.repository.AccountDeletionException
import lat.pam.muslimculture.data.repository.AccountDeletionFailureStage
import lat.pam.muslimculture.data.repository.shouldRestoreSyncOnDeletionFailure
import lat.pam.muslimculture.data.worker.SyncScheduler
import org.junit.After
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith

@RunWith(AndroidJUnit4::class)
class SyncDeletionGuardPersistenceTest {

    private lateinit var context: Context
    private val uidA = "uid-persist-a"
    private val uidB = "uid-persist-b"
    private val oneTimeWorkName = "firestore_pending_sync"
    private val periodicWorkName = "firestore_periodic_sync"

    @Before
    fun setUp() {
        context = ApplicationProvider.getApplicationContext()
        SyncScheduler.clearDeletionInProgress(context, uidA)
        SyncScheduler.clearDeletionInProgress(context, uidB)
        WorkManager.getInstance(context).cancelUniqueWork(oneTimeWorkName).result.get()
        WorkManager.getInstance(context).cancelUniqueWork(periodicWorkName).result.get()
    }

    @After
    fun tearDown() {
        SyncScheduler.clearDeletionInProgress(context, uidA)
        SyncScheduler.clearDeletionInProgress(context, uidB)
        WorkManager.getInstance(context).cancelUniqueWork(oneTimeWorkName).result.get()
        WorkManager.getInstance(context).cancelUniqueWork(periodicWorkName).result.get()
    }

    @Test
    fun guardPersistsInSharedPreferencesAfterInMemoryCacheResetAndIsolatesUidB() {
        SyncScheduler.markDeletionInProgress(context, uidA)

        // Simulate process death by removing only the in-memory entry.
        SyncScheduler.clearDeletionInProgress(uidA)

        // Checking with Context must reload the guard from SharedPreferences.
        assertTrue(SyncScheduler.isDeletionInProgress(context, uidA))
        assertFalse(SyncScheduler.isDeletionInProgress(context, uidB))
    }

    @Test
    fun restoreSyncAfterAbortedDeletionClearsUidAGuardAndEnqueuesBothWorkers() {
        SyncScheduler.cancelSyncForAccount(context, uidA)
        SyncScheduler.markDeletionInProgress(context, uidB)

        val preLockError = AccountDeletionException(
            AccountDeletionFailureStage.PRE_LOCK_FAILURE,
            "Verifikasi password gagal."
        )
        assertTrue(shouldRestoreSyncOnDeletionFailure(preLockError))

        // Controlled active UID models Auth Emulator's authenticated session.
        SyncScheduler.restoreSyncAfterAbortedDeletion(context, uidA, uidA)

        // Guard for uidA cleared from both memory and SharedPreferences; uidB untouched.
        SyncScheduler.clearDeletionInProgress(uidA)
        assertFalse(SyncScheduler.isDeletionInProgress(context, uidA))
        assertTrue(SyncScheduler.isDeletionInProgress(context, uidB))

        // Verify both one-time and periodic unique work are enqueued in WorkManager.
        val wm = WorkManager.getInstance(context)
        val oneTimeInfos = wm.getWorkInfosForUniqueWork(oneTimeWorkName).get()
        val periodicInfos = wm.getWorkInfosForUniqueWork(periodicWorkName).get()

        assertTrue(oneTimeInfos.any { it.state in setOf(WorkInfo.State.ENQUEUED, WorkInfo.State.RUNNING, WorkInfo.State.SUCCEEDED) })
        assertTrue(periodicInfos.any { it.state in setOf(WorkInfo.State.ENQUEUED, WorkInfo.State.RUNNING) })
    }

    @Test
    fun authenticatedUidBCanScheduleBothWorkersWhileUidAGuardRemainsActive() {
        SyncScheduler.markDeletionInProgress(context, uidA)

        // The explicit UID is the controlled identity supplied by the auth listener.
        SyncScheduler.enqueuePeriodicSyncForUid(context, uidB)
        SyncScheduler.enqueueOneTimeSyncForUid(context, uidB)

        assertTrue(SyncScheduler.isDeletionInProgress(context, uidA))
        assertFalse(SyncScheduler.isDeletionInProgress(context, uidB))
        val wm = WorkManager.getInstance(context)
        assertTrue(wm.getWorkInfosForUniqueWork(oneTimeWorkName).get().any {
            it.state in setOf(WorkInfo.State.ENQUEUED, WorkInfo.State.RUNNING, WorkInfo.State.SUCCEEDED)
        })
        assertTrue(wm.getWorkInfosForUniqueWork(periodicWorkName).get().any {
            it.state in setOf(WorkInfo.State.ENQUEUED, WorkInfo.State.RUNNING)
        })
    }

    @Test
    fun ambiguousAndUnknownFailuresViaProductionDecisionLeavePersistedGuardActive() {
        SyncScheduler.markDeletionInProgress(context, uidA)

        val ambiguous = AccountDeletionException(
            AccountDeletionFailureStage.AMBIGUOUS,
            "Timeout setelah request dikirim."
        )
        val unknown = Exception("Unknown server state")

        for (err in listOf<Throwable>(ambiguous, unknown)) {
            if (shouldRestoreSyncOnDeletionFailure(err)) {
                SyncScheduler.restoreSyncAfterAbortedDeletion(context, uidA)
            }
        }

        // Simulate process death and confirm guard is still persisted.
        SyncScheduler.clearDeletionInProgress(uidA)
        assertTrue(SyncScheduler.isDeletionInProgress(context, uidA))
    }
}
