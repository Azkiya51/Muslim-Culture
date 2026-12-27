package lat.pam.muslimculture.domain.streak

import androidx.room.withTransaction
import lat.pam.muslimculture.data.local.database.MuslimCultureDatabase
import lat.pam.muslimculture.data.repository.PrayerRepository
import lat.pam.muslimculture.data.repository.StreakRepository
import lat.pam.muslimculture.domain.udzur.UdzurHistory
import java.time.Clock
import java.time.LocalDate
import java.time.ZoneOffset

/**
 * Menangani hari ibadah yang kehilangan jadwal historis.
 *
 * Tidak membuat jadwal atau lokasi historis palsu.
 * Finalisasi fallback hanya dilakukan untuk profil lokal
 * ketika tidak ada check-in dan hari pasti telah berakhir.
 */
class MissingHistoricalScheduleUseCase(
    private val database: MuslimCultureDatabase,
    private val clock: Clock = Clock.systemUTC()
) {

    private val prayerRepository =
        PrayerRepository(database)

    private val streakRepository =
        StreakRepository(database)

    private val scheduleDao =
        database.prayerScheduleDao()

    private val windowResolver =
        OrangeStreakDayWindowResolver(database)

    suspend fun evaluateLocalMissedDay(
        profileId: String,
        prayerDate: LocalDate,
        history: UdzurHistory
    ): OrangeStreakEvaluation? {

        require(profileId.isNotBlank())

        // Akun cloud dapat memiliki riwayat dari device lain.
        // Jangan menganggap data lokal sudah lengkap.
        if (!profileId.startsWith("local-")) {
            return null
        }

        if (history.isActive || history.hasUnknownHistory) {
            return null
        }

        // Gunakan batas konservatif seluruh zona waktu.
        // Ini bukan jadwal shalat aktual.
        val earliestPossibleStart = prayerDate
            .atStartOfDay()
            .toInstant(ZoneOffset.MAX)
            .toEpochMilli()

        val latestPossibleEnd = prayerDate
            .plusDays(2)
            .atStartOfDay()
            .toInstant(ZoneOffset.MIN)
            .toEpochMilli()

        // Jangan finalisasi hari yang mungkin masih berjalan.
        if (clock.millis() < latestPossibleEnd) {
            return null
        }

        // Bila ada kemungkinan periode Udzur bersinggungan
        // dengan hari tersebut, recovery harus ditunda.
        val possiblyFrozen = history.periods.any { period ->

            period.overlaps(
                windowStartMillis = earliestPossibleStart,
                windowEndMillis = latestPossibleEnd
            )
        }

        if (possiblyFrozen) {
            return null
        }

        return database.withTransaction {

            val stored = streakRepository.getState(
                profileId
            )

            val lastFinalizedDate =
                stored.lastFinalizedPrayerDate?.let {

                    runCatching {
                        LocalDate.parse(it)
                    }.getOrNull()

                } ?: return@withTransaction null

            val previousState = OrangeStreakState(
                count = stored.dailyOrangeStreak,
                lastFinalizedDate = lastFinalizedDate
            )

            // Idempotensi.
            if (!prayerDate.isAfter(lastFinalizedDate)) {

                return@withTransaction OrangeStreakEvaluation(
                    state = previousState,
                    status = OrangeStreakStatus.ALREADY_FINALIZED
                )
            }

            // Jangan melewati tanggal yang belum diproses.
            if (prayerDate != lastFinalizedDate.plusDays(1)) {
                return@withTransaction null
            }

            val nextDate = prayerDate.plusDays(1)

            val currentSchedules =
                scheduleDao.getByProfileAndDate(
                    profileId,
                    prayerDate.toString()
                )

            val nextSchedules =
                scheduleDao.getByProfileAndDate(
                    profileId,
                    nextDate.toString()
                )

            // Fallback hanya untuk jadwal yang benar-benar hilang.
            // Jadwal yang tersedia tetapi tidak konsisten bukan
            // alasan untuk langsung mereset streak.
            if (
                currentSchedules.isNotEmpty() &&
                nextSchedules.isNotEmpty()
            ) {
                return@withTransaction null
            }

            if (
                currentSchedules.isNotEmpty() &&
                !windowResolver.hasValidDay(profileId, prayerDate)
            ) {
                return@withTransaction null
            }

            if (
                nextSchedules.isNotEmpty() &&
                !windowResolver.hasValidDay(profileId, nextDate)
            ) {
                return@withTransaction null
            }

            val checkIns = prayerRepository.getCheckIns(
                profileId = profileId,
                prayerDate = prayerDate.toString()
            )

            // Apabila terdapat riwayat check-in, jangan
            // mengambil keputusan tanpa jadwal aktual.
            if (checkIns.isNotEmpty()) {
                return@withTransaction null
            }

            // Hari benar-benar tidak memiliki check-in lokal.
            // Reset hanya Api Oranye dan maju satu tanggal.
            val saved = streakRepository.updateState(profileId) {

                it.copy(
                    dailyOrangeStreak = 0,
                    lastFinalizedPrayerDate =
                        prayerDate.toString()
                )
            }

            OrangeStreakEvaluation(
                state = OrangeStreakState(
                    count = saved.dailyOrangeStreak,
                    lastFinalizedDate = prayerDate
                ),
                status = OrangeStreakStatus.MISSED
            )
        }
    }
}