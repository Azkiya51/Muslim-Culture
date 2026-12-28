
package lat.pam.muslimculture

import android.app.Application
import android.content.pm.ApplicationInfo
import com.google.firebase.auth.FirebaseAuth
import com.google.firebase.firestore.FirebaseFirestore
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.FlowPreview
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.debounce
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.launch
import lat.pam.muslimculture.data.local.database.MuslimCultureDatabase
import lat.pam.muslimculture.data.repository.UserRepository
import lat.pam.muslimculture.data.worker.SyncScheduler

class MuslimCultureApplication : Application() {

    private val applicationScope =
        CoroutineScope(SupervisorJob() + Dispatchers.IO)

    override fun onCreate() {
        super.onCreate()

        configureFirebaseEmulatorIfDebug()

        SyncScheduler.enqueuePeriodicSync(this)
        applicationScope.launch {
            runCatching { UserRepository(this@MuslimCultureApplication).retryPendingLocalDeletionCleanup() }
        }
        observePendingChanges()
    }

    @OptIn(FlowPreview::class)
    private fun observePendingChanges() {
        val database = MuslimCultureDatabase.getInstance(this)

        applicationScope.launch {
            combine(
                database.prayerCheckInDao().observeAllPendingSync(),
                database.streakStateDao().observeAllPendingSync()
            ) { pendingCheckIns, pendingStreaks ->
                pendingCheckIns to pendingStreaks
            }
                .distinctUntilChanged()
                .debounce(750)
                .collect { (pendingCheckIns, pendingStreaks) ->
                    if (
                        pendingCheckIns.isNotEmpty() ||
                        pendingStreaks.isNotEmpty()
                    ) {
                        SyncScheduler.enqueueOneTimeSync(this@MuslimCultureApplication)
                    }
                }
        }
    }

    private fun configureFirebaseEmulatorIfDebug() {
        val isDebuggable =
            applicationInfo.flags and ApplicationInfo.FLAG_DEBUGGABLE != 0

        if (!isDebuggable) return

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
