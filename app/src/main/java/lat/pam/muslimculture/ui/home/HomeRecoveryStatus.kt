package lat.pam.muslimculture.ui.home

import lat.pam.muslimculture.domain.streak.OrangeStreakRecoveryStatus
import lat.pam.muslimculture.domain.worship.WorshipRefreshAttempt
import lat.pam.muslimculture.domain.worship.WorshipStreakRefreshResult

internal fun WorshipStreakRefreshResult.recoveryMessage(): String? {
    if (hasFailure) {
        return "Pembaruan streak gagal. Silakan coba lagi."
    }

    return when (val attempt = orange) {
        is WorshipRefreshAttempt.Completed -> {
            when (attempt.result.status) {
                OrangeStreakRecoveryStatus.UP_TO_DATE,
                OrangeStreakRecoveryStatus.WAITING_FOR_DAY_END,
                OrangeStreakRecoveryStatus.UDZUR_ACTIVE -> null

                OrangeStreakRecoveryStatus.MISSING_DAY_CONTEXT,
                OrangeStreakRecoveryStatus.MISSING_OR_INVALID_SCHEDULE ->
                    "Pembaruan Api Oranye menunggu jadwal historis yang lengkap."

                OrangeStreakRecoveryStatus.PREVIOUS_DAY_PENDING ->
                    "Pembaruan Api Oranye sebelumnya belum selesai."

                OrangeStreakRecoveryStatus.BATCH_LIMIT_REACHED ->
                    "Pembaruan riwayat belum selesai. Silakan lanjutkan."

                OrangeStreakRecoveryStatus.UNKNOWN_UDZUR_HISTORY ->
                    "Riwayat Udzur belum lengkap. Streak tetap dilindungi."
            }
        }

        is WorshipRefreshAttempt.Failed ->
            "Pembaruan Api Oranye gagal."

        WorshipRefreshAttempt.NotRequested -> null
    }
}