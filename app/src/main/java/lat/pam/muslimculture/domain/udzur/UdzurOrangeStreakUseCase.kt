
package lat.pam.muslimculture.domain.udzur

import lat.pam.muslimculture.data.local.database.MuslimCultureDatabase
import lat.pam.muslimculture.data.local.entity.PrayerScheduleEntity
import lat.pam.muslimculture.data.local.preferences.PreferencesRepository
import lat.pam.muslimculture.data.model.PrayerType
import lat.pam.muslimculture.data.repository.PrayerRepository
import lat.pam.muslimculture.data.repository.StreakRepository
import lat.pam.muslimculture.domain.streak.OrangeStreakDayContext
import lat.pam.muslimculture.domain.streak.MissingHistoricalScheduleUseCase
import lat.pam.muslimculture.domain.streak.OrangeStreakDayWindow
import lat.pam.muslimculture.domain.streak.OrangeStreakRecoveryResult
import lat.pam.muslimculture.domain.streak.OrangeStreakRecoveryStatus
import lat.pam.muslimculture.domain.streak.OrangeStreakRecoveryUseCase
import lat.pam.muslimculture.domain.streak.OrangeStreakState
import java.time.Clock
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneId

class UdzurOrangeStreakUseCase(
    database: MuslimCultureDatabase,
    private val preferencesRepository: PreferencesRepository,
    clock: Clock = Clock.systemUTC()
) {

    private val prayerRepository =
        PrayerRepository(database)

    private val streakRepository =
        StreakRepository(database)

    private val recoveryUseCase =
        OrangeStreakRecoveryUseCase(database, clock)

    private val missingScheduleUseCase =
        MissingHistoricalScheduleUseCase(database, clock)

    // ==================================================
    // RECOVERY DENGAN KONTEKS LAMA
    // ==================================================

    suspend fun recover(
        profileId: String,
        firstTrackedDate: LocalDate,
        currentZone: ZoneId,
        maxDaysPerRun: Int = 31,
        resolveLocationKey: suspend (LocalDate) -> String?
    ): OrangeStreakRecoveryResult {

        // Pertahankan kompatibilitas pemanggilan lama.
        return recoverInternal(
            profileId = profileId,
            firstTrackedDate = firstTrackedDate,
            currentZone = currentZone,
            maxDaysPerRun = maxDaysPerRun
        ) { prayerDate, history ->

            resolveDayContext(
                profileId = profileId,
                prayerDate = prayerDate,
                locationKey = resolveLocationKey(prayerDate),
                history = history
            )
        }
    }

    // ==================================================
    // CROSS-LOCATION RECOVERY
    // ==================================================

    suspend fun recoverWithDayWindow(
        profileId: String,
        firstTrackedDate: LocalDate,
        currentZone: ZoneId,
        maxDaysPerRun: Int = 31,
        resolveDayWindow:
        suspend (LocalDate) -> OrangeStreakDayWindow?
    ): OrangeStreakRecoveryResult {

        return recoverInternal(
            profileId = profileId,
            firstTrackedDate = firstTrackedDate,
            currentZone = currentZone,
            maxDaysPerRun = maxDaysPerRun,
            allowMissingDayFallback = true
        ) { prayerDate, history ->

            val window = resolveDayWindow(prayerDate)

            if (window == null) {

                // Tunda recovery jika batas hari
                // ibadah tidak dapat divalidasi.
                null

            } else {

                // Gunakan timestamp aktual meskipun
                // lokasi dan zona waktu berbeda.
                val freezeDay =
                    UdzurFreezePolicy.isOrangeDayFrozen(
                        periods = history.periods,

                        dayStartMillis =
                            window.dayStartMillis,

                        nextSubuhMillis =
                            window.nextSubuhMillis
                    )

                OrangeStreakDayContext(
                    locationKey = window.currentLocationKey,
                    freezeDay = freezeDay,
                    dayWindow = window
                )
            }
        }
    }

    // ==================================================
    // INTERNAL RECOVERY
    // ==================================================

    private suspend fun recoverInternal(
        profileId: String,
        firstTrackedDate: LocalDate,
        currentZone: ZoneId,
        maxDaysPerRun: Int,
        allowMissingDayFallback: Boolean = false,
        resolveContext:
        suspend (LocalDate, UdzurHistory) ->
        OrangeStreakDayContext?
    ): OrangeStreakRecoveryResult {

        require(profileId.isNotBlank())
        require(maxDaysPerRun > 0)

        val history =
            preferencesRepository.getUdzurHistory(
                profileId
            )

        // Selama Udzur aktif, counter tidak diubah.
        if (history.isActive) {

            return deferredResult(
                profileId = profileId,
                firstTrackedDate = firstTrackedDate,
                status = OrangeStreakRecoveryStatus
                    .UDZUR_ACTIVE
            )
        }

        // Jangan melakukan reset apabila riwayat
        // Udzur tidak diketahui secara lengkap.
        if (history.hasUnknownHistory) {

            return deferredResult(
                profileId = profileId,
                firstTrackedDate = firstTrackedDate,
                status = OrangeStreakRecoveryStatus
                    .UNKNOWN_UDZUR_HISTORY
            )
        }

        // Evaluasi tanggal secara berurutan.
        return recoveryUseCase.recoverWithMissingDayFallback(
            profileId = profileId,
            firstTrackedDate = firstTrackedDate,
            currentZone = currentZone,
            maxDaysPerRun = maxDaysPerRun,

            resolveDayContext = { prayerDate ->

                resolveContext(prayerDate, history)
            },

            evaluateMissingDay = { prayerDate ->

                if (allowMissingDayFallback) {

                    missingScheduleUseCase.evaluateLocalMissedDay(
                        profileId = profileId,
                        prayerDate = prayerDate,
                        history = history
                    )

                } else {

                    null
                }
            }
        )
    }

    // ==================================================
    // RESOLVE DAY CONTEXT
    // ==================================================

    private suspend fun resolveDayContext(
        profileId: String,
        prayerDate: LocalDate,
        locationKey: String?,
        history: UdzurHistory
    ): OrangeStreakDayContext? {

        if (locationKey.isNullOrBlank()) {
            return null
        }

        // Mengambil waktu awal hari ibadah.
        val currentSubuh = findSubuh(
            profileId = profileId,
            date = prayerDate,
            locationKey = locationKey
        ) ?: return null

        // Mengambil waktu akhir hari ibadah.
        val nextSubuh = findSubuh(
            profileId = profileId,
            date = prayerDate.plusDays(1),
            locationKey = locationKey
        ) ?: return null

        if (
            currentSubuh.zoneId != nextSubuh.zoneId ||
            nextSubuh.scheduledAtMillis <=
            currentSubuh.scheduledAtMillis
        ) {
            return null
        }

        // Menentukan apakah tanggal ibadah
        // bersinggungan dengan periode Udzur.
        val freezeDay =
            UdzurFreezePolicy.isOrangeDayFrozen(
                periods = history.periods,

                dayStartMillis =
                    currentSubuh.scheduledAtMillis,

                nextSubuhMillis =
                    nextSubuh.scheduledAtMillis
            )

        return OrangeStreakDayContext(
            locationKey = locationKey,
            freezeDay = freezeDay
        )
    }

    // ==================================================
    // FIND SUBUH
    // ==================================================

    private suspend fun findSubuh(
        profileId: String,
        date: LocalDate,
        locationKey: String
    ): PrayerScheduleEntity? {

        val schedules =
            prayerRepository.getSchedules(
                profileId = profileId,
                prayerDate = date.toString(),
                locationKey = locationKey
            )

        val subuh = schedules.firstOrNull {

            it.prayerType == PrayerType.SUBUH.name

        } ?: return null

        if (subuh.scheduledAtMillis <= 0L) {
            return null
        }

        val validDate = runCatching {

            Instant
                .ofEpochMilli(subuh.scheduledAtMillis)
                .atZone(ZoneId.of(subuh.zoneId))
                .toLocalDate() == date

        }.getOrDefault(false)

        return subuh.takeIf {
            validDate
        }
    }

    // ==================================================
    // DEFERRED RECOVERY RESULT
    // ==================================================

    private suspend fun deferredResult(
        profileId: String,
        firstTrackedDate: LocalDate,
        status: OrangeStreakRecoveryStatus
    ): OrangeStreakRecoveryResult {

        val saved =
            streakRepository.getState(profileId)

        val lastFinalizedDate =
            saved.lastFinalizedPrayerDate
                ?.let { LocalDate.parse(it) }

        return OrangeStreakRecoveryResult(
            state = OrangeStreakState(
                count = saved.dailyOrangeStreak,
                lastFinalizedDate = lastFinalizedDate
            ),

            finalizedDays = 0,

            nextPendingDate =
                lastFinalizedDate?.plusDays(1)
                    ?: firstTrackedDate,

            status = status
        )
    }
}
