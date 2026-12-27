package lat.pam.muslimculture.domain.prayer

import lat.pam.muslimculture.data.model.PrayerType
import lat.pam.muslimculture.data.model.UserLocation
import java.time.Instant
import java.time.LocalDate
import java.time.LocalTime
import java.time.ZoneId
import kotlin.math.abs

/** Enter actual official times and the matching reference coordinates/zone. */
data class KemenagReferenceSample(
    val location: UserLocation,
    val date: LocalDate,
    val expected: Map<PrayerType, LocalTime>,
    val source: String
) {
    init {
        require(source.isNotBlank()) { "Sumber resmi wajib diisi." }
        require(expected.keys == PrayerType.entries.toSet()) {
            "Sampel wajib berisi lima waktu shalat."
        }
        require(PrayerType.entries.map { expected.getValue(it) }
            .zipWithNext().all { (a, b) -> a < b }) {
            "Waktu referensi harus berurutan."
        }
        require(expected.values.all { it.second == 0 && it.nano == 0 }) {
            "Masukkan waktu referensi dengan presisi menit (HH:mm)."
        }
    }
}

data class PrayerComparison(
    val reference: KemenagReferenceSample,
    val type: PrayerType,
    val expectedLocalTime: LocalTime,
    val calculatedLocalTime: LocalTime,
    /** Negative means the calculation is earlier than the reference. */
    val deltaSeconds: Long,
    val withinTolerance: Boolean
) {
    val deltaMinutes: Double get() = deltaSeconds / 60.0
}

data class PrayerValidationReport(
    val config: PrayerCalculationConfig,
    val toleranceMinutes: Int,
    val comparisons: List<PrayerComparison>
) {
    val allPass: Boolean get() =
        comparisons.isNotEmpty() && comparisons.all { it.withinTolerance }
    val maxAbsoluteDeltaSeconds: Long get() =
        comparisons.maxOfOrNull { abs(it.deltaSeconds) } ?: 0L
}

object PrayerReferenceValidator {
    /**
     * Tolerance and samples are explicit inputs agreed by the team.
     * Empty references or invalid parameters fail; they never generate PASS.
     */
    fun compare(
        samples: List<KemenagReferenceSample>,
        toleranceMinutes: Int,
        config: PrayerCalculationConfig
    ): PrayerValidationReport {
        require(samples.isNotEmpty()) { "Masukkan sampel resmi yang disepakati." }
        require(toleranceMinutes in 0..30) { "Toleransi harus 0-30 menit." }

        val rows = samples.flatMap { sample ->
            val zone = ZoneId.of(sample.location.zoneId)
            val day = PrayerTimeCalculator.calculateDay(sample.location, sample.date, config)
            day.prayers.map { prayer ->
                val referenceTime = sample.expected.getValue(prayer.type)
                val expectedMillis = sample.date.atTime(referenceTime)
                    .atZone(zone).toInstant().toEpochMilli()
                val delta = (prayer.timeMillis - expectedMillis) / 1000L
                PrayerComparison(
                    reference = sample,
                    type = prayer.type,
                    expectedLocalTime = referenceTime,
                    calculatedLocalTime = Instant.ofEpochMilli(prayer.timeMillis)
                        .atZone(zone).toLocalTime(),
                    deltaSeconds = delta,
                    withinTolerance = abs(delta) <= toleranceMinutes.toLong() * 60L
                )
            }
        }
        return PrayerValidationReport(config, toleranceMinutes, rows)
    }
}
