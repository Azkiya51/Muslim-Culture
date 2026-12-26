package lat.pam.muslimculture.data.local

import androidx.datastore.preferences.core.PreferenceDataStoreFactory
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancelAndJoin
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import lat.pam.muslimculture.data.local.preferences.LocationPreferences
import lat.pam.muslimculture.data.model.UserLocation
import org.junit.Assert.*
import org.junit.Test
import org.junit.runner.RunWith
import java.io.File
import java.util.UUID

@RunWith(AndroidJUnit4::class)
class LocationPreferencesPersistenceTest {
    private val context = InstrumentationRegistry.getInstrumentation().targetContext

    @Test fun savesReadsUpdatesAndClearsWithoutGpsOrNetwork() = runBlocking {
        val file = File(context.cacheDir, "location_test_${UUID.randomUUID()}.preferences_pb")
        suspend fun withStore(block: suspend (LocationPreferences) -> Unit) {
            val job = SupervisorJob()
            try {
                val store = PreferenceDataStoreFactory.create(
                    scope = CoroutineScope(Dispatchers.IO + job),
                    produceFile = { file }
                )
                block(LocationPreferences(context, store))
            } finally {
                job.cancelAndJoin()
            }
        }
        val first = UserLocation(-6.9, 107.6, "Asia/Jakarta",
            locationName = "Bandung", isManual = true, updatedAtMillis = 1000L)
        val second = UserLocation(-5.14, 119.43, "Asia/Makassar",
            accuracy = 11f, isManual = false, updatedAtMillis = 2000L)
        try {
            withStore {
                assertNull(it.savedLocation.first())
                it.saveLocation(first)
            }
            withStore {
                assertEquals(first, it.savedLocation.first())
                it.saveLocation(second)
                assertEquals(second, it.savedLocation.first())
            }
            withStore {
                assertEquals(second, it.savedLocation.first())
                it.clearLocation()
                assertNull(it.savedLocation.first())
            }
        } finally {
            file.delete()
        }
    }
}
