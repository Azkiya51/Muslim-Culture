package lat.pam.muslimculture.domain.prayer

import com.batoulapps.adhan.HighLatitudeRule
import com.batoulapps.adhan.Madhab

/**
 * Minute adjustments applied by Adhan to the astronomical calculation.
 * The defaults are a candidate for calibration, not certified Kemenag values.
 */
data class PrayerOffsets(
    val subuh: Int = 2,
    val terbit: Int = -2,
    val dzuhur: Int = 2,
    val ashar: Int = 2,
    val maghrib: Int = 2,
    val isya: Int = 2
) {
    init {
        require(listOf(subuh, terbit, dzuhur, ashar, maghrib, isya).all {
            it in -30..30
        }) { "Offset harus antara -30 dan 30 menit." }
    }
}

data class PrayerCalculationConfig(
    val methodId: String = "KEMENAG_CANDIDATE_V1",
    val subuhAngle: Double = 20.0,
    val isyaAngle: Double = 18.0,
    val madhab: Madhab = Madhab.SHAFI,
    val highLatitudeRule: HighLatitudeRule = HighLatitudeRule.MIDDLE_OF_THE_NIGHT,
    val offsets: PrayerOffsets = PrayerOffsets()
) {
    init {
        require(methodId.isNotBlank()) { "ID metode wajib diisi." }
        require(subuhAngle in 1.0..30.0 && isyaAngle in 1.0..30.0) {
            "Sudut Subuh dan Isya harus antara 1 dan 30 derajat."
        }
    }

    companion object {
        val DEFAULT = PrayerCalculationConfig()
    }
}
