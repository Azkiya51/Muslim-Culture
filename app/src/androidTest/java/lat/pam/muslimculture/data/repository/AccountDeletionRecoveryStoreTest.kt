package lat.pam.muslimculture.data.repository

import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import android.content.Context
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test
import org.junit.runner.RunWith
import java.util.UUID

@RunWith(AndroidJUnit4::class)
class AccountDeletionRecoveryStoreTest {
    @Test
    fun phasesPersistAcrossStoreRecreationAndStayScopedToUid() {
        val context = ApplicationProvider.getApplicationContext<Context>()
        val prefsName = "deletion_recovery_test_${UUID.randomUUID()}"
        val prefs = context.getSharedPreferences(prefsName, Context.MODE_PRIVATE)
        try {
            val firstProcess = AccountDeletionRecoveryStore(prefs)
            firstProcess.set("uid-a", AccountDeletionRecoveryState.PREPARING)
            firstProcess.set("uid-b", AccountDeletionRecoveryState.CONFIRMED)

            // A new repository instance models application process recreation.
            val afterRestart = AccountDeletionRecoveryStore(prefs)
            assertEquals(AccountDeletionRecoveryState.PREPARING, afterRestart.get("uid-a"))
            assertEquals(AccountDeletionRecoveryState.CONFIRMED, afterRestart.get("uid-b"))

            afterRestart.set("uid-a", AccountDeletionRecoveryState.IN_FLIGHT)
            assertEquals(AccountDeletionRecoveryState.IN_FLIGHT, firstProcess.get("uid-a"))
            firstProcess.clear("uid-b")
            assertNull(afterRestart.get("uid-b"))
        } finally {
            prefs.edit().clear().commit()
            context.deleteSharedPreferences(prefsName)
        }
    }
}
