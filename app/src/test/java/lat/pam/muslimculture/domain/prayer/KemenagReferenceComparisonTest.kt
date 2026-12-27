package lat.pam.muslimculture.domain.prayer

import lat.pam.muslimculture.data.model.PrayerType
import lat.pam.muslimculture.data.model.UserLocation
import org.junit.Assert.*
import org.junit.Test
import java.time.LocalDate
import java.time.LocalTime

class KemenagReferenceComparisonTest {
    // Historical Jakarta markaz from Almanak Hisab Rukyat; the modern
    // DKI PDF does not specify its exact point or elevation.
    private val jakarta = UserLocation(-6.0 - 10.0 / 60.0, 106.0 + 49.0 / 60.0, "Asia/Jakarta")
    private val source = "https://dki.kemenag.go.id/storage/files/Jadwal%20Imsakiyah%202026%20%281%29.pdf"
    private val toleranceMinutes = 3 // Proposed project target, not an official Kemenag standard.

    private fun sample(day: Int, vararg times: String) = KemenagReferenceSample(
        location = jakarta,
        date = LocalDate.of(2026, 2, 19).plusDays(day.toLong() - 1L),
        expected = PrayerType.entries.zip(times.map(LocalTime::parse)).toMap(),
        source = source
    )

    @Test fun jakartaOfficialReferenceComparisonThreeDates() {
        // 1 Ramadan 1447 H was designated 19 February 2026 by Kemenag.
        // Source: official DKI & surrounding area, Ramadan rows 1–3.
        val samples = listOf(
            sample(1, "04:41", "12:10", "15:20", "18:18", "19:28"),
            sample(2, "04:42", "12:10", "15:19", "18:18", "19:28"),
            sample(3, "04:42", "12:10", "15:19", "18:17", "19:27")
        )
        val report = PrayerReferenceValidator.compare(
            samples, toleranceMinutes, PrayerCalculationConfig.DEFAULT
        )
        assertEquals(15, report.comparisons.size)
        val lines = report.comparisons.map { row ->
            "${row.reference.date} ${row.type}: official=${row.expectedLocalTime} " +
                "calculated=${row.calculatedLocalTime} deltaSeconds=${row.deltaSeconds} " +
                "withinTolerance=${row.withinTolerance}"
        }
        println(lines.joinToString("\n"))
        println("Proposed tolerance=${report.toleranceMinutes}min; " +
            "maxAbsoluteDeltaSeconds=${report.maxAbsoluteDeltaSeconds}")
        assertTrue(
            "Comparison exceeds proposed tolerance; review method/markaz, do not silently relax.\n" +
                lines.joinToString("\n"),
            report.allPass
        )
    }

    @Test fun validatorRejectsEmptyReference() {
        assertThrows(IllegalArgumentException::class.java) {
            PrayerReferenceValidator.compare(emptyList(), toleranceMinutes, PrayerCalculationConfig.DEFAULT)
        }
    }
}
