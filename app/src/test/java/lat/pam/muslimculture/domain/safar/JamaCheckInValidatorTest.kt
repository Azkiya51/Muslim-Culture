
package lat.pam.muslimculture.domain.safar

import lat.pam.muslimculture.data.model.PrayerType
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test
import java.time.LocalDate
import java.time.ZoneId

class JamaCheckInValidatorTest {

    private val date = LocalDate.of(2026, 12, 31)

    private val zone = ZoneId.of("Asia/Jakarta")

    private fun at(
        hour: Int,
        minute: Int,
        dayOffset: Long = 0L
    ): Long {

        return date
            .plusDays(dayOffset)
            .atTime(hour, minute)
            .atZone(zone)
            .toInstant()
            .toEpochMilli()
    }

    private data class ScheduleWindow(
        val first: Long,
        val second: Long,
        val following: Long
    )

    // Contoh jadwal Dzuhur - Ashar.
    private val afternoon = ScheduleWindow(
        first = at(12, 0),
        second = at(15, 30),
        following = at(18, 0)
    )

    // Contoh jadwal Maghrib - Isya.
    private val evening = ScheduleWindow(
        first = at(18, 0),
        second = at(19, 10),
        following = at(4, 50, 1L)
    )

    private fun detect(
        window: ScheduleWindow,
        currentTime: Long
    ): JamaTypeDetectionResult {

        return JamaCheckInValidator.detectJamaType(
            currentTimeMillis = currentTime,
            firstPrayerStartMillis = window.first,
            secondPrayerStartMillis = window.second,
            followingPrayerStartMillis = window.following
        )
    }

    private fun assertDetected(
        expected: JamaType,
        window: ScheduleWindow,
        currentTime: Long
    ) {

        val result = detect(window, currentTime)

        assertEquals(
            JamaCheckInValidationResult.VALID,
            result.status
        )

        assertEquals(expected, result.jamaType)
    }

    private fun assertRejected(
        expected: JamaCheckInValidationResult,
        window: ScheduleWindow,
        currentTime: Long
    ) {

        val result = detect(window, currentTime)

        assertEquals(expected, result.status)

        assertNull(result.jamaType)
    }

    // Test 1: Pasangan jama' valid.
    @Test
    fun supportedPrayerPairsAreResolved() {

        assertEquals(
            JamaPair.DZUHUR_ASHAR,
            JamaPair.fromPrayerTypes(
                PrayerType.DZUHUR,
                PrayerType.ASHAR
            )
        )

        assertEquals(
            JamaPair.MAGHRIB_ISYA,
            JamaPair.fromPrayerTypes(
                PrayerType.MAGHRIB,
                PrayerType.ISYA
            )
        )
    }

    // Test 2: Pasangan jama' tidak valid.
    @Test
    fun invalidPrayerPairsAreRejected() {

        assertNull(
            JamaPair.fromPrayerTypes(
                PrayerType.SUBUH,
                PrayerType.DZUHUR
            )
        )

        assertNull(
            JamaPair.fromPrayerTypes(
                PrayerType.ASHAR,
                PrayerType.MAGHRIB
            )
        )

        assertNull(
            JamaPair.fromPrayerTypes(
                PrayerType.DZUHUR,
                PrayerType.DZUHUR
            )
        )

        assertNull(
            JamaPair.fromPrayerTypes(
                PrayerType.ASHAR,
                PrayerType.DZUHUR
            )
        )
    }

    // Test 3: Tanggal jadwal shalat berikutnya.
    @Test
    fun followingPrayerDateHandlesYearRollover() {

        assertEquals(
            date,
            JamaPair.DZUHUR_ASHAR
                .followingPrayerDate(date)
        )

        assertEquals(
            LocalDate.of(2027, 1, 1),
            JamaPair.MAGHRIB_ISYA
                .followingPrayerDate(date)
        )
    }

    // Test 4: Jama' pada waktu Dzuhur.
    @Test
    fun dzuhurTimeDetectsTaqdim() {

        assertDetected(
            JamaType.TAQDIM,
            afternoon,
            at(12, 15)
        )
    }

    // Test 5: Jama' pada waktu Ashar.
    @Test
    fun asharTimeDetectsTakhir() {

        assertDetected(
            JamaType.TAKHIR,
            afternoon,
            at(15, 45)
        )
    }

    // Test 6: Jama' pada waktu Maghrib.
    @Test
    fun maghribTimeDetectsTaqdim() {

        assertDetected(
            JamaType.TAQDIM,
            evening,
            at(18, 20)
        )
    }

    // Test 7: Jama' pada waktu Isya.
    @Test
    fun isyaTimeDetectsTakhir() {

        assertDetected(
            JamaType.TAKHIR,
            evening,
            at(19, 30)
        )
    }

    // Test 8: Isya setelah tengah malam.
    @Test
    fun afterMidnightStillDetectsTakhir() {

        assertDetected(
            JamaType.TAKHIR,
            evening,
            at(0, 30, 1L)
        )
    }

    // Test 9: Sebelum waktu shalat pertama.
    @Test
    fun checkInBeforeFirstPrayerIsRejected() {

        assertRejected(
            JamaCheckInValidationResult.TOO_EARLY,
            afternoon,
            afternoon.first - 1L
        )
    }

    // Test 10: Tepat ketika shalat pertama dimulai.
    @Test
    fun firstPrayerStartDetectsTaqdim() {

        assertDetected(
            JamaType.TAQDIM,
            afternoon,
            afternoon.first
        )

        assertDetected(
            JamaType.TAQDIM,
            evening,
            evening.first
        )
    }

    // Test 11: Sesaat sebelum shalat kedua dimulai.
    @Test
    fun justBeforeSecondPrayerDetectsTaqdim() {

        assertDetected(
            JamaType.TAQDIM,
            afternoon,
            afternoon.second - 1L
        )

        assertDetected(
            JamaType.TAQDIM,
            evening,
            evening.second - 1L
        )
    }

    // Test 12: Tepat pada waktu shalat kedua.
    @Test
    fun secondPrayerStartDetectsTakhir() {

        assertDetected(
            JamaType.TAKHIR,
            afternoon,
            afternoon.second
        )

        assertDetected(
            JamaType.TAKHIR,
            evening,
            evening.second
        )
    }

    // Test 13: Sesaat sebelum jendela jama' berakhir.
    @Test
    fun lastValidMomentDetectsTakhir() {

        assertDetected(
            JamaType.TAKHIR,
            afternoon,
            afternoon.following - 1L
        )

        assertDetected(
            JamaType.TAKHIR,
            evening,
            evening.following - 1L
        )
    }

    // Test 14: Tepat ketika jendela jama' berakhir.
    @Test
    fun followingPrayerStartIsRejected() {

        assertRejected(
            JamaCheckInValidationResult.TOO_LATE,
            afternoon,
            afternoon.following
        )

        assertRejected(
            JamaCheckInValidationResult.TOO_LATE,
            evening,
            evening.following
        )
    }

    // Test 15: Setelah jendela jama' berakhir.
    @Test
    fun checkInAfterFollowingPrayerIsRejected() {

        assertRejected(
            JamaCheckInValidationResult.TOO_LATE,
            afternoon,
            afternoon.following + 1L
        )

        assertRejected(
            JamaCheckInValidationResult.TOO_LATE,
            evening,
            evening.following + 1L
        )
    }

    // Test 16: Timestamp check-in tidak valid.
    @Test
    fun invalidCurrentTimestampIsRejected() {

        assertRejected(
            JamaCheckInValidationResult.INVALID_INPUT,
            afternoon,
            0L
        )

        assertRejected(
            JamaCheckInValidationResult.INVALID_INPUT,
            afternoon,
            -1L
        )
    }

    // Test 17: Jadwal shalat tidak valid.
    @Test
    fun invalidScheduleIsRejected() {

        val invalidWindows = listOf(
            afternoon.copy(first = 0L),
            afternoon.copy(second = afternoon.first),
            afternoon.copy(second = afternoon.first - 1L),
            afternoon.copy(following = afternoon.second)
        )

        invalidWindows.forEach { window ->

            assertRejected(
                JamaCheckInValidationResult.INVALID_SCHEDULE,
                window,
                at(12, 15)
            )
        }
    }

    // Test 18: Jenis jama' manual yang salah ditolak.
    @Test
    fun explicitWrongJamaTypeIsRejected() {

        val taqdimDuringAshar =
            JamaCheckInValidator.validate(
                jamaType = JamaType.TAQDIM,
                currentTimeMillis = at(15, 45),
                firstPrayerStartMillis = afternoon.first,
                secondPrayerStartMillis = afternoon.second,
                followingPrayerStartMillis =
                    afternoon.following
            )

        assertEquals(
            JamaCheckInValidationResult.TOO_LATE,
            taqdimDuringAshar
        )

        val takhirDuringDzuhur =
            JamaCheckInValidator.validate(
                jamaType = JamaType.TAKHIR,
                currentTimeMillis = at(12, 15),
                firstPrayerStartMillis = afternoon.first,
                secondPrayerStartMillis = afternoon.second,
                followingPrayerStartMillis =
                    afternoon.following
            )

        assertEquals(
            JamaCheckInValidationResult.TOO_EARLY,
            takhirDuringDzuhur
        )
    }
}
