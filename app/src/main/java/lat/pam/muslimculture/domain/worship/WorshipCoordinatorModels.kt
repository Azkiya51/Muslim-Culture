package lat.pam.muslimculture.domain.worship

import lat.pam.muslimculture.domain.streak.BlueStreakResult
import lat.pam.muslimculture.domain.streak.OrangeStreakDayWindow
import lat.pam.muslimculture.domain.streak.OrangeStreakRecoveryResult
import java.time.LocalDate
import java.time.ZoneId

// Konteks yang dibutuhkan untuk recovery Api Oranye.
data class WorshipRecoveryContext(

    val firstTrackedDate: LocalDate,

    val currentZone: ZoneId,

    val resolveLocationKey:
    suspend (LocalDate) -> String?,

    val maxDaysPerRun: Int = 31,

    val resolveDayWindow:
        (suspend (LocalDate) -> OrangeStreakDayWindow?)? = null

) {

    init {
        require(maxDaysPerRun > 0)
    }
}

// Hasil percobaan kalkulasi ulang streak.
sealed interface WorshipRefreshAttempt<out T> {

    data class Completed<T>(
        val result: T
    ) : WorshipRefreshAttempt<T>

    data class Failed(
        val cause: Exception
    ) : WorshipRefreshAttempt<Nothing>

    data object NotRequested :
        WorshipRefreshAttempt<Nothing>
}

// Hasil kalkulasi kedua jenis streak.
data class WorshipStreakRefreshResult(

    val orange:
    WorshipRefreshAttempt<OrangeStreakRecoveryResult>,

    val blue:
    WorshipRefreshAttempt<BlueStreakResult>

) {

    val hasFailure: Boolean
        get() =
            orange is WorshipRefreshAttempt.Failed ||
                    blue is WorshipRefreshAttempt.Failed

    val hasSkippedRefresh: Boolean
        get() =
            orange == WorshipRefreshAttempt.NotRequested ||
                    blue == WorshipRefreshAttempt.NotRequested
}

// Hasil operasi ibadah beserta pembaruan streak.
data class WorshipActionResult<T>(

    val result: T,

    val streakRefresh:
    WorshipStreakRefreshResult? = null

)