package lat.pam.muslimculture.domain.checkin

enum class CheckInValidationResult {
    VALID,
    TOO_EARLY,
    TOO_LATE,
    INVALID_SCHEDULE
}

object PrayerCheckInValidator {

    fun validate(
        currentTimeMillis: Long,
        prayerStartMillis: Long,
        nextPrayerStartMillis: Long
    ): CheckInValidationResult {

        if (
            prayerStartMillis <= 0L ||
            nextPrayerStartMillis <= prayerStartMillis
        ) {
            return CheckInValidationResult.INVALID_SCHEDULE
        }

        return when {
            currentTimeMillis < prayerStartMillis ->
                CheckInValidationResult.TOO_EARLY

            currentTimeMillis >= nextPrayerStartMillis ->
                CheckInValidationResult.TOO_LATE

            else ->
                CheckInValidationResult.VALID
        }
    }
}