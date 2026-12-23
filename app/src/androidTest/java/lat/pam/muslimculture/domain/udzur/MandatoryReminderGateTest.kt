
package lat.pam.muslimculture.domain.udzur

import androidx.datastore.preferences.core.PreferenceDataStoreFactory
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancelAndJoin
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.flow.collect
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withTimeout
import lat.pam.muslimculture.data.local.preferences.PreferencesRepository
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import java.io.File
import java.util.UUID

@RunWith(AndroidJUnit4::class)
class MandatoryReminderGateTest {

    private val profileId = "local"

    private fun createTestFile(): File {
        val context = InstrumentationRegistry
            .getInstrumentation()
            .targetContext

        return File(
            context.cacheDir,
            "mc13_reminder_${UUID.randomUUID()}.preferences_pb"
        )
    }

    private suspend fun withStore(
        file: File,
        block: suspend (PreferencesRepository) -> Unit
    ) {
        val job = SupervisorJob()

        val scope = CoroutineScope(
            Dispatchers.IO + job
        )

        try {
            val dataStore =
                PreferenceDataStoreFactory.create(
                    scope = scope,
                    produceFile = { file }
                )

            block(PreferencesRepository(dataStore))
        } finally {
            job.cancelAndJoin()
        }
    }

    private suspend fun withRepository(
        block: suspend (PreferencesRepository) -> Unit
    ) {
        val file = createTestFile()

        try {
            withStore(file, block)
        } finally {
            file.delete()
        }
    }

    @Test
    fun reminderPermissionFollowsPreferences(): Unit =
        runBlocking {
            withRepository { repository ->

                val gate = MandatoryReminderGate(repository)

                repository.setNotificationsEnabled(
                    profileId, true
                )

                assertTrue(
                    gate.canSendMandatoryReminder(profileId)
                )

                repository.setUdzurActive(
                    profileId, true, 1000L
                )

                assertFalse(
                    gate.canSendMandatoryReminder(profileId)
                )

                repository.setNotificationsEnabled(
                    profileId, false
                )

                assertFalse(
                    gate.canSendMandatoryReminder(profileId)
                )

                repository.setUdzurActive(
                    profileId, false, 2000L
                )

                assertFalse(
                    gate.canSendMandatoryReminder(profileId)
                )
            }
        }

    @Test
    fun udzurPausesReminderWithoutChangingPreference(): Unit =
        runBlocking {
            withRepository { repository ->

                val gate = MandatoryReminderGate(repository)

                repository.setNotificationsEnabled(
                    profileId, true
                )

                repository.setUdzurActive(
                    profileId, true, 1000L
                )

                assertFalse(
                    gate.canSendMandatoryReminder(profileId)
                )

                val activePreferences = repository
                    .observePreferences(profileId)
                    .first()

                assertTrue(
                    activePreferences.notificationsEnabled
                )

                assertTrue(
                    activePreferences.isUdzurActive
                )

                repository.setUdzurActive(
                    profileId, false, 2000L
                )

                assertTrue(
                    gate.canSendMandatoryReminder(profileId)
                )

                val inactivePreferences = repository
                    .observePreferences(profileId)
                    .first()

                assertTrue(
                    inactivePreferences.notificationsEnabled
                )

                assertFalse(
                    inactivePreferences.isUdzurActive
                )
            }
        }

    @Test
    fun disabledNotificationRemainsDisabledAfterUdzur(): Unit =
        runBlocking {
            withRepository { repository ->

                val gate = MandatoryReminderGate(repository)

                repository.setNotificationsEnabled(
                    profileId, false
                )

                repository.setUdzurActive(
                    profileId, true, 1000L
                )

                assertFalse(
                    gate.canSendMandatoryReminder(profileId)
                )

                repository.setUdzurActive(
                    profileId, false, 2000L
                )

                assertFalse(
                    gate.canSendMandatoryReminder(profileId)
                )

                assertFalse(
                    repository
                        .observePreferences(profileId)
                        .first()
                        .notificationsEnabled
                )
            }
        }

    @Test
    fun reminderStatePersistsAfterDatastoreReopen(): Unit =
        runBlocking {
            val file = createTestFile()

            try {
                withStore(file) { repository ->

                    repository.setNotificationsEnabled(
                        profileId, true
                    )

                    repository.setUdzurActive(
                        profileId, true, 1000L
                    )
                }

                withStore(file) { repository ->

                    val gate =
                        MandatoryReminderGate(repository)

                    assertFalse(
                        gate.canSendMandatoryReminder(
                            profileId
                        )
                    )

                    repository.setUdzurActive(
                        profileId, false, 2000L
                    )

                    assertTrue(
                        gate.canSendMandatoryReminder(
                            profileId
                        )
                    )
                }

                withStore(file) { repository ->

                    val gate =
                        MandatoryReminderGate(repository)

                    assertTrue(
                        gate.canSendMandatoryReminder(
                            profileId
                        )
                    )
                }
            } finally {
                file.delete()
            }
        }

    @Test
    fun reminderStateIsIsolatedBetweenProfiles(): Unit =
        runBlocking {
            withRepository { repository ->

                val gate = MandatoryReminderGate(repository)

                val userA = "user_a"
                val userB = "user_b"

                repository.setNotificationsEnabled(
                    userA, true
                )

                repository.setNotificationsEnabled(
                    userB, true
                )

                repository.setUdzurActive(
                    userA, true, 1000L
                )

                assertFalse(
                    gate.canSendMandatoryReminder(userA)
                )

                assertTrue(
                    gate.canSendMandatoryReminder(userB)
                )

                repository.setUdzurActive(
                    userA, false, 2000L
                )

                assertTrue(
                    gate.canSendMandatoryReminder(userA)
                )

                assertTrue(
                    gate.canSendMandatoryReminder(userB)
                )
            }
        }

    @Test
    fun reminderPermissionUpdatesReactively(): Unit =
        runBlocking {
            withRepository { repository ->

                val gate = MandatoryReminderGate(repository)

                repository.setNotificationsEnabled(
                    profileId, true
                )

                val updates = Channel<Boolean>(
                    Channel.UNLIMITED
                )

                val collector = launch {
                    gate.observeReminderAllowed(profileId)
                        .collect { allowed ->
                            updates.send(allowed)
                        }
                }

                try {
                    assertTrue(
                        withTimeout(5000L) {
                            updates.receive()
                        }
                    )

                    repository.setUdzurActive(
                        profileId, true, 1000L
                    )

                    assertFalse(
                        withTimeout(5000L) {
                            updates.receive()
                        }
                    )

                    repository.setUdzurActive(
                        profileId, false, 2000L
                    )

                    assertTrue(
                        withTimeout(5000L) {
                            updates.receive()
                        }
                    )

                    repository.setNotificationsEnabled(
                        profileId, false
                    )

                    assertFalse(
                        withTimeout(5000L) {
                            updates.receive()
                        }
                    )
                } finally {
                    collector.cancelAndJoin()
                    updates.close()
                }
            }
        }
}
