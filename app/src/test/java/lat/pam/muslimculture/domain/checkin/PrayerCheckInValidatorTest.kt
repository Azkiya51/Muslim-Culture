package lat.pam.muslimculture.domain.checkin

import org.junit.Assert.assertEquals
import org.junit.Test
import java.time.Instant

class PrayerCheckInValidatorTest {

    private val prayerStart =
        Instant.parse("2026-12-23T12:00:00+07:00")
            .toEpochMilli()

    private val nextPrayerStart =
        Instant.parse("2026-12-23T15:00:00+07:00")
            .toEpochMilli()

    @Test
    fun checkInBeforePrayerIsRejected() {
        val result = PrayerCheckInValidator.validate(
            currentTimeMillis = prayerStart - 1L,
            prayerStartMillis = prayerStart,
            nextPrayerStartMillis = nextPrayerStart
        )

        assertEquals(
            CheckInValidationResult.TOO_EARLY,
            result
        )
    }

    @Test
    fun checkInAtPrayerStartIsValid() {
        val result = PrayerCheckInValidator.validate(
            currentTimeMillis = prayerStart,
            prayerStartMillis = prayerStart,
            nextPrayerStartMillis = nextPrayerStart
        )

        assertEquals(
            CheckInValidationResult.VALID,
            result
        )
    }

    @Test
    fun checkInWithinPrayerWindowIsValid() {
        val result = PrayerCheckInValidator.validate(
            currentTimeMillis = prayerStart + 600_000L,
            prayerStartMillis = prayerStart,
            nextPrayerStartMillis = nextPrayerStart
        )

        assertEquals(
            CheckInValidationResult.VALID,
            result
        )
    }

    @Test
    fun checkInJustBeforeNextPrayerIsValid() {
        val result = PrayerCheckInValidator.validate(
            currentTimeMillis = nextPrayerStart - 1L,
            prayerStartMillis = prayerStart,
            nextPrayerStartMillis = nextPrayerStart
        )

        assertEquals(
            CheckInValidationResult.VALID,
            result
        )
    }

    @Test
    fun checkInAtNextPrayerIsRejected() {
        val result = PrayerCheckInValidator.validate(
            currentTimeMillis = nextPrayerStart,
            prayerStartMillis = prayerStart,
            nextPrayerStartMillis = nextPrayerStart
        )

        assertEquals(
            CheckInValidationResult.TOO_LATE,
            result
        )
    }

    @Test
    fun checkInAfterNextPrayerIsRejected() {
        val result = PrayerCheckInValidator.validate(
            currentTimeMillis = nextPrayerStart + 600_000L,
            prayerStartMillis = prayerStart,
            nextPrayerStartMillis = nextPrayerStart
        )

        assertEquals(
            CheckInValidationResult.TOO_LATE,
            result
        )
    }

    @Test
    fun invalidScheduleIsRejected() {
        assertEquals(
            CheckInValidationResult.INVALID_SCHEDULE,
            PrayerCheckInValidator.validate(
                prayerStart, 0L, nextPrayerStart
            )
        )

        assertEquals(
            CheckInValidationResult.INVALID_SCHEDULE,
            PrayerCheckInValidator.validate(
                prayerStart, prayerStart, prayerStart
            )
        )

        assertEquals(
            CheckInValidationResult.INVALID_SCHEDULE,
            PrayerCheckInValidator.validate(
                prayerStart, nextPrayerStart, prayerStart
            )
        )
    }

    @Test
    fun isyaCheckInAfterMidnightIsValid() {
        val isya = Instant.parse(
            "2026-12-23T19:00:00+07:00"
        ).toEpochMilli()

        val subuh = Instant.parse(
            "2026-12-24T04:30:00+07:00"
        ).toEpochMilli()

        val checkIn = Instant.parse(
            "2026-12-24T01:00:00+07:00"
        ).toEpochMilli()

        assertEquals(
            CheckInValidationResult.VALID,
            PrayerCheckInValidator.validate(
                checkIn, isya, subuh
            )
        )
    }

    @Test
    fun isyaCheckInAtNextSubuhIsRejected() {
        val isya = Instant.parse(
            "2026-12-23T19:00:00+07:00"
        ).toEpochMilli()

        val subuh = Instant.parse(
            "2026-12-24T04:30:00+07:00"
        ).toEpochMilli()

        assertEquals(
            CheckInValidationResult.TOO_LATE,
            PrayerCheckInValidator.validate(
                subuh, isya, subuh
            )
        )
    }
}