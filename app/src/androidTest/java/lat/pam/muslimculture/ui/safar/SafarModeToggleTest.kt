
package lat.pam.muslimculture.ui.safar

import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.mutableStateOf
import androidx.compose.ui.test.*
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.datastore.preferences.core.PreferenceDataStoreFactory
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancelAndJoin
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import lat.pam.muslimculture.data.local.preferences.PreferencesRepository
import org.junit.After
import org.junit.Assert.*
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import java.io.File
import java.util.UUID

@RunWith(AndroidJUnit4::class)
class SafarModeToggleTest {

    @get:Rule
    val composeRule = createComposeRule()

    private val profileId = "local"
    private val switchTag = "safar_mode_switch"

    private lateinit var file: File
    private lateinit var job: Job
    private lateinit var repository: PreferencesRepository

    private val showContent = mutableStateOf(true)
    private var contentSet = false

    @Before
    fun setUp() {

        val context = InstrumentationRegistry
            .getInstrumentation()
            .targetContext

        file = File(
            context.cacheDir,
            "mc14_toggle_${UUID.randomUUID()}.preferences_pb"
        )

        job = SupervisorJob()

        val dataStore =
            PreferenceDataStoreFactory.create(
                scope = CoroutineScope(
                    Dispatchers.IO + job
                ),
                produceFile = { file }
            )

        repository = PreferencesRepository(dataStore)
    }

    @After
    fun tearDown() {

        try {

            if (contentSet) {

                composeRule.runOnIdle {
                    showContent.value = false
                }

                composeRule.waitForIdle()
            }

        } finally {

            runBlocking {
                job.cancelAndJoin()
            }

            file.delete()
        }
    }

    private fun setTestContent(
        content: @Composable () -> Unit
    ) {

        composeRule.setContent {

            MaterialTheme {

                if (showContent.value) {
                    content()
                }
            }
        }

        contentSet = true
    }

    private fun launchToggle() {

        setTestContent {

            SafarModeToggle(
                profileId = profileId,
                preferencesRepository = repository
            )
        }
    }

    private fun awaitMode(active: Boolean) {

        val label = if (active) {
            "Mode Safar aktif"
        } else {
            "Mode Safar tidak aktif"
        }

        composeRule.waitUntil(
            timeoutMillis = 10000L
        ) {

            val textAvailable = composeRule
                .onAllNodesWithText(label)
                .fetchSemanticsNodes()
                .isNotEmpty()

            val enabled = composeRule
                .onAllNodes(
                    hasTestTag(switchTag) and isEnabled()
                )
                .fetchSemanticsNodes()
                .isNotEmpty()

            textAvailable && enabled
        }

        composeRule
            .onNodeWithText(label)
            .assertIsDisplayed()

        val toggle = composeRule
            .onNodeWithTag(switchTag)

        toggle.assertIsEnabled()

        if (active) {
            toggle.assertIsOn()
        } else {
            toggle.assertIsOff()
        }
    }

    // Test 1: Menampilkan status yang tersimpan.
    @Test
    fun savedSafarModeIsDisplayed() {

        runBlocking {

            repository.setSafarActive(
                profileId,
                true
            )
        }

        launchToggle()

        awaitMode(true)

        composeRule
            .onNodeWithText("Check-in jama' tersedia")
            .assertIsDisplayed()

        composeRule
            .onNodeWithText("Dzuhur dan Ashar")
            .assertIsDisplayed()

        composeRule
            .onNodeWithText("Maghrib dan Isya")
            .assertIsDisplayed()
    }

    // Test 2: Toggle menyimpan perubahan DataStore.
    @Test
    fun togglePersistsWithoutChangingOtherPreferences() {

        runBlocking {

            repository.setUdzurActive(
                profileId,
                true,
                1000L
            )

            repository.setNotificationsEnabled(
                profileId,
                true
            )
        }

        launchToggle()

        awaitMode(false)

        composeRule
            .onNodeWithTag(switchTag)
            .performClick()

        awaitMode(true)

        runBlocking {

            val saved = repository
                .observePreferences(profileId)
                .first()

            assertTrue(saved.isSafarActive)

            assertTrue(saved.isUdzurActive)

            assertTrue(saved.notificationsEnabled)
        }

        composeRule
            .onNodeWithTag(switchTag)
            .performClick()

        awaitMode(false)

        runBlocking {

            val saved = repository
                .observePreferences(profileId)
                .first()

            assertFalse(saved.isSafarActive)

            assertTrue(saved.isUdzurActive)

            assertTrue(saved.notificationsEnabled)
        }
    }

    // Test 3: Perubahan repository memperbarui UI.
    @Test
    fun externalPreferenceChangeUpdatesToggle() {

        launchToggle()

        awaitMode(false)

        runBlocking {
            repository.setSafarActive(profileId, true)
        }

        awaitMode(true)

        runBlocking {
            repository.setSafarActive(profileId, false)
        }

        awaitMode(false)
    }

    // Test 4: Isolasi status antarprofil.
    @Test
    fun switchingProfilesDisplaysCorrectMode() {

        runBlocking {
            repository.setSafarActive("user_a", true)
        }

        val selectedProfile = mutableStateOf("user_a")

        setTestContent {

            SafarModeToggle(
                profileId = selectedProfile.value,
                preferencesRepository = repository
            )
        }

        awaitMode(true)

        composeRule.runOnIdle {
            selectedProfile.value = "user_b"
        }

        awaitMode(false)

        composeRule.runOnIdle {
            selectedProfile.value = "user_a"
        }

        awaitMode(true)
    }

    // Test 5: Toggle dinonaktifkan saat menyimpan.
    @Test
    fun switchIsDisabledWhileSaving() {

        setTestContent {

            SafarModeToggleContent(
                isActive = false,
                isSaving = true,
                isEnabled = true,
                errorMessage = null,
                onModeChange = {}
            )
        }

        composeRule
            .onNodeWithTag(switchTag)
            .assertIsNotEnabled()

        composeRule
            .onNodeWithText("Menyimpan perubahan...")
            .assertIsDisplayed()
    }

    // Test 6: Status tidak tersedia.
    @Test
    fun unavailableStatusDisablesSwitch() {

        setTestContent {

            SafarModeToggleContent(
                isActive = null,
                isSaving = false,
                isEnabled = false,
                errorMessage =
                    "Gagal membaca status Mode Safar.",
                onModeChange = {}
            )
        }

        composeRule
            .onNodeWithTag(switchTag)
            .assertIsNotEnabled()

        composeRule
            .onNodeWithText("Status belum tersedia")
            .assertIsDisplayed()

        composeRule
            .onNodeWithText(
                "Gagal membaca status Mode Safar."
            )
            .assertIsDisplayed()
    }
}
