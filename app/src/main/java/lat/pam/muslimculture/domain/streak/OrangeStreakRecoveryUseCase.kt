package lat.pam.muslimculture.domain.streak

import lat.pam.muslimculture.data.local.database.MuslimCultureDatabase
import lat.pam.muslimculture.data.repository.StreakRepository
import java.time.Clock
import java.time.LocalDate
import java.time.ZoneId

data class OrangeStreakDayContext(
    val locationKey: String,
    val freezeDay: Boolean
) {
    init {
        require(locationKey.isNotBlank())
    }
}

enum class OrangeStreakRecoveryStatus {
    UP_TO_DATE,
    WAITING_FOR_DAY_END,
    MISSING_DAY_CONTEXT,
    MISSING_OR_INVALID_SCHEDULE,
    PREVIOUS_DAY_PENDING,
    BATCH_LIMIT_REACHED,
    UDZUR_ACTIVE,
    UNKNOWN_UDZUR_HISTORY
}

data class OrangeStreakRecoveryResult(
    val state: OrangeStreakState,
    val finalizedDays: Int,
    val nextPendingDate: LocalDate?,
    val status: OrangeStreakRecoveryStatus
)

class OrangeStreakRecoveryUseCase(
    database: MuslimCultureDatabase,
    private val clock: Clock = Clock.systemUTC()
) {

    private val streakRepository =
        StreakRepository(database)

    private val orangeStreakUseCase =
        OrangeStreakUseCase(database, clock)

    suspend fun recover(
        profileId: String,
        firstTrackedDate: LocalDate,
        currentZone: ZoneId,
        maxDaysPerRun: Int = 31,
        resolveDayContext:
        suspend (LocalDate) -> OrangeStreakDayContext?
    ): OrangeStreakRecoveryResult {

        require(profileId.isNotBlank())
        require(maxDaysPerRun > 0)

        // Mengambil state streak terakhir dari Room.
        val storedState = streakRepository.getState(
            profileId
        )

        var state = OrangeStreakState(
            count = storedState.dailyOrangeStreak,

            lastFinalizedDate =
                storedState.lastFinalizedPrayerDate
                    ?.let { LocalDate.parse(it) }
        )

        // Mulai dari tanggal yang belum difinalisasi.
        var nextDate =
            state.lastFinalizedDate?.plusDays(1)
                ?: firstTrackedDate

        // Hari ini belum boleh difinalisasi.
        val today = LocalDate.now(
            clock.withZone(currentZone)
        )

        val lastCandidateDate = today.minusDays(1)

        var finalizedDays = 0
        var attemptedDays = 0

        fun finish(
            status: OrangeStreakRecoveryStatus,
            pendingDate: LocalDate? = null
        ): OrangeStreakRecoveryResult {

            return OrangeStreakRecoveryResult(
                state = state,
                finalizedDays = finalizedDays,
                nextPendingDate = pendingDate,
                status = status
            )
        }

        // Evaluasi setiap tanggal secara berurutan.
        while (
            !nextDate.isAfter(lastCandidateDate) &&
            attemptedDays < maxDaysPerRun
        ) {

            attemptedDays++

            // Mengambil konteks lokasi dan freeze
            // yang berlaku pada tanggal ibadah tersebut.
            val dayContext = resolveDayContext(nextDate)
                ?: return finish(
                    status =
                        OrangeStreakRecoveryStatus.MISSING_DAY_CONTEXT,

                    pendingDate = nextDate
                )

            val evaluation =
                orangeStreakUseCase.evaluateDay(
                    profileId = profileId,
                    prayerDate = nextDate,
                    locationKey = dayContext.locationKey,
                    freezeDay = dayContext.freezeDay
                )

            state = evaluation.state

            when (evaluation.status) {

                OrangeStreakStatus.COMPLETED,
                OrangeStreakStatus.MISSED,
                OrangeStreakStatus.FROZEN -> {

                    finalizedDays++
                    nextDate = nextDate.plusDays(1)
                }

                OrangeStreakStatus.ALREADY_FINALIZED -> {

                    // Tanggal telah diproses sebelumnya.
                    nextDate =
                        state.lastFinalizedDate?.plusDays(1)
                            ?: nextDate.plusDays(1)
                }

                OrangeStreakStatus.WAITING_FOR_DAY_END -> {

                    return finish(
                        status =
                            OrangeStreakRecoveryStatus.WAITING_FOR_DAY_END,

                        pendingDate = nextDate
                    )
                }

                OrangeStreakStatus.INVALID_DAY_WINDOW -> {

                    return finish(
                        status =
                            OrangeStreakRecoveryStatus.MISSING_OR_INVALID_SCHEDULE,

                        pendingDate = nextDate
                    )
                }

                OrangeStreakStatus.PREVIOUS_DAY_PENDING -> {

                    return finish(
                        status =
                            OrangeStreakRecoveryStatus.PREVIOUS_DAY_PENDING,

                        pendingDate = nextDate
                    )
                }
            }
        }

        // Membatasi jumlah tanggal dalam satu eksekusi.
        return if (
            !nextDate.isAfter(lastCandidateDate)
        ) {

            finish(
                status =
                    OrangeStreakRecoveryStatus.BATCH_LIMIT_REACHED,

                pendingDate = nextDate
            )

        } else {

            finish(
                status =
                    OrangeStreakRecoveryStatus.UP_TO_DATE
            )
        }
    }
}