package lat.pam.muslimculture.data.worker

import lat.pam.muslimculture.data.repository.AccountDeletionException
import lat.pam.muslimculture.data.repository.AccountDeletionFailureStage
import lat.pam.muslimculture.data.repository.shouldRestoreSyncOnDeletionFailure
import org.junit.After
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class SyncDeletionRecoveryTest {

    private val uidA = "uid-account-a"
    private val uidB = "uid-account-b"

    @After
    fun tearDown() {
        SyncScheduler.clearDeletionInProgress(uidA)
        SyncScheduler.clearDeletionInProgress(uidB)
    }

    @Test
    fun deletionGuardForAccountADoesNotBlockAccountB() {
        SyncScheduler.markDeletionInProgress(uidA)

        assertTrue(SyncScheduler.isDeletionInProgress(uidA))
        assertFalse(SyncScheduler.isDeletionInProgress(uidB))
    }

    @Test
    fun clearingDeletionGuardRestoresAccountA() {
        SyncScheduler.markDeletionInProgress(uidA)
        assertTrue(SyncScheduler.isDeletionInProgress(uidA))

        SyncScheduler.clearDeletionInProgress(uidA)
        assertFalse(SyncScheduler.isDeletionInProgress(uidA))
    }

    @Test
    fun blankUidIsNeverMarkedAsDeleting() {
        SyncScheduler.markDeletionInProgress("   ")
        assertFalse(SyncScheduler.isDeletionInProgress("   "))
    }

    @Test
    fun shouldRestoreSyncReturnsTrueOnlyForPreLockFailure() {
        val preLockError = AccountDeletionException(
            AccountDeletionFailureStage.PRE_LOCK_FAILURE,
            "Verifikasi password gagal."
        )
        val ambiguousError = AccountDeletionException(
            AccountDeletionFailureStage.AMBIGUOUS,
            "Timeout setelah request dikirim."
        )
        val unknownError = Exception("Error tidak dikenal")

        assertTrue(shouldRestoreSyncOnDeletionFailure(preLockError))
        assertFalse(shouldRestoreSyncOnDeletionFailure(ambiguousError))
        assertFalse(shouldRestoreSyncOnDeletionFailure(unknownError))
        assertFalse(shouldRestoreSyncOnDeletionFailure(null))
    }
}
