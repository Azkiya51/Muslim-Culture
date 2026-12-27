
package lat.pam.muslimculture.domain.safar

import android.content.Context
import androidx.datastore.preferences.core.PreferenceDataStoreFactory
import androidx.room.Room
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.cancelAndJoin
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import lat.pam.muslimculture.data.local.database.MuslimCultureDatabase
import lat.pam.muslimculture.data.local.entity.PrayerCheckInEntity
import lat.pam.muslimculture.data.local.entity.PrayerScheduleEntity
import lat.pam.muslimculture.data.local.preferences.PreferencesRepository
import lat.pam.muslimculture.data.model.PrayerType
import lat.pam.muslimculture.data.repository.PrayerRepository
import org.junit.After
import org.junit.Assert.*
import org.junit.Before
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
import lat.pam.muslimculture.data.repository.StreakRepository
import lat.pam.muslimculture.domain.checkin.CheckInResult
import lat.pam.muslimculture.domain.checkin.CheckInUseCase
import lat.pam.muslimculture.domain.streak.BlueStreakStatus
import lat.pam.muslimculture.domain.streak.OrangeStreakRecoveryStatus
import lat.pam.muslimculture.domain.udzur.UdzurBlueStreakUseCase
import lat.pam.muslimculture.domain.udzur.UdzurOrangeStreakUseCase

@RunWith(AndroidJUnit4::class)
class JamaCheckInUseCaseTest {

    private val profileId = "local"
    private val locationKey = "test-location"

    private val prayerDate =
        LocalDate.of(2026, 12, 31)

    private val jakarta =
        ZoneId.of("Asia/Jakarta")

    private lateinit var context: Context
    private lateinit var databaseName: String
    private lateinit var preferencesFile: File

    private lateinit var database: MuslimCultureDatabase
    private lateinit var prayerRepository: PrayerRepository
    private lateinit var preferencesRepository: PreferencesRepository
    private lateinit var dataStoreJob: Job

    @Before
    fun setUp(): Unit = runBlocking {

        context = InstrumentationRegistry
            .getInstrumentation()
            .targetContext

        val id = UUID.randomUUID().toString()

        databaseName = "mc14_$id.db"

        preferencesFile = File(
            context.cacheDir,
            "mc14_$id.preferences_pb"
        )

        openStorage()

        seedSchedule(prayerDate)

        seedSchedule(
            prayerDate.plusDays(1)
        )

        preferencesRepository.setSafarActive(
            profileId,
            true
        )
    }

    @After
    fun tearDown(): Unit = runBlocking {

        closeStorage()

        context.deleteDatabase(databaseName)

        preferencesFile.delete()
    }

    private fun openStorage() {

        database = Room.databaseBuilder(
            context,
            MuslimCultureDatabase::class.java,
            databaseName
        ).build()

        prayerRepository = PrayerRepository(database)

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
    }

    private suspend fun closeStorage() {

        database.close()

        dataStoreJob.cancelAndJoin()
    }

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

    private suspend fun seedSchedule(
        date: LocalDate,
        zone: ZoneId = jakarta,
        transform: (PrayerScheduleEntity) ->
        PrayerScheduleEntity = { it }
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

            transform(
                PrayerScheduleEntity(
                    profileId = profileId,
                    prayerDate = date.toString(),
                    prayerType = type.name,
                    scheduledAtMillis = date
                        .atTime(time)
                        .atZone(zone)
                        .toInstant()
                        .toEpochMilli(),
                    zoneId = zone.id,
                    locationKey = locationKey,
                    calculatedAtMillis = at(0, 0),

                    sunriseMillis = if (type == PrayerType.SUBUH) {
                        date.atTime(6, 0)
                            .atZone(zone)
                            .toInstant()
                            .toEpochMilli()
                    } else {
                        null
                    }
                )
            )
        }

        prayerRepository.saveSchedules(schedules)
    }

    private suspend fun execute(
        pair: JamaPair,
        currentTime: Long,
        date: LocalDate = prayerDate,
        user: String = profileId,
        location: String = locationKey,
        firstCongregation: Boolean = false,
        secondCongregation: Boolean = false,
        expectedType: JamaType? = null
    ): JamaCheckInResult {

        val clock = Clock.fixed(
            Instant.ofEpochMilli(currentTime),
            ZoneOffset.UTC
        )

        return JamaCheckInUseCase(
            database = database,
            preferencesRepository = preferencesRepository,
            clock = clock
        ).execute(
            profileId = user,
            prayerDate = date,
            pair = pair,
            locationKey = location,
            isFirstPrayerCongregation = firstCongregation,
            isSecondPrayerCongregation = secondCongregation,
            expectedJamaType = expectedType
        )
    }

    private suspend fun records(
        date: LocalDate = prayerDate
    ): List<PrayerCheckInEntity> {

        return prayerRepository.getCheckIns(
            profileId,
            date.toString()
        )
    }

    private suspend fun assertNoRecords() {

        assertTrue(
            prayerRepository
                .getAllCheckIns(profileId)
                .isEmpty()
        )
    }

    private suspend fun assertSavedPair(
        pair: JamaPair,
        type: JamaType,
        currentTime: Long,
        firstOnTime: Boolean,
        secondOnTime: Boolean
    ) {

        val saved = records()

        assertEquals(2, saved.size)

        val first = saved.first {
            it.prayerType == pair.firstPrayer.name
        }

        val second = saved.first {
            it.prayerType == pair.secondPrayer.name
        }

        assertEquals(type.name, first.jamaType)
        assertEquals(type.name, second.jamaType)

        assertEquals(currentTime, first.checkedInAtMillis)
        assertEquals(currentTime, second.checkedInAtMillis)

        assertEquals(firstOnTime, first.isOnTime)
        assertEquals(secondOnTime, second.isOnTime)

        saved.forEach { checkIn ->

            assertEquals(profileId, checkIn.profileId)

            assertEquals(
                prayerDate.toString(),
                checkIn.prayerDate
            )

            assertEquals(jakarta.id, checkIn.zoneId)

            assertFalse(checkIn.isSynced)
        }

        val schedules = prayerRepository.getSchedules(
            profileId,
            prayerDate.toString(),
            locationKey
        )

        saved.forEach { checkIn ->

            val schedule = schedules.first {
                it.prayerType == checkIn.prayerType
            }

            assertEquals(
                schedule.scheduledAtMillis,
                checkIn.scheduledAtMillis
            )
        }
    }

    // Test 1: Mode Safar tidak aktif.
    @Test
    fun inactiveSafarRejectsJama(): Unit = runBlocking {

        preferencesRepository.setSafarActive(
            profileId,
            false
        )

        val result = execute(
            JamaPair.DZUHUR_ASHAR,
            at(12, 15)
        )

        assertEquals(
            JamaCheckInStatus.SAFAR_INACTIVE,
            result.status
        )

        assertNoRecords()
    }

    // Test 2: Dzuhur - Ashar Taqdim.
    @Test
    fun dzuhurTaqdimSavesBothPrayers(): Unit = runBlocking {

        val now = at(12, 15)

        val result = execute(
            pair = JamaPair.DZUHUR_ASHAR,
            currentTime = now,
            firstCongregation = true
        )

        assertEquals(JamaCheckInStatus.SUCCESS, result.status)

        assertEquals(JamaType.TAQDIM, result.jamaType)

        assertSavedPair(
            JamaPair.DZUHUR_ASHAR,
            JamaType.TAQDIM,
            now,
            true,
            false
        )

        assertTrue(
            records().first {
                it.prayerType == PrayerType.DZUHUR.name
            }.isCongregation
        )

        assertFalse(
            records().first {
                it.prayerType == PrayerType.ASHAR.name
            }.isCongregation
        )
    }

    // Test 3: Dzuhur - Ashar Ta'khir.
    @Test
    fun asharTakhirSavesBothPrayers(): Unit = runBlocking {

        val now = at(15, 45)

        val result = execute(
            JamaPair.DZUHUR_ASHAR,
            now
        )

        assertEquals(JamaCheckInStatus.SUCCESS, result.status)

        assertEquals(JamaType.TAKHIR, result.jamaType)

        assertSavedPair(
            JamaPair.DZUHUR_ASHAR,
            JamaType.TAKHIR,
            now,
            false,
            true
        )
    }

    // Test 4: Maghrib - Isya Taqdim.
    @Test
    fun maghribTaqdimSavesBothPrayers(): Unit = runBlocking {

        val now = at(18, 20)

        val result = execute(
            JamaPair.MAGHRIB_ISYA,
            now
        )

        assertEquals(JamaCheckInStatus.SUCCESS, result.status)

        assertEquals(JamaType.TAQDIM, result.jamaType)

        assertSavedPair(
            JamaPair.MAGHRIB_ISYA,
            JamaType.TAQDIM,
            now,
            true,
            false
        )
    }

    // Test 5: Maghrib - Isya Ta'khir.
    @Test
    fun isyaTakhirSavesBothPrayers(): Unit = runBlocking {

        val now = at(19, 30)

        val result = execute(
            JamaPair.MAGHRIB_ISYA,
            now
        )

        assertEquals(JamaCheckInStatus.SUCCESS, result.status)

        assertEquals(JamaType.TAKHIR, result.jamaType)

        assertSavedPair(
            JamaPair.MAGHRIB_ISYA,
            JamaType.TAKHIR,
            now,
            false,
            true
        )
    }

    // Test 6: Jama' setelah pergantian tanggal.
    @Test
    fun afterMidnightUsesOriginalPrayerDate(): Unit =
        runBlocking {

            val now = at(0, 30, 1L)

            val result = execute(
                JamaPair.MAGHRIB_ISYA,
                now
            )

            assertEquals(
                JamaCheckInStatus.SUCCESS,
                result.status
            )

            assertEquals(JamaType.TAKHIR, result.jamaType)

            assertSavedPair(
                JamaPair.MAGHRIB_ISYA,
                JamaType.TAKHIR,
                now,
                false,
                false
            )

            assertTrue(
                records(prayerDate.plusDays(1))
                    .isEmpty()
            )
        }

    // Test 7: Check-in terlalu awal.
    @Test
    fun tooEarlyDoesNotSaveCheckIns(): Unit = runBlocking {

        val result = execute(
            JamaPair.DZUHUR_ASHAR,
            at(11, 59)
        )

        assertEquals(
            JamaCheckInStatus.TOO_EARLY,
            result.status
        )

        assertNoRecords()
    }

    // Test 8: Check-in terlalu terlambat.
    @Test
    fun tooLateDoesNotSaveCheckIns(): Unit = runBlocking {

        val result = execute(
            JamaPair.DZUHUR_ASHAR,
            at(18, 0)
        )

        assertEquals(
            JamaCheckInStatus.TOO_LATE,
            result.status
        )

        assertNoRecords()
    }

    // Test 9: Tidak tersedia jadwal Subuh berikutnya.
    @Test
    fun missingNextSubuhRejectsJama(): Unit = runBlocking {

        val result = execute(
            pair = JamaPair.MAGHRIB_ISYA,
            currentTime = at(19, 30, 1L),
            date = prayerDate.plusDays(1)
        )

        assertEquals(
            JamaCheckInStatus.SCHEDULE_NOT_FOUND,
            result.status
        )

        assertNoRecords()
    }

    // Test 10: Lokasi tidak sesuai.
    @Test
    fun wrongLocationRejectsJama(): Unit = runBlocking {

        val result = execute(
            pair = JamaPair.DZUHUR_ASHAR,
            currentTime = at(12, 15),
            location = "unknown-location"
        )

        assertEquals(
            JamaCheckInStatus.SCHEDULE_NOT_FOUND,
            result.status
        )

        assertNoRecords()
    }

    // Test 11: Zona waktu jadwal berbeda.
    @Test
    fun inconsistentZoneRejectsJama(): Unit = runBlocking {

        seedSchedule(
            date = prayerDate.plusDays(1),
            zone = ZoneId.of("Asia/Makassar")
        )

        val result = execute(
            JamaPair.MAGHRIB_ISYA,
            at(19, 30)
        )

        assertEquals(
            JamaCheckInStatus.INVALID_SCHEDULE,
            result.status
        )

        assertNoRecords()
    }

    // Test 12: Timestamp tidak cocok dengan tanggal ibadah.
    @Test
    fun invalidScheduleDateRejectsJama(): Unit = runBlocking {

        seedSchedule(prayerDate) { schedule ->

            if (
                schedule.prayerType ==
                PrayerType.DZUHUR.name
            ) {
                schedule.copy(
                    scheduledAtMillis = at(12, 0, 1L)
                )
            } else {
                schedule
            }
        }

        val result = execute(
            JamaPair.DZUHUR_ASHAR,
            at(12, 15)
        )

        assertEquals(
            JamaCheckInStatus.INVALID_SCHEDULE,
            result.status
        )

        assertNoRecords()
    }

    // Test 13: Duplikasi kedua shalat.
    @Test
    fun repeatedJamaDoesNotDuplicateRecords(): Unit =
        runBlocking {

            val first = execute(
                JamaPair.DZUHUR_ASHAR,
                at(12, 15)
            )

            assertEquals(
                JamaCheckInStatus.SUCCESS,
                first.status
            )

            val before = records()

            val duplicate = execute(
                JamaPair.DZUHUR_ASHAR,
                at(12, 20)
            )

            assertEquals(
                JamaCheckInStatus.ALREADY_CHECKED_IN,
                duplicate.status
            )

            assertEquals(before, records())

            assertEquals(2, records().size)
        }

    // Test 14: Salah satu shalat sudah tercatat.
    @Test
    fun partiallyExistingPairIsRejectedAtomically(): Unit =
        runBlocking {

            val existing = PrayerCheckInEntity(
                profileId = profileId,
                prayerDate = prayerDate.toString(),
                prayerType = PrayerType.DZUHUR.name,
                scheduledAtMillis = at(12, 0),
                checkedInAtMillis = at(12, 10),
                zoneId = jakarta.id,
                isOnTime = true,
                updatedAtMillis = at(12, 10)
            )

            assertTrue(
                prayerRepository.recordCheckIn(existing)
            )

            val before = records()

            val result = execute(
                JamaPair.DZUHUR_ASHAR,
                at(15, 45)
            )

            assertEquals(
                JamaCheckInStatus.ALREADY_CHECKED_IN,
                result.status
            )

            assertEquals(before, records())

            assertEquals(1, records().size)

            assertNull(
                prayerRepository.findCheckIn(
                    profileId,
                    prayerDate.toString(),
                    PrayerType.ASHAR.name
                )
            )
        }

    // Test 15: Jenis jama' berubah setelah dialog dibuka.
    @Test
    fun changedJamaTypeRequiresConfirmation(): Unit =
        runBlocking {

            val result = execute(
                pair = JamaPair.DZUHUR_ASHAR,
                currentTime = at(15, 30),
                expectedType = JamaType.TAQDIM
            )

            assertEquals(
                JamaCheckInStatus.JAMA_TYPE_CHANGED,
                result.status
            )

            assertEquals(JamaType.TAKHIR, result.jamaType)

            assertNoRecords()
        }

    // Test 16: Input tidak valid.
    @Test
    fun blankInputRejectsJama(): Unit = runBlocking {

        val invalidProfile = execute(
            pair = JamaPair.DZUHUR_ASHAR,
            currentTime = at(12, 15),
            user = ""
        )

        val invalidLocation = execute(
            pair = JamaPair.DZUHUR_ASHAR,
            currentTime = at(12, 15),
            location = ""
        )

        assertEquals(
            JamaCheckInStatus.INVALID_INPUT,
            invalidProfile.status
        )

        assertEquals(
            JamaCheckInStatus.INVALID_INPUT,
            invalidLocation.status
        )

        assertNoRecords()
    }

    // Test 17: Data tetap tersimpan setelah dibuka ulang.
    @Test
    fun jamaAndSafarPersistAfterReopen(): Unit =
        runBlocking {

            val result = execute(
                JamaPair.MAGHRIB_ISYA,
                at(18, 20)
            )

            assertEquals(
                JamaCheckInStatus.SUCCESS,
                result.status
            )

            val before = records()

            closeStorage()

            openStorage()

            assertTrue(
                preferencesRepository
                    .observePreferences(profileId)
                    .first()
                    .isSafarActive
            )

            assertEquals(before, records())

            assertEquals(2, records().size)
        }

    // Test 18: Dua konfirmasi jama' bersamaan.
    @Test
    fun concurrentRequestsSaveOnlyOnePair(): Unit =
        runBlocking {

            val results = listOf(

                async {
                    execute(
                        JamaPair.DZUHUR_ASHAR,
                        at(12, 15)
                    )
                },

                async {
                    execute(
                        JamaPair.DZUHUR_ASHAR,
                        at(12, 15)
                    )
                }

            ).awaitAll()

            assertEquals(
                1,
                results.count {
                    it.status == JamaCheckInStatus.SUCCESS
                }
            )

            assertEquals(
                1,
                results.count {
                    it.status ==
                            JamaCheckInStatus.ALREADY_CHECKED_IN
                }
            )

            assertEquals(2, records().size)
        }

    private suspend fun recalculateBlue() =
        UdzurBlueStreakUseCase(
            database = database,
            preferencesRepository =
                preferencesRepository
        ).recalculate(profileId)

    private suspend fun recoverOrange(
        currentTime: Long = at(5, 5, 1L)
    ) =
        UdzurOrangeStreakUseCase(
            database = database,
            preferencesRepository =
                preferencesRepository,
            clock = Clock.fixed(
                Instant.ofEpochMilli(currentTime),
                ZoneOffset.UTC
            )
        ).recover(
            profileId = profileId,
            firstTrackedDate = prayerDate,
            currentZone = jakarta,
            resolveLocationKey = {
                locationKey
            }
        )

    private suspend fun completeSubuh() {

        val result = CheckInUseCase(
            prayerRepository = prayerRepository,
            clock = Clock.fixed(
                Instant.ofEpochMilli(at(5, 0)),
                ZoneOffset.UTC
            )
        ).execute(
            profileId = profileId,
            prayerDate = prayerDate,
            prayerType = PrayerType.SUBUH,
            locationKey = locationKey,
            isCongregation = false
        )

        assertEquals(
            CheckInResult.SUCCESS,
            result
        )
    }

    private suspend fun completeBothJamaPairs() {

        val afternoon = execute(
            JamaPair.DZUHUR_ASHAR,
            at(12, 15)
        )

        val evening = execute(
            JamaPair.MAGHRIB_ISYA,
            at(19, 30)
        )

        assertEquals(
            JamaCheckInStatus.SUCCESS,
            afternoon.status
        )

        assertEquals(
            JamaCheckInStatus.SUCCESS,
            evening.status
        )
    }

    // Test 19: Jama' tidak otomatis memberikan
    // dua poin Api Biru untuk setiap pasangan.
    @Test
    fun jamaAwardsBlueByActualPrayerTime(): Unit =
        runBlocking {

            completeBothJamaPairs()

            val result = recalculateBlue()

            assertEquals(0, result.previousCount)

            assertEquals(2, result.currentCount)

            assertEquals(
                BlueStreakStatus.UPDATED,
                result.status
            )

            assertEquals(4, records().size)

            // Kalkulasi ulang tidak menambah poin.
            val repeated = recalculateBlue()

            assertEquals(2, repeated.currentCount)

            assertEquals(
                BlueStreakStatus.UNCHANGED,
                repeated.status
            )
        }

    // Test 20: Jama' sah menurut jendela aplikasi,
    // tetapi berada di luar batas Api Biru.
    @Test
    fun lateJamaDoesNotAwardBluePoints(): Unit =
        runBlocking {

            val afternoon = execute(
                JamaPair.DZUHUR_ASHAR,
                at(13, 0)
            )

            val evening = execute(
                JamaPair.MAGHRIB_ISYA,
                at(0, 30, 1L)
            )

            assertEquals(
                JamaCheckInStatus.SUCCESS,
                afternoon.status
            )

            assertEquals(
                JamaCheckInStatus.SUCCESS,
                evening.status
            )

            assertEquals(4, records().size)

            assertEquals(
                0,
                records().count {
                    it.isOnTime
                }
            )

            val result = recalculateBlue()

            assertEquals(0, result.currentCount)

            assertEquals(
                BlueStreakStatus.UNCHANGED,
                result.status
            )
        }

    // Test 21: Subuh dan kedua pasangan jama'
    // memenuhi seluruh lima shalat wajib.
    @Test
    fun completeJamaDayIncrementsOrangeStreak(): Unit =
        runBlocking {

            completeSubuh()

            completeBothJamaPairs()

            assertEquals(5, records().size)

            val result = recoverOrange()

            assertEquals(1, result.finalizedDays)

            assertEquals(1, result.state.count)

            assertEquals(
                prayerDate,
                result.state.lastFinalizedDate
            )

            val stored = StreakRepository(database)
                .getState(profileId)

            assertEquals(
                1,
                stored.dailyOrangeStreak
            )

            // Hari yang sama tidak dihitung ulang.
            val repeated = recoverOrange()

            assertEquals(0, repeated.finalizedDays)

            assertEquals(1, repeated.state.count)
        }

    // Test 22: Jama' tidak menggantikan shalat Subuh.
    @Test
    fun jamaDoesNotHideMissedSubuh(): Unit =
        runBlocking {

            val streakRepository =
                StreakRepository(database)

            streakRepository.updateState(profileId) {
                it.copy(
                    dailyOrangeStreak = 4,
                    lastFinalizedPrayerDate =
                        prayerDate.minusDays(1).toString()
                )
            }

            completeBothJamaPairs()

            assertEquals(4, records().size)

            val result = recoverOrange()

            assertEquals(1, result.finalizedDays)

            assertEquals(0, result.state.count)

            val stored =
                streakRepository.getState(profileId)

            assertEquals(
                0,
                stored.dailyOrangeStreak
            )
        }

    // Test 23: Mode Udzur tetap melindungi streak
    // saat Mode Safar digunakan.
    @Test
    fun udzurFreezeStillAppliesToJama(): Unit =
        runBlocking {

            val streakRepository =
                StreakRepository(database)

            streakRepository.updateState(profileId) {
                it.copy(
                    dailyOrangeStreak = 4,
                    onTimeBlueStreak = 0,
                    lastFinalizedPrayerDate =
                        prayerDate.minusDays(1).toString()
                )
            }

            preferencesRepository.setUdzurActive(
                profileId = profileId,
                active = true,
                timestampMillis = at(11, 0)
            )

            val frozenJama = execute(
                JamaPair.DZUHUR_ASHAR,
                at(12, 15)
            )

            assertEquals(
                JamaCheckInStatus.SUCCESS,
                frozenJama.status
            )

            val frozenBlue = recalculateBlue()

            assertEquals(
                BlueStreakStatus.FROZEN,
                frozenBlue.status
            )

            assertEquals(
                0,
                frozenBlue.currentCount
            )

            val frozenOrange =
                recoverOrange(at(13, 0))

            assertEquals(
                OrangeStreakRecoveryStatus.UDZUR_ACTIVE,
                frozenOrange.status
            )

            assertEquals(
                4,
                frozenOrange.state.count
            )

            preferencesRepository.setUdzurActive(
                profileId = profileId,
                active = false,
                timestampMillis = at(14, 0)
            )

            val normalJama = execute(
                JamaPair.MAGHRIB_ISYA,
                at(18, 20)
            )

            assertEquals(
                JamaCheckInStatus.SUCCESS,
                normalJama.status
            )

            // Hanya check-in di luar periode Udzur
            // yang memberikan Api Biru.
            val resumedBlue = recalculateBlue()

            assertEquals(
                1,
                resumedBlue.currentCount
            )

            // Hari yang terkena Udzur
            // tidak menambah atau mereset Api Oranye.
            val resumedOrange = recoverOrange()

            assertEquals(
                1,
                resumedOrange.finalizedDays
            )

            assertEquals(
                4,
                resumedOrange.state.count
            )

            val stored =
                streakRepository.getState(profileId)

            assertEquals(4, stored.dailyOrangeStreak)

            assertEquals(1, stored.onTimeBlueStreak)
        }

    // Test 24: Riwayat jama' dan streak
    // tetap konsisten setelah storage dibuka ulang.
    @Test
    fun jamaStreakPersistsAfterReopen(): Unit =
        runBlocking {

            completeSubuh()

            completeBothJamaPairs()

            val blue = recalculateBlue()

            val orange = recoverOrange()

            assertEquals(3, blue.currentCount)

            assertEquals(1, orange.state.count)

            val before =
                StreakRepository(database)
                    .getState(profileId)

            val savedRecords = records()

            closeStorage()

            openStorage()

            val after =
                StreakRepository(database)
                    .getState(profileId)

            assertEquals(before, after)

            assertEquals(
                savedRecords,
                records()
            )

            assertEquals(
                3,
                after.onTimeBlueStreak
            )

            assertEquals(
                1,
                after.dailyOrangeStreak
            )

            assertEquals(
                3,
                recalculateBlue().currentCount
            )

            assertEquals(
                1,
                recoverOrange().state.count
            )
        }

    private suspend fun previewAt(
        pair: JamaPair,
        currentTime: Long,
        location: String = locationKey
    ): JamaCheckInResult {

        return JamaCheckInUseCase(
            database = database,
            preferencesRepository = preferencesRepository,
            clock = Clock.fixed(
                Instant.ofEpochMilli(currentTime),
                ZoneOffset.UTC
            )
        ).preview(
            profileId = profileId,
            prayerDate = prayerDate,
            pair = pair,
            locationKey = location
        )
    }

    // Test 25: Preview menentukan jenis jama'
    // tanpa menyimpan check-in.
    @Test
    fun previewDetectsAllJamaTypesWithoutSaving(): Unit =
        runBlocking {

            assertEquals(
                JamaCheckInResult(
                    JamaCheckInStatus.PREVIEW_READY,
                    JamaType.TAQDIM
                ),
                previewAt(
                    JamaPair.DZUHUR_ASHAR,
                    at(12, 15)
                )
            )

            assertEquals(
                JamaCheckInResult(
                    JamaCheckInStatus.PREVIEW_READY,
                    JamaType.TAKHIR
                ),
                previewAt(
                    JamaPair.DZUHUR_ASHAR,
                    at(15, 45)
                )
            )

            assertEquals(
                JamaCheckInResult(
                    JamaCheckInStatus.PREVIEW_READY,
                    JamaType.TAQDIM
                ),
                previewAt(
                    JamaPair.MAGHRIB_ISYA,
                    at(18, 20)
                )
            )

            assertEquals(
                JamaCheckInResult(
                    JamaCheckInStatus.PREVIEW_READY,
                    JamaType.TAKHIR
                ),
                previewAt(
                    JamaPair.MAGHRIB_ISYA,
                    at(19, 30)
                )
            )

            assertNoRecords()
        }

    // Test 26: Preview menolak waktu tidak valid.
    @Test
    fun previewRejectsInvalidTimeWindow(): Unit =
        runBlocking {

            val early = previewAt(
                JamaPair.DZUHUR_ASHAR,
                at(11, 59)
            )

            val late = previewAt(
                JamaPair.DZUHUR_ASHAR,
                at(18, 0)
            )

            assertEquals(
                JamaCheckInStatus.TOO_EARLY,
                early.status
            )

            assertEquals(
                JamaCheckInStatus.TOO_LATE,
                late.status
            )

            assertNoRecords()
        }

    // Test 27: Mode Safar tidak aktif.
    @Test
    fun previewRequiresActiveSafar(): Unit =
        runBlocking {

            preferencesRepository.setSafarActive(
                profileId,
                false
            )

            val result = previewAt(
                JamaPair.DZUHUR_ASHAR,
                at(12, 15)
            )

            assertEquals(
                JamaCheckInStatus.SAFAR_INACTIVE,
                result.status
            )

            assertNoRecords()
        }

    // Test 28: Jadwal tidak tersedia.
    @Test
    fun previewRejectsMissingSchedule(): Unit =
        runBlocking {

            val result = previewAt(
                pair = JamaPair.DZUHUR_ASHAR,
                currentTime = at(12, 15),
                location = "unknown-location"
            )

            assertEquals(
                JamaCheckInStatus.SCHEDULE_NOT_FOUND,
                result.status
            )

            assertNoRecords()
        }

    // Test 29: Pasangan yang sudah tercatat.
    @Test
    fun previewRejectsCompletedPair(): Unit =
        runBlocking {

            val saved = execute(
                JamaPair.DZUHUR_ASHAR,
                at(12, 15)
            )

            assertEquals(
                JamaCheckInStatus.SUCCESS,
                saved.status
            )

            val before = records()

            val result = previewAt(
                JamaPair.DZUHUR_ASHAR,
                at(12, 20)
            )

            assertEquals(
                JamaCheckInStatus.ALREADY_CHECKED_IN,
                result.status
            )

            assertEquals(before, records())
        }

    // Test 30: Jenis jama' berubah saat konfirmasi.
    @Test
    fun previewAndConfirmationHandleTimeChange(): Unit =
        runBlocking {

            val preview = previewAt(
                JamaPair.DZUHUR_ASHAR,
                at(15, 29)
            )

            assertEquals(
                JamaType.TAQDIM,
                preview.jamaType
            )

            val changed = execute(
                pair = JamaPair.DZUHUR_ASHAR,
                currentTime = at(15, 30),
                expectedType = preview.jamaType
            )

            assertEquals(
                JamaCheckInStatus.JAMA_TYPE_CHANGED,
                changed.status
            )

            assertEquals(
                JamaType.TAKHIR,
                changed.jamaType
            )

            assertNoRecords()

            val confirmed = execute(
                pair = JamaPair.DZUHUR_ASHAR,
                currentTime = at(15, 31),
                expectedType = changed.jamaType
            )

            assertEquals(
                JamaCheckInStatus.SUCCESS,
                confirmed.status
            )

            assertEquals(2, records().size)
        }

    // Test 31: Mode Safar dinonaktifkan
    // setelah preview dibuka.
    @Test
    fun deactivatedSafarRejectsConfirmation(): Unit =
        runBlocking {

            val preview = previewAt(
                JamaPair.DZUHUR_ASHAR,
                at(12, 15)
            )

            assertEquals(
                JamaCheckInStatus.PREVIEW_READY,
                preview.status
            )

            preferencesRepository.setSafarActive(
                profileId,
                false
            )

            val result = execute(
                pair = JamaPair.DZUHUR_ASHAR,
                currentTime = at(12, 16),
                expectedType = preview.jamaType
            )

            assertEquals(
                JamaCheckInStatus.SAFAR_INACTIVE,
                result.status
            )

            assertNoRecords()
        }

}
