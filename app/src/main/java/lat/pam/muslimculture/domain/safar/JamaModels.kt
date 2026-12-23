
package lat.pam.muslimculture.domain.safar

import lat.pam.muslimculture.data.model.PrayerType
import java.time.LocalDate

enum class JamaType {
    TAQDIM,
    TAKHIR
}

enum class JamaPair(
    val firstPrayer: PrayerType,
    val secondPrayer: PrayerType,
    val followingPrayer: PrayerType,
    val followingPrayerDayOffset: Long
) {

    DZUHUR_ASHAR(
        firstPrayer = PrayerType.DZUHUR,
        secondPrayer = PrayerType.ASHAR,
        followingPrayer = PrayerType.MAGHRIB,
        followingPrayerDayOffset = 0L
    ),

    MAGHRIB_ISYA(
        firstPrayer = PrayerType.MAGHRIB,
        secondPrayer = PrayerType.ISYA,
        followingPrayer = PrayerType.SUBUH,
        followingPrayerDayOffset = 1L
    );

    fun followingPrayerDate(
        prayerDate: LocalDate
    ): LocalDate {
        return prayerDate.plusDays(
            followingPrayerDayOffset
        )
    }

    companion object {

        fun fromPrayerTypes(
            firstPrayer: PrayerType,
            secondPrayer: PrayerType
        ): JamaPair? {

            return entries.firstOrNull { pair ->

                pair.firstPrayer == firstPrayer &&
                        pair.secondPrayer == secondPrayer
            }
        }
    }
}

enum class JamaCheckInValidationResult {
    VALID,
    TOO_EARLY,
    TOO_LATE,
    INVALID_SCHEDULE,
    INVALID_INPUT
}

data class JamaTypeDetectionResult(
    val status: JamaCheckInValidationResult,
    val jamaType: JamaType? = null
) {
    init {
        require(
            (status == JamaCheckInValidationResult.VALID) ==
                    (jamaType != null)
        )
    }
}
