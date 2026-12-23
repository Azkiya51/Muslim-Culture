package lat.pam.muslimculture.ui.checkin

import androidx.compose.material3.Button
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.*
import androidx.compose.ui.test.*
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.test.ext.junit.runners.AndroidJUnit4
import lat.pam.muslimculture.data.model.PrayerType
import lat.pam.muslimculture.domain.checkin.CheckInResult
import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import java.time.LocalDate

@RunWith(AndroidJUnit4::class)
class PrayerCheckInDialogTest {

    @get:Rule
    val composeRule = createComposeRule()

    private val confirmationCalls = mutableListOf<Boolean>()

    private fun launchTestScreen(
        respond: suspend (Boolean) -> CheckInResult = {
            CheckInResult.SUCCESS
        }
    ) {

        composeRule.setContent {

            MaterialTheme {

                var showDialog by remember {
                    mutableStateOf(false)
                }

                Button(
                    onClick = { showDialog = true }
                ) {
                    Text("Check-in")
                }

                if (showDialog) {

                    PrayerCheckInDialog(
                        prayerType = PrayerType.DZUHUR,
                        prayerDate = LocalDate.of(2026, 12, 23),

                        onDismissRequest = {
                            showDialog = false
                        },

                        onConfirm = { isCongregation ->

                            confirmationCalls.add(isCongregation)

                            respond(isCongregation)
                        },

                        onSuccess = {
                            showDialog = false
                        }
                    )
                }
            }
        }
    }

    private fun openDialog() {

        composeRule.onNodeWithText("Check-in")
            .performClick()

        composeRule.onNodeWithText("Check-in Dzuhur")
            .assertIsDisplayed()
    }

    // Test 1: Check-in shalat sendiri.
    @Test
    fun individualCheckInCompletesInTwoTaps() {

        launchTestScreen()

        openDialog()

        composeRule.onNodeWithText("Shalat sendiri")
            .performClick()

        composeRule.onNodeWithText("Check-in Dzuhur")
            .assertDoesNotExist()

        composeRule.runOnIdle {
            assertEquals(
                listOf(false),
                confirmationCalls
            )
        }
    }

    // Test 2: Check-in berjamaah.
    @Test
    fun congregationCheckInCompletesInTwoTaps() {

        launchTestScreen()

        openDialog()

        composeRule.onNodeWithText("Berjamaah di masjid")
            .performClick()

        composeRule.onNodeWithText("Check-in Dzuhur")
            .assertDoesNotExist()

        composeRule.runOnIdle {
            assertEquals(
                listOf(true),
                confirmationCalls
            )
        }
    }

    // Test 3: Check-in terlalu awal.
    @Test
    fun earlyCheckInShowsError() {

        launchTestScreen {
            CheckInResult.TOO_EARLY
        }

        openDialog()

        composeRule.onNodeWithText("Shalat sendiri")
            .performClick()

        composeRule.onNodeWithText("Belum masuk waktu shalat.")
            .assertIsDisplayed()
    }

    // Test 4: Check-in terlambat.
    @Test
    fun lateCheckInShowsError() {

        launchTestScreen {
            CheckInResult.TOO_LATE
        }

        openDialog()

        composeRule.onNodeWithText("Shalat sendiri")
            .performClick()

        composeRule.onNodeWithText(
            "Waktu check-in sudah berakhir."
        ).assertIsDisplayed()
    }

    // Test 5: Check-in duplikat.
    @Test
    fun duplicateCheckInShowsError() {

        launchTestScreen {
            CheckInResult.ALREADY_CHECKED_IN
        }

        openDialog()

        composeRule.onNodeWithText("Berjamaah di masjid")
            .performClick()

        composeRule.onNodeWithText(
            "Shalat ini sudah tercatat."
        ).assertIsDisplayed()
    }

    // Test 6: Jadwal tidak tersedia.
    @Test
    fun missingScheduleShowsError() {

        launchTestScreen {
            CheckInResult.SCHEDULE_NOT_FOUND
        }

        openDialog()

        composeRule.onNodeWithText("Shalat sendiri")
            .performClick()

        composeRule.onNodeWithText(
            "Jadwal shalat belum tersedia."
        ).assertIsDisplayed()
    }

    // Test 7: Membatalkan dialog check-in.
    @Test
    fun cancelDialogDoesNotSubmitCheckIn() {

        launchTestScreen()

        openDialog()

        composeRule.onNodeWithText("Batal")
            .performClick()

        composeRule.onNodeWithText("Check-in Dzuhur")
            .assertDoesNotExist()

        composeRule.runOnIdle {
            assertEquals(
                0,
                confirmationCalls.size
            )
        }
    }

    // Test 8: Terjadi kesalahan penyimpanan.
    @Test
    fun storageFailureShowsError() {

        launchTestScreen {
            throw IllegalStateException(
                "Simulated storage failure"
            )
        }

        openDialog()

        composeRule.onNodeWithText("Shalat sendiri")
            .performClick()

        composeRule.onNodeWithText(
            "Gagal menyimpan check-in. Silakan coba lagi."
        ).assertIsDisplayed()
    }
}