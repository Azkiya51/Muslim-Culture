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
import lat.pam.muslimculture.data.local.preferences.AlarmMode
import lat.pam.muslimculture.data.local.preferences.PreferencesRepository
import lat.pam.muslimculture.data.local.preferences.UserPreferences
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import java.io.File
import java.util.UUID

@RunWith(AndroidJUnit4::class)
class PreferencesPersistenceTest {

    private suspend fun withStore(
        file: File,
        block: suspend (PreferencesRepository) -> Unit
    ) {
        val job = SupervisorJob()

        val scope = CoroutineScope(
            Dispatchers.IO + job
        )

        try {
            val dataStore = PreferenceDataStoreFactory.create(
                scope = scope,
                produceFile = { file }
            )

            block(PreferencesRepository(dataStore))
        } finally {
            job.cancelAndJoin()
        }
    }

    @Test
    fun preferencesPersistAcrossReopen(): Unit = runBlocking {
        val context = InstrumentationRegistry
            .getInstrumentation()
            .targetContext

        val file = File(
            context.cacheDir,
            "mc02_${UUID.randomUUID()}.preferences_pb"
        )

        try {
            withStore(file) { repository ->

                assertEquals(
                    UserPreferences(),
                    repository.observePreferences("local").first()
                )

                repository.setUdzurActive("local", true)
                repository.setSafarActive("local", true)
                repository.setNotificationsEnabled("local", true)
                repository.setAlarmMode(
                    "local",
                    AlarmMode.VIBRATION
                )
            }

            withStore(file) { repository ->
                val saved = repository
                    .observePreferences("local")
                    .first()

                assertEquals(
                    UserPreferences(
                        isUdzurActive = true,
                        isSafarActive = true,
                        notificationsEnabled = true,
                        alarmMode = AlarmMode.VIBRATION
                    ),
                    saved
                )

                assertEquals(
                    UserPreferences(),
                    repository
                        .observePreferences("another_user")
                        .first()
                )
            }
        } finally {
            file.delete()
        }
    }

    @Test
    fun deleteProfileDataRemovesOnlyTargetSensitivePreferences(): Unit = runBlocking {
        val context = InstrumentationRegistry.getInstrumentation().targetContext
        val file = File(context.cacheDir, "mc_delete_${UUID.randomUUID()}.preferences_pb")
        try {
            withStore(file) { repository ->
                repository.setUdzurActive("uid-deleted", true, 1000L)
                repository.setSafarActive("uid-deleted", true)
                repository.setAlarmMode("uid-deleted", AlarmMode.TAKBIR)
                repository.setUdzurActive("local-guest", true, 2000L)
                repository.setSafarActive("uid-other", true)

                repository.deleteProfileData("uid-deleted")

                assertEquals(UserPreferences(), repository.observePreferences("uid-deleted").first())
                assertFalse(repository.getUdzurHistory("uid-deleted").isActive)
                assertTrue(repository.observePreferences("local-guest").first().isUdzurActive)
                assertTrue(repository.observePreferences("uid-other").first().isSafarActive)
            }
        } finally {
            file.delete()
        }
    }
}
