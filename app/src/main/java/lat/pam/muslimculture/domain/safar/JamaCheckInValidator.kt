
package lat.pam.muslimculture.domain.safar

object JamaCheckInValidator {

    fun validate(
        jamaType: JamaType,
        currentTimeMillis: Long,
        firstPrayerStartMillis: Long,
        secondPrayerStartMillis: Long,
        followingPrayerStartMillis: Long
    ): JamaCheckInValidationResult {

        if (currentTimeMillis <= 0L) {
            return JamaCheckInValidationResult.INVALID_INPUT
        }

        if (
            firstPrayerStartMillis <= 0L ||
            firstPrayerStartMillis >= secondPrayerStartMillis ||
            secondPrayerStartMillis >= followingPrayerStartMillis
        ) {
            return JamaCheckInValidationResult.INVALID_SCHEDULE
        }

        val windowStartMillis = when (jamaType) {
            JamaType.TAQDIM -> firstPrayerStartMillis
            JamaType.TAKHIR -> secondPrayerStartMillis
        }

        val windowEndMillis = when (jamaType) {
            JamaType.TAQDIM -> secondPrayerStartMillis
            JamaType.TAKHIR -> followingPrayerStartMillis
        }

        return when {
            currentTimeMillis < windowStartMillis ->
                JamaCheckInValidationResult.TOO_EARLY

            currentTimeMillis >= windowEndMillis ->
                JamaCheckInValidationResult.TOO_LATE

            else ->
                JamaCheckInValidationResult.VALID
        }
    }

    fun detectJamaType(
        currentTimeMillis: Long,
        firstPrayerStartMillis: Long,
        secondPrayerStartMillis: Long,
        followingPrayerStartMillis: Long
    ): JamaTypeDetectionResult {

        val taqdimValidation = validate(
            jamaType = JamaType.TAQDIM,
            currentTimeMillis = currentTimeMillis,
            firstPrayerStartMillis = firstPrayerStartMillis,
            secondPrayerStartMillis = secondPrayerStartMillis,
            followingPrayerStartMillis = followingPrayerStartMillis
        )

        if (
            taqdimValidation ==
            JamaCheckInValidationResult.VALID
        ) {
            return JamaTypeDetectionResult(
                status = JamaCheckInValidationResult.VALID,
                jamaType = JamaType.TAQDIM
            )
        }

        if (
            taqdimValidation !=
            JamaCheckInValidationResult.TOO_LATE
        ) {
            return JamaTypeDetectionResult(
                status = taqdimValidation
            )
        }

        val takhirValidation = validate(
            jamaType = JamaType.TAKHIR,
            currentTimeMillis = currentTimeMillis,
            firstPrayerStartMillis = firstPrayerStartMillis,
            secondPrayerStartMillis = secondPrayerStartMillis,
            followingPrayerStartMillis = followingPrayerStartMillis
        )

        return JamaTypeDetectionResult(
            status = takhirValidation,
            jamaType = if (
                takhirValidation ==
                JamaCheckInValidationResult.VALID
            ) {
                JamaType.TAKHIR
            } else {
                null
            }
        )
    }
}
