
package lat.pam.muslimculture.ui.udzur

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
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancelAndJoin
import kotlinx.coroutines.runBlocking
import lat.pam.muslimculture.data.local.preferences.PreferencesRepository
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import java.io.File
import java.util.UUID

@RunWith(AndroidJUnit4::class)
class UdzurModeToggleTest {

    @get:Rule
    val composeRule = createComposeRule()

    private val profileId = "local"
    private val switchTag = "udzur_mode_switch"

    private lateinit var file: File
    private lateinit var job: kotlinx.coroutines.Job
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
            "mc13_ui_${UUID.randomUUID()}.preferences_pb"
        )

        job = SupervisorJob()

        val scope = CoroutineScope(
            Dispatchers.IO + job
        )

        val dataStore =
            PreferenceDataStoreFactory.create(
                scope = scope,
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

    private fun launchToggle(
        selectedProfileId: String = profileId
    ) {
        setTestContent {
            UdzurModeToggle(
                profileId = selectedProfileId,
                preferencesRepository = repository
            )
        }
    }

    private fun awaitMode(active: Boolean) {

        val expectedText =
            if (active) {
                "Mode Udzur aktif"
            } else {
                "Mode Udzur tidak aktif"
            }

        composeRule.waitUntil(
            timeoutMillis = 10000L
        ) {
            val textAvailable = composeRule
                .onAllNodesWithText(expectedText)
                .fetchSemanticsNodes()
                .isNotEmpty()

            val switchEnabled = composeRule
                .onAllNodes(
                    hasTestTag(switchTag) and isEnabled()
                )
                .fetchSemanticsNodes()
                .isNotEmpty()

            textAvailable && switchEnabled
        }

        composeRule
            .onNodeWithText(expectedText)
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
    fun savedActiveModeIsDisplayed() {

        runBlocking {
            repository.setUdzurActive(
                profileId,
                true,
                1000L
            )
        }

        launchToggle()

        awaitMode(active = true)

        composeRule
            .onNodeWithText("Freeze streak aktif")
            .assertIsDisplayed()

        composeRule
            .onNodeWithText(
                "Pengingat wajib absen: ditahan."
            )
            .assertIsDisplayed()
    }

    // Test 2: Toggle menyimpan riwayat ke DataStore.
    @Test
    fun toggleActivatesAndDeactivatesPersistedMode() {

        launchToggle()

        awaitMode(active = false)

        composeRule
            .onNodeWithTag(switchTag)
            .performClick()

        awaitMode(active = true)

        runBlocking {
            val history =
                repository.getUdzurHistory(profileId)

            assertTrue(history.isActive)
            assertNotNull(history.activeSinceMillis)
        }

        composeRule
            .onNodeWithText("Freeze streak aktif")
            .assertIsDisplayed()

        composeRule
            .onNodeWithTag(switchTag)
            .performClick()

        awaitMode(active = false)

        runBlocking {
            val history =
                repository.getUdzurHistory(profileId)

            assertFalse(history.isActive)
            assertEquals(1, history.periods.size)

            assertNotNull(
                history.periods.first().endedAtMillis
            )
        }

        composeRule
            .onNodeWithText("Freeze streak aktif")
            .assertDoesNotExist()
    }

    // Test 3: UI mengikuti perubahan repository.
    @Test
    fun externalRepositoryChangesUpdateToggle() {

        launchToggle()

        awaitMode(active = false)

        runBlocking {
            repository.setUdzurActive(
                profileId,
                true,
                1000L
            )
        }

        awaitMode(active = true)

        runBlocking {
            repository.setUdzurActive(
                profileId,
                false,
                2000L
            )
        }

        awaitMode(active = false)
    }

    // Test 4: Status terisolasi antarprofil.
    @Test
    fun switchingProfileDisplaysCorrectMode() {

        runBlocking {
            repository.setUdzurActive(
                "user_a",
                true,
                1000L
            )
        }

        val selectedProfile = mutableStateOf("user_a")

        setTestContent {
            UdzurModeToggle(
                profileId = selectedProfile.value,
                preferencesRepository = repository
            )
        }

        awaitMode(active = true)

        composeRule.runOnIdle {
            selectedProfile.value = "user_b"
        }

        awaitMode(active = false)

        composeRule.runOnIdle {
            selectedProfile.value = "user_a"
        }

        awaitMode(active = true)
    }

    // Test 5: Toggle dikunci selama penyimpanan.
    @Test
    fun switchIsDisabledWhileSaving() {

        setTestContent {
            UdzurModeToggleContent(
                isActive = false,
                hasUnknownHistory = false,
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

    // Test 6: Status belum tersedia.
    @Test
    fun switchIsDisabledWhenStatusUnavailable() {

        setTestContent {
            UdzurModeToggleContent(
                isActive = null,
                hasUnknownHistory = false,
                isSaving = false,
                isEnabled = false,
                errorMessage =
                    "Gagal membaca status Mode Udzur.",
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
                "Gagal membaca status Mode Udzur."
            )
            .assertIsDisplayed()
    }

    // Test 7: Riwayat Udzur tidak lengkap.
    @Test
    fun unknownHistoryDisplaysProtectionWarning() {

        setTestContent {
            UdzurModeToggleContent(
                isActive = false,
                hasUnknownHistory = true,
                isSaving = false,
                isEnabled = true,
                errorMessage = null,
                onModeChange = {}
            )
        }

        composeRule
            .onNodeWithText(
                "Riwayat Udzur sebelumnya " +
                        "tidak lengkap. Streak dilindungi " +
                        "dari perubahan otomatis."
            )
            .assertIsDisplayed()

        composeRule
            .onNodeWithTag(switchTag)
            .assertIsEnabled()
            .assertIsOff()
    }
}
