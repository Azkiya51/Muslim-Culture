package lat.pam.muslimculture.domain.streak

import lat.pam.muslimculture.data.model.PrayerType
import java.time.LocalDate

data class OrangeStreakState(
    val count: Int = 0,
    val lastFinalizedDate: LocalDate? = null
) {
    init {
        require(count >= 0)
    }
}

enum class OrangeStreakStatus {
    WAITING_FOR_DAY_END,
    ALREADY_FINALIZED,
    PREVIOUS_DAY_PENDING,
    INVALID_DAY_WINDOW,
    COMPLETED,
    MISSED,
    FROZEN
}

data class OrangeStreakEvaluation(
    val state: OrangeStreakState,
    val status: OrangeStreakStatus
)

object OrangeStreakCalculator {

    private val requiredPrayers = PrayerType.entries.toSet()

    fun evaluateDay(
        previousState: OrangeStreakState,
        prayerDate: LocalDate,
        checkedPrayerTypes: Collection<PrayerType>,
        nextSubuhMillis: Long?,
        currentTimeMillis: Long,
        freezeDay: Boolean = false
    ): OrangeStreakEvaluation {

        val lastFinalizedDate =
            previousState.lastFinalizedDate

        // Mencegah evaluasi tanggal yang sama
        // atau tanggal yang sudah lewat.
        if (
            lastFinalizedDate != null &&
            !prayerDate.isAfter(lastFinalizedDate)
        ) {
            return OrangeStreakEvaluation(
                state = previousState,
                status = OrangeStreakStatus.ALREADY_FINALIZED
            )
        }

        // Memastikan hari ibadah dievaluasi secara berurutan.
        if (
            lastFinalizedDate != null &&
            prayerDate != lastFinalizedDate.plusDays(1)
        ) {
            return OrangeStreakEvaluation(
                state = previousState,
                status = OrangeStreakStatus.PREVIOUS_DAY_PENDING
            )
        }

        // Jangan mengubah streak jika jadwal Subuh
        // berikutnya belum tersedia atau tidak valid.
        if (
            nextSubuhMillis == null ||
            nextSubuhMillis <= 0L ||
            currentTimeMillis <= 0L
        ) {
            return OrangeStreakEvaluation(
                state = previousState,
                status = OrangeStreakStatus.INVALID_DAY_WINDOW
            )
        }

        // Hari ibadah masih berjalan.
        // Isya masih dapat dicatat sebelum Subuh berikutnya.
        if (currentTimeMillis < nextSubuhMillis) {
            return OrangeStreakEvaluation(
                state = previousState,
                status = OrangeStreakStatus.WAITING_FOR_DAY_END
            )
        }

        // Mempertahankan streak pada hari yang dibekukan.
        if (freezeDay) {
            return OrangeStreakEvaluation(
                state = previousState.copy(
                    lastFinalizedDate = prayerDate
                ),
                status = OrangeStreakStatus.FROZEN
            )
        }

        // Menghilangkan jenis shalat yang duplikat.
        val uniquePrayers = checkedPrayerTypes.toSet()

        // Memeriksa apakah lima shalat telah dilaksanakan.
        val isDayComplete = uniquePrayers.containsAll(
            requiredPrayers
        )

        return if (isDayComplete) {

            OrangeStreakEvaluation(
                state = previousState.copy(
                    count = previousState.count + 1,
                    lastFinalizedDate = prayerDate
                ),
                status = OrangeStreakStatus.COMPLETED
            )

        } else {

            OrangeStreakEvaluation(
                state = previousState.copy(
                    count = 0,
                    lastFinalizedDate = prayerDate
                ),
                status = OrangeStreakStatus.MISSED
            )
        }
    }
}