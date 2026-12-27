package lat.pam.muslimculture.domain.worship

import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock

import lat.pam.muslimculture.data.local.database.MuslimCultureDatabase
import lat.pam.muslimculture.data.local.preferences.PreferencesRepository
import lat.pam.muslimculture.data.model.PrayerType
import lat.pam.muslimculture.data.repository.PrayerRepository

import lat.pam.muslimculture.domain.checkin.CheckInResult
import lat.pam.muslimculture.domain.checkin.CheckInUseCase

import lat.pam.muslimculture.domain.safar.JamaCheckInResult
import lat.pam.muslimculture.domain.safar.JamaCheckInStatus
import lat.pam.muslimculture.domain.safar.JamaCheckInUseCase
import lat.pam.muslimculture.domain.safar.JamaPair
import lat.pam.muslimculture.domain.safar.JamaType

import lat.pam.muslimculture.domain.udzur.UdzurBlueStreakUseCase
import lat.pam.muslimculture.domain.udzur.UdzurOrangeStreakUseCase

import java.time.Clock
import java.time.LocalDate
import java.time.ZoneId

class WorshipCoordinator(

    database: MuslimCultureDatabase,

    private val preferencesRepository:
    PreferencesRepository,

    private val clock: Clock = Clock.systemUTC()

) {

    // Satu mutex bersama untuk operasi ibadah
    // yang berjalan melalui coordinator.
    private companion object {

        val operationMutex = Mutex()
    }

    private val prayerRepository =
        PrayerRepository(database)

    private val recoveryContextProvider =
        WorshipRecoveryContextProvider(
            database = database,
            clock = clock
        )

    private val checkInUseCase =
        CheckInUseCase(
            prayerRepository = prayerRepository,
            clock = clock
        )

    private val jamaCheckInUseCase =
        JamaCheckInUseCase(
            database = database,
            preferencesRepository = preferencesRepository,
            clock = clock
        )

    private val orangeStreakUseCase =
        UdzurOrangeStreakUseCase(
            database = database,
            preferencesRepository = preferencesRepository,
            clock = clock
        )

    private val blueStreakUseCase =
        UdzurBlueStreakUseCase(
            database = database,
            preferencesRepository = preferencesRepository
        )

    // ==================================================
    // CHECK-IN SHALAT BIASA
    // ==================================================

    suspend fun checkIn(

        profileId: String,

        prayerDate: LocalDate,

        prayerType: PrayerType,

        locationKey: String,

        isCongregation: Boolean,

        recoveryContext:
        WorshipRecoveryContext? = null,

        currentZone: ZoneId? = null

    ): WorshipActionResult<CheckInResult> =

        operationMutex.withLock {

            val result = checkInUseCase.execute(

                profileId = profileId,

                prayerDate = prayerDate,

                prayerType = prayerType,

                locationKey = locationKey,

                isCongregation = isCongregation
            )

            val streakRefresh =

                if (result == CheckInResult.SUCCESS) {

                    refreshStreaksUnlocked(
                        profileId = profileId,
                        recoveryContext = recoveryContext,
                        currentZone = currentZone
                    )

                } else {

                    null
                }

            WorshipActionResult(

                result = result,

                streakRefresh = streakRefresh
            )
        }

    // ==================================================
    // PREVIEW JAMA'
    // ==================================================

    suspend fun previewJama(

        profileId: String,

        prayerDate: LocalDate,

        pair: JamaPair,

        locationKey: String

    ): JamaCheckInResult =

        operationMutex.withLock {

            jamaCheckInUseCase.preview(

                profileId = profileId,

                prayerDate = prayerDate,

                pair = pair,

                locationKey = locationKey
            )
        }

    // ==================================================
    // CHECK-IN JAMA'
    // ==================================================

    suspend fun checkInJama(

        profileId: String,

        prayerDate: LocalDate,

        pair: JamaPair,

        locationKey: String,

        expectedJamaType: JamaType,

        isFirstPrayerCongregation: Boolean = false,

        isSecondPrayerCongregation: Boolean = false,

        recoveryContext:
        WorshipRecoveryContext? = null,

        currentZone: ZoneId? = null

    ): WorshipActionResult<JamaCheckInResult> =

        operationMutex.withLock {

            val result = jamaCheckInUseCase.execute(

                profileId = profileId,

                prayerDate = prayerDate,

                pair = pair,

                locationKey = locationKey,

                expectedJamaType = expectedJamaType,

                isFirstPrayerCongregation =
                    isFirstPrayerCongregation,

                isSecondPrayerCongregation =
                    isSecondPrayerCongregation
            )

            val streakRefresh =

                if (
                    result.status ==
                    JamaCheckInStatus.SUCCESS
                ) {

                    refreshStreaksUnlocked(
                        profileId = profileId,
                        recoveryContext = recoveryContext,
                        currentZone = currentZone
                    )

                } else {

                    null
                }

            WorshipActionResult(

                result = result,

                streakRefresh = streakRefresh
            )
        }

    // ==================================================
    // MODE UDZUR
    // ==================================================

    suspend fun setUdzurActive(

        profileId: String,

        active: Boolean,

        recoveryContext:
        WorshipRecoveryContext? = null,

        currentZone: ZoneId? = null

    ): WorshipStreakRefreshResult =

        operationMutex.withLock {

            require(profileId.isNotBlank())

            // Simpan perubahan mode beserta timestamp.
            preferencesRepository.setUdzurActive(

                profileId = profileId,

                active = active,

                timestampMillis = clock.millis()
            )

            // Hitung ulang streak dengan aturan freeze.
            refreshStreaksUnlocked(

                profileId = profileId,

                recoveryContext = recoveryContext,
                currentZone = currentZone
            )
        }

    // ==================================================
    // MODE SAFAR
    // ==================================================

    suspend fun setSafarActive(

        profileId: String,

        active: Boolean

    ) = operationMutex.withLock {

        require(profileId.isNotBlank())

        preferencesRepository.setSafarActive(

            profileId = profileId,

            active = active
        )
    }

    // ==================================================
    // REFRESH DAN RECOVERY STREAK
    // ==================================================

    suspend fun refreshStreaks(

        profileId: String,

        recoveryContext:
        WorshipRecoveryContext? = null,

        currentZone: ZoneId? = null

    ): WorshipStreakRefreshResult =

        operationMutex.withLock {

            require(profileId.isNotBlank())

            refreshStreaksUnlocked(

                profileId = profileId,

                recoveryContext = recoveryContext,
                currentZone = currentZone
            )
        }

    // Fungsi internal.
    // Dipanggil ketika mutex sudah dikunci.
    private suspend fun refreshStreaksUnlocked(

        profileId: String,

        recoveryContext: WorshipRecoveryContext?,

        currentZone: ZoneId?

    ): WorshipStreakRefreshResult {

        // Hitung Api Biru berdasarkan riwayat check-in
        // dan periode Udzur yang tersimpan.
        val blue = captureRefresh {

            blueStreakUseCase.recalculate(

                profileId = profileId
            )
        }

        // Konteks manual tetap diprioritaskan.
        // Jika tidak diberikan, gunakan provider berdasarkan zona aktual.
        val orange = when (
            val attempt = captureRefresh {

                val resolvedContext =
                    recoveryContext ?: currentZone?.let { zone ->

                        recoveryContextProvider.create(
                            profileId = profileId,
                            currentZone = zone
                        )
                    }

                resolvedContext?.let { context ->

                    val windowResolver = context.resolveDayWindow

                    if (windowResolver != null) {

                        orangeStreakUseCase.recoverWithDayWindow(
                            profileId = profileId,
                            firstTrackedDate = context.firstTrackedDate,
                            currentZone = context.currentZone,
                            maxDaysPerRun = context.maxDaysPerRun,
                            resolveDayWindow = windowResolver
                        )

                    } else {

                        orangeStreakUseCase.recover(
                            profileId = profileId,
                            firstTrackedDate = context.firstTrackedDate,
                            currentZone = context.currentZone,
                            maxDaysPerRun = context.maxDaysPerRun,
                            resolveLocationKey = context.resolveLocationKey
                        )
                    }
                }
            }
        ) {
            is WorshipRefreshAttempt.Completed -> {

                val result = attempt.result

                if (result == null) {
                    WorshipRefreshAttempt.NotRequested
                } else {
                    WorshipRefreshAttempt.Completed(result)
                }
            }

            is WorshipRefreshAttempt.Failed -> attempt

            WorshipRefreshAttempt.NotRequested ->
                WorshipRefreshAttempt.NotRequested
        }

        return WorshipStreakRefreshResult(

            orange = orange,

            blue = blue
        )
    }

    // ==================================================
    // ERROR HANDLING
    // ==================================================

    private suspend fun <T> captureRefresh(

        action: suspend () -> T

    ): WorshipRefreshAttempt<T> {

        return try {

            WorshipRefreshAttempt.Completed(
                result = action()
            )

        } catch (exception: CancellationException) {

            // Cancellation coroutine tidak boleh ditelan.
            throw exception

        } catch (exception: Exception) {

            WorshipRefreshAttempt.Failed(
                cause = exception
            )
        }
    }
}