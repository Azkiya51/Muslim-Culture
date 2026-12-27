package lat.pam.muslimculture.domain.prayer

import lat.pam.muslimculture.data.model.PrayerType
import lat.pam.muslimculture.data.model.UserLocation
import org.junit.Assert.*
import org.junit.Test
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneId

class PrayerTimeCalculatorTest {
    private val date = LocalDate.of(2026, 2, 19)
    private val jakarta = UserLocation(-6.1666667, 106.8166667, "Asia/Jakarta")
    private val makassar = UserLocation(-5.1477, 119.4327, "Asia/Makassar")
    private val jayapura = UserLocation(-2.5337, 140.7181, "Asia/Jayapura")

    @Test fun fiveActualOrderedTimesInWibWitaWit() {
        for (location in listOf(jakarta, makassar, jayapura)) {
            val day = PrayerTimeCalculator.calculateDay(location, date)
            assertEquals(PrayerType.entries.toList(), day.prayers.map { it.type })
            assertTrue(day.prayers.zipWithNext().all { (a, b) -> a.timeMillis < b.timeMillis })
            day.prayers.forEach {
                assertEquals(date, Instant.ofEpochMilli(it.timeMillis)
                    .atZone(ZoneId.of(location.zoneId)).toLocalDate())
            }
            assertEquals(location.zoneId, day.zoneId)
        }
    }

    @Test fun afterIsyaNextIsTomorrowSubuh() {
        val timeline = PrayerTimeCalculator.timeline(jakarta, date)
        val isya = timeline.today.prayers.last()
        val status = timeline.statusAt(isya.timeMillis + 1000)
        assertEquals(PrayerType.ISYA, status.active?.schedule?.type)
        assertEquals(date, status.active?.date)
        assertEquals(PrayerType.SUBUH, status.next?.schedule?.type)
        assertEquals(date.plusDays(1), status.next?.date)
        assertTrue((status.remainingMillis ?: -1) > 0)
    }

    @Test fun afterMidnightIsyaBelongsToYesterday() {
        val midnight = date.atStartOfDay(ZoneId.of(jakarta.zoneId)).toInstant().toEpochMilli()
        val timeline = PrayerTimeCalculator.timelineAt(jakarta, midnight)
        val status = timeline.statusAt(midnight)
        assertEquals(date.minusDays(1), status.active?.date)
        assertEquals(PrayerType.ISYA, status.active?.schedule?.type)
        assertEquals(date, status.next?.date)
        assertEquals(PrayerType.SUBUH, status.next?.schedule?.type)
    }

    @Test fun sunriseEndsSubuhWindow() {
        val timeline = PrayerTimeCalculator.timeline(jakarta, date)
        val status = timeline.statusAt(timeline.today.sunriseMillis)
        assertNull(status.active)
        assertEquals(PrayerType.DZUHUR, status.next?.schedule?.type)
    }

    @Test fun offsetsAndLocationChangeTimestampAndCacheIdentity() {
        val initial = PrayerTimeCalculator.calculateDay(jakarta, date)
        val config = PrayerCalculationConfig.DEFAULT.copy(
            offsets = PrayerCalculationConfig.DEFAULT.offsets.copy(subuh = 7)
        )
        val adjusted = PrayerTimeCalculator.calculateDay(jakarta, date, config)
        assertEquals(5 * 60_000L,
            adjusted.prayers.first().timeMillis - initial.prayers.first().timeMillis)
        assertNotEquals(initial.locationKey, adjusted.locationKey)
        val moved = PrayerTimeCalculator.calculateDay(makassar, date)
        assertNotEquals(initial.locationKey, moved.locationKey)
        assertNotEquals(initial.prayers.first().timeMillis, moved.prayers.first().timeMillis)
    }

    @Test fun invalidConfigIsRejected() {
        assertThrows(IllegalArgumentException::class.java) { PrayerOffsets(subuh = 31) }
        assertThrows(IllegalArgumentException::class.java) {
            PrayerCalculationConfig(subuhAngle = Double.NaN)
        }
    }
}
