
package lat.pam.muslimculture.ui.safar

import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.mutableStateOf
import androidx.compose.ui.test.*
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.datastore.preferences.core.PreferenceDataStoreFactory
import androidx.room.Room
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancelAndJoin
import kotlinx.coroutines.runBlocking
import lat.pam.muslimculture.data.local.database.MuslimCultureDatabase
import lat.pam.muslimculture.data.local.entity.PrayerScheduleEntity
import lat.pam.muslimculture.data.local.preferences.PreferencesRepository
import lat.pam.muslimculture.data.model.PrayerType
import lat.pam.muslimculture.data.repository.PrayerRepository
import lat.pam.muslimculture.domain.safar.JamaCheckInResult
import lat.pam.muslimculture.domain.safar.JamaCheckInStatus
import lat.pam.muslimculture.domain.safar.JamaCheckInUseCase
import lat.pam.muslimculture.domain.safar.JamaPair
import lat.pam.muslimculture.domain.safar.JamaType
import org.junit.After
import org.junit.Assert.*
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import java.io.File
import java.time.Clock
import java.time.Instant
import java.time.LocalDate
import java.time.LocalTime
import java.time.ZoneId
import java.time.ZoneOffset
import java.util.UUID
import java.util.concurrent.atomic.AtomicLong

@RunWith(AndroidJUnit4::class)
class JamaCheckInDialogTest {

    @get:Rule
    val composeRule = createComposeRule()

    private val profileId = "local"
    private val locationKey = "test-location"

    private val prayerDate =
        LocalDate.of(2026, 12, 31)

    private val jakarta =
        ZoneId.of("Asia/Jakarta")

    private lateinit var database: MuslimCultureDatabase
    private lateinit var prayerRepository: PrayerRepository
    private lateinit var preferencesRepository: PreferencesRepository

    private lateinit var dataStoreJob: Job
    private lateinit var preferencesFile: File

    private lateinit var useCase: JamaCheckInUseCase

    private val showDialog = mutableStateOf(true)

    private var contentSet = false

    private var savedResult: JamaCheckInResult? = null

    private fun at(
        hour: Int,
        minute: Int,
        dayOffset: Long = 0L
    ): Long {

        return prayerDate
            .plusDays(dayOffset)
            .atTime(hour, minute)
            .atZone(jakarta)
            .toInstant()
            .toEpochMilli()
    }

    // Clock yang dapat diubah selama pengujian.
    private class AdjustableClock(
        private val currentTime: AtomicLong,
        private val zone: ZoneId = ZoneOffset.UTC
    ) : Clock() {

        override fun getZone(): ZoneId = zone

        override fun withZone(zone: ZoneId): Clock =
            AdjustableClock(currentTime, zone)

        override fun instant(): Instant =
            Instant.ofEpochMilli(currentTime.get())
    }

    private val currentTime =
        AtomicLong(at(12, 15))

    @Before
    fun setUp(): Unit = runBlocking {

        val context = InstrumentationRegistry
            .getInstrumentation()
            .targetContext

        database = Room.inMemoryDatabaseBuilder(
            context,
            MuslimCultureDatabase::class.java
        ).build()

        prayerRepository =
            PrayerRepository(database)

        preferencesFile = File(
            context.cacheDir,
            "mc14_dialog_${UUID.randomUUID()}.preferences_pb"
        )

        dataStoreJob = SupervisorJob()

        val dataStore =
            PreferenceDataStoreFactory.create(
                scope = CoroutineScope(
                    Dispatchers.IO + dataStoreJob
                ),
                produceFile = { preferencesFile }
            )

        preferencesRepository =
            PreferencesRepository(dataStore)

        preferencesRepository.setSafarActive(
            profileId,
            true
        )

        seedSchedule(prayerDate)

        seedSchedule(
            prayerDate.plusDays(1)
        )

        useCase = JamaCheckInUseCase(
            database = database,
            preferencesRepository = preferencesRepository,
            clock = AdjustableClock(currentTime)
        )
    }

    @After
    fun tearDown() {

        try {

            if (contentSet) {

                composeRule.runOnIdle {
                    showDialog.value = false
                }

                composeRule.waitForIdle()
            }

        } finally {

            runBlocking {
                dataStoreJob.cancelAndJoin()
            }

            database.close()

            preferencesFile.delete()
        }
    }

    private suspend fun seedSchedule(
        date: LocalDate
    ) {

        val prayerTimes = listOf(
            PrayerType.SUBUH to LocalTime.of(4, 50),
            PrayerType.DZUHUR to LocalTime.of(12, 0),
            PrayerType.ASHAR to LocalTime.of(15, 30),
            PrayerType.MAGHRIB to LocalTime.of(18, 0),
            PrayerType.ISYA to LocalTime.of(19, 10)
        )

        val schedules = prayerTimes.map {
                (type, time) ->

            PrayerScheduleEntity(
                profileId = profileId,
                prayerDate = date.toString(),
                prayerType = type.name,
                scheduledAtMillis = date
                    .atTime(time)
                    .atZone(jakarta)
                    .toInstant()
                    .toEpochMilli(),
                zoneId = jakarta.id,
                locationKey = locationKey,
                calculatedAtMillis = at(0, 0)
            )
        }

        prayerRepository.saveSchedules(schedules)
    }

    private fun launchDialog(
        pair: JamaPair = JamaPair.DZUHUR_ASHAR,
        location: String = locationKey
    ) {

        composeRule.setContent {

            MaterialTheme {

                Text("Jama' test host")

                if (showDialog.value) {

                    JamaCheckInDialog(
                        profileId = profileId,
                        prayerDate = prayerDate,
                        pair = pair,
                        locationKey = location,
                        jamaCheckInUseCase = useCase,

                        onDismissRequest = {
                            showDialog.value = false
                        },

                        onSuccess = { result ->

                            savedResult = result

                            showDialog.value = false
                        }
                    )
                }
            }
        }

        contentSet = true
    }

    private fun awaitText(
        text: String
    ) {

        composeRule.waitUntil(
            timeoutMillis = 15000L
        ) {

            composeRule
                .onAllNodesWithText(text)
                .fetchSemanticsNodes()
                .isNotEmpty()
        }
    }

    private fun awaitClosed() {

        composeRule.waitUntil(
            timeoutMillis = 15000L
        ) {

            composeRule
                .onAllNodesWithTag(
                    "jama_confirm_button"
                )
                .fetchSemanticsNodes()
                .isEmpty()
        }
    }

    private fun confirmCompleted() {

        composeRule
            .onNodeWithTag(
                "jama_confirm_completed"
            )
            .performScrollTo()
            .performClick()
    }

    private fun confirmButton() =
        composeRule.onNodeWithTag(
            "jama_confirm_button"
        )

    private fun assertNoRecords() {

        runBlocking {

            assertTrue(
                prayerRepository
                    .getAllCheckIns(profileId)
                    .isEmpty()
            )
        }
    }

    private fun awaitSuccess(
        expectedType: JamaType
    ) {

        awaitClosed()

        composeRule.runOnIdle {

            assertEquals(
                JamaCheckInStatus.SUCCESS,
                savedResult?.status
            )

            assertEquals(
                expectedType,
                savedResult?.jamaType
            )
        }
    }

    // Test 1: Preview tidak menyimpan check-in.
    @Test
    fun taqdimPreviewRequiresConfirmation() {

        launchDialog()

        awaitText("Check-in Jama' Taqdim")

        composeRule
            .onNodeWithText("Dzuhur dan Ashar")
            .assertIsDisplayed()

        confirmButton()
            .assertIsNotEnabled()

        assertNoRecords()

        confirmCompleted()

        confirmButton()
            .assertIsEnabled()

        // Membatalkan dialog tidak menyimpan data.
        composeRule
            .onNodeWithText("Batal")
            .performClick()

        awaitClosed()

        assertNoRecords()

        composeRule.runOnIdle {
            assertNull(savedResult)
        }
    }

    // Test 2: Taqdim menyimpan kedua shalat.
    @Test
    fun taqdimConfirmationSavesBothPrayers() {

        launchDialog()

        awaitText("Check-in Jama' Taqdim")

        composeRule
            .onNodeWithTag(
                "jama_first_congregation"
            )
            .performScrollTo()
            .performClick()

        confirmCompleted()

        confirmButton().performClick()

        awaitSuccess(JamaType.TAQDIM)

        runBlocking {

            val records =
                prayerRepository.getAllCheckIns(
                    profileId
                )

            assertEquals(2, records.size)

            val dzuhur = records.first {
                it.prayerType == PrayerType.DZUHUR.name
            }

            val ashar = records.first {
                it.prayerType == PrayerType.ASHAR.name
            }

            assertEquals("TAQDIM", dzuhur.jamaType)

            assertEquals("TAQDIM", ashar.jamaType)

            assertTrue(dzuhur.isCongregation)

            assertFalse(ashar.isCongregation)

            assertTrue(dzuhur.isOnTime)

            assertFalse(ashar.isOnTime)
        }
    }

    // Test 3: Waktu Ashar terdeteksi sebagai Ta'khir.
    @Test
    fun asharTimeAutomaticallyDetectsTakhir() {

        currentTime.set(at(15, 45))

        launchDialog()

        awaitText("Check-in Jama' Ta'khir")

        confirmCompleted()

        confirmButton().performClick()

        awaitSuccess(JamaType.TAKHIR)

        runBlocking {

            val records =
                prayerRepository.getAllCheckIns(
                    profileId
                )

            assertEquals(2, records.size)

            assertTrue(
                records.all {
                    it.jamaType == "TAKHIR"
                }
            )
        }
    }

    // Test 4: Jama' Isya lintas tengah malam.
    @Test
    fun afterMidnightJamaUsesOriginalPrayerDate() {

        currentTime.set(at(0, 30, 1L))

        launchDialog(
            pair = JamaPair.MAGHRIB_ISYA
        )

        awaitText("Check-in Jama' Ta'khir")

        composeRule
            .onNodeWithText("Maghrib dan Isya")
            .assertIsDisplayed()

        confirmCompleted()

        confirmButton().performClick()

        awaitSuccess(JamaType.TAKHIR)

        runBlocking {

            val records =
                prayerRepository.getAllCheckIns(
                    profileId
                )

            assertEquals(2, records.size)

            assertTrue(
                records.all {
                    it.prayerDate ==
                            prayerDate.toString()
                }
            )
        }
    }

    // Test 5: Mode Safar tidak aktif.
    @Test
    fun inactiveSafarDisablesConfirmation() {

        runBlocking {

            preferencesRepository.setSafarActive(
                profileId,
                false
            )
        }

        launchDialog()

        awaitText(
            "Aktifkan Mode Safar terlebih dahulu."
        )

        confirmButton()
            .assertIsNotEnabled()

        assertNoRecords()
    }

    // Test 6: Jama' yang sudah tercatat ditolak.
    @Test
    fun completedPairDisablesConfirmation() {

        runBlocking {

            val result = useCase.execute(
                profileId = profileId,
                prayerDate = prayerDate,
                pair = JamaPair.DZUHUR_ASHAR,
                locationKey = locationKey
            )

            assertEquals(
                JamaCheckInStatus.SUCCESS,
                result.status
            )
        }

        launchDialog()

        awaitText(
            "Salah satu atau kedua shalat sudah tercatat."
        )

        confirmButton()
            .assertIsNotEnabled()

        runBlocking {

            assertEquals(
                2,
                prayerRepository
                    .getAllCheckIns(profileId)
                    .size
            )
        }
    }

    // Test 7: Jadwal tidak ditemukan.
    @Test
    fun missingScheduleDisablesConfirmation() {

        launchDialog(
            location = "unknown-location"
        )

        awaitText(
            "Jadwal shalat belum tersedia."
        )

        confirmButton()
            .assertIsNotEnabled()

        assertNoRecords()
    }

    // Test 8: Pergantian waktu saat konfirmasi.
    @Test
    fun changedJamaTypeRequiresSecondConfirmation() {

        currentTime.set(at(15, 29))

        launchDialog()

        awaitText("Check-in Jama' Taqdim")

        confirmCompleted()

        // Waktu berubah menjadi Ashar.
        currentTime.set(at(15, 30))

        confirmButton().performClick()

        awaitText("Check-in Jama' Ta'khir")

        awaitText(
            "Waktu shalat berubah. " +
                    "Periksa jenis jama' dan konfirmasi ulang."
        )

        confirmButton()
            .assertIsNotEnabled()

        assertNoRecords()

        // Pengguna mengonfirmasi kembali.
        confirmCompleted()

        confirmButton().performClick()

        awaitSuccess(JamaType.TAKHIR)

        runBlocking {

            val records =
                prayerRepository.getAllCheckIns(
                    profileId
                )

            assertEquals(2, records.size)

            assertTrue(
                records.all {
                    it.jamaType == "TAKHIR"
                }
            )
        }
    }

    // Test 9: Safar dinonaktifkan setelah preview.
    @Test
    fun safarDeactivatedAfterPreviewRejectsSave() {

        launchDialog()

        awaitText("Check-in Jama' Taqdim")

        confirmCompleted()

        runBlocking {

            preferencesRepository.setSafarActive(
                profileId,
                false
            )
        }

        confirmButton().performClick()

        awaitText(
            "Aktifkan Mode Safar terlebih dahulu."
        )

        confirmButton()
            .assertIsNotEnabled()

        assertNoRecords()
    }

    // Test 10: Refresh memperbarui jenis jama'
    // tanpa menyimpan data.
    @Test
    fun refreshUpdatesJamaTypeWithoutSaving() {

        currentTime.set(at(15, 29))

        launchDialog()

        awaitText("Check-in Jama' Taqdim")

        confirmCompleted()

        currentTime.set(at(15, 30))

        composeRule
            .onNodeWithTag(
                "jama_refresh_button"
            )
            .performScrollTo()
            .performClick()

        awaitText("Check-in Jama' Ta'khir")

        confirmButton()
            .assertIsNotEnabled()

        assertNoRecords()
    }
}
