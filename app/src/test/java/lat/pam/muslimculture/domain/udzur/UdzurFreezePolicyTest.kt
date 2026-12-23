package lat.pam.muslimculture.domain.udzur

import org.junit.Assert.*
import org.junit.Test
import java.time.LocalDate
import java.time.ZoneId

class UdzurFreezePolicyTest {

    private val zone = ZoneId.of("Asia/Jakarta")

    private val prayerDate =
        LocalDate.of(2026, 12, 23)

    private fun timestamp(
        dayOffset: Long,
        hour: Int,
        minute: Int = 0
    ): Long {

        return prayerDate.plusDays(dayOffset)
            .atTime(hour, minute)
            .atZone(zone)
            .toInstant()
            .toEpochMilli()
    }

    private val dayStart = timestamp(0, 4, 30)
    private val nextSubuh = timestamp(1, 4, 30)
    private val followingSubuh = timestamp(2, 4, 30)

    // Test 1: Tidak ada periode Udzur.
    @Test
    fun emptyHistoryDoesNotFreezeDay() {

        assertFalse(
            UdzurFreezePolicy.isOrangeDayFrozen(
                periods = emptyList(),
                dayStartMillis = dayStart,
                nextSubuhMillis = nextSubuh
            )
        )
    }

    // Test 2: Udzur diaktifkan dan dinonaktifkan
    // pada hari ibadah yang sama.
    @Test
    fun midDayUdzurFreezesPrayerDay() {

        val periods = listOf(
            UdzurPeriod(
                startedAtMillis = timestamp(0, 12),
                endedAtMillis = timestamp(0, 15)
            )
        )

        assertTrue(
            UdzurFreezePolicy.isOrangeDayFrozen(
                periods,
                dayStart,
                nextSubuh
            )
        )
    }

    // Test 3: Melewati tengah malam, tetapi belum Subuh.
    @Test
    fun midnightDoesNotStartNewPrayerDay() {

        val periods = listOf(
            UdzurPeriod(
                startedAtMillis = timestamp(0, 21),
                endedAtMillis = timestamp(1, 1)
            )
        )

        assertTrue(
            UdzurFreezePolicy.isOrangeDayFrozen(
                periods,
                dayStart,
                nextSubuh
            )
        )

        assertFalse(
            UdzurFreezePolicy.isOrangeDayFrozen(
                periods,
                nextSubuh,
                followingSubuh
            )
        )
    }

    // Test 4: Udzur melewati Subuh berikutnya.
    @Test
    fun crossingNextSubuhFreezesBothPrayerDays() {

        val periods = listOf(
            UdzurPeriod(
                startedAtMillis = timestamp(0, 20),
                endedAtMillis = timestamp(1, 10)
            )
        )

        assertTrue(
            UdzurFreezePolicy.isOrangeDayFrozen(
                periods,
                dayStart,
                nextSubuh
            )
        )

        assertTrue(
            UdzurFreezePolicy.isOrangeDayFrozen(
                periods,
                nextSubuh,
                followingSubuh
            )
        )
    }

    // Test 5: Udzur berakhir tepat saat hari dimulai.
    @Test
    fun periodEndingAtDayStartDoesNotFreezeDay() {

        val periods = listOf(
            UdzurPeriod(
                startedAtMillis = timestamp(-1, 20),
                endedAtMillis = dayStart
            )
        )

        assertFalse(
            UdzurFreezePolicy.isOrangeDayFrozen(
                periods,
                dayStart,
                nextSubuh
            )
        )
    }

    // Test 6: Udzur dimulai tepat pada Subuh berikutnya.
    @Test
    fun periodStartingAtNextSubuhDoesNotFreezePreviousDay() {

        val periods = listOf(
            UdzurPeriod(
                startedAtMillis = nextSubuh
            )
        )

        assertFalse(
            UdzurFreezePolicy.isOrangeDayFrozen(
                periods,
                dayStart,
                nextSubuh
            )
        )

        assertTrue(
            UdzurFreezePolicy.isOrangeDayFrozen(
                periods,
                nextSubuh,
                followingSubuh
            )
        )
    }

    // Test 7: Udzur masih aktif dan belum berakhir.
    @Test
    fun activePeriodFreezesAffectedDays() {

        val periods = listOf(
            UdzurPeriod(
                startedAtMillis = timestamp(0, 10)
            )
        )

        assertTrue(
            UdzurFreezePolicy.isOrangeDayFrozen(
                periods,
                dayStart,
                nextSubuh
            )
        )

        assertTrue(
            UdzurFreezePolicy.isOrangeDayFrozen(
                periods,
                nextSubuh,
                followingSubuh
            )
        )
    }

    // Test 8: Periode tanpa durasi tidak membekukan streak.
    @Test
    fun zeroDurationPeriodDoesNotFreezeStreak() {

        val start = timestamp(0, 12)

        val period = UdzurPeriod(
            startedAtMillis = start,
            endedAtMillis = start
        )

        assertFalse(
            UdzurFreezePolicy.isOrangeDayFrozen(
                listOf(period),
                dayStart,
                nextSubuh
            )
        )

        assertFalse(period.contains(start))
    }

    // Test 9: Api Biru hanya dibekukan selama periode aktif.
    @Test
    fun blueCheckInFreezeRespectsPeriodBoundaries() {

        val start = timestamp(0, 12)
        val end = timestamp(0, 15)

        val periods = listOf(
            UdzurPeriod(start, end)
        )

        assertFalse(
            UdzurFreezePolicy.isBlueCheckInFrozen(
                periods,
                start - 1L
            )
        )

        assertTrue(
            UdzurFreezePolicy.isBlueCheckInFrozen(
                periods,
                start
            )
        )

        assertTrue(
            UdzurFreezePolicy.isBlueCheckInFrozen(
                periods,
                end - 1L
            )
        )

        assertFalse(
            UdzurFreezePolicy.isBlueCheckInFrozen(
                periods,
                end
            )
        )
    }

    // Test 10: Beberapa periode terpisah.
    @Test
    fun separatePeriodsDoNotFreezeTimeBetweenThem() {

        val periods = listOf(
            UdzurPeriod(
                timestamp(0, 8),
                timestamp(0, 10)
            ),

            UdzurPeriod(
                timestamp(0, 14),
                timestamp(0, 16)
            )
        )

        assertTrue(
            UdzurFreezePolicy.isModeActiveAt(
                periods,
                timestamp(0, 9)
            )
        )

        assertFalse(
            UdzurFreezePolicy.isModeActiveAt(
                periods,
                timestamp(0, 12)
            )
        )

        assertTrue(
            UdzurFreezePolicy.isModeActiveAt(
                periods,
                timestamp(0, 15)
            )
        )
    }

    // Test 11: Status mode aktif lintas tanggal.
    @Test
    fun openPeriodRemainsActiveAcrossDates() {

        val start = timestamp(0, 12)

        val periods = listOf(
            UdzurPeriod(start)
        )

        assertFalse(
            UdzurFreezePolicy.isModeActiveAt(
                periods,
                start - 1L
            )
        )

        assertTrue(
            UdzurFreezePolicy.isModeActiveAt(
                periods,
                start
            )
        )

        assertTrue(
            UdzurFreezePolicy.isModeActiveAt(
                periods,
                timestamp(3, 18)
            )
        )
    }

    // Test 12: Aturan pengingat wajib absen.
    @Test
    fun mandatoryReminderRespectsUdzurAndSettings() {

        assertTrue(
            UdzurFreezePolicy.shouldSendMandatoryReminder(
                notificationsEnabled = true,
                udzurActive = false
            )
        )

        assertFalse(
            UdzurFreezePolicy.shouldSendMandatoryReminder(
                notificationsEnabled = true,
                udzurActive = true
            )
        )

        assertFalse(
            UdzurFreezePolicy.shouldSendMandatoryReminder(
                notificationsEnabled = false,
                udzurActive = false
            )
        )

        assertFalse(
            UdzurFreezePolicy.shouldSendMandatoryReminder(
                notificationsEnabled = false,
                udzurActive = true
            )
        )
    }

    // Test 13: Timestamp mulai tidak valid.
    @Test(expected = IllegalArgumentException::class)
    fun invalidStartTimestampIsRejected() {

        UdzurPeriod(
            startedAtMillis = 0L
        )
    }

    // Test 14: Waktu berakhir sebelum waktu mulai.
    @Test(expected = IllegalArgumentException::class)
    fun endBeforeStartIsRejected() {

        UdzurPeriod(
            startedAtMillis = timestamp(0, 15),
            endedAtMillis = timestamp(0, 12)
        )
    }

    // Test 15: Jendela hari ibadah tidak valid.
    @Test(expected = IllegalArgumentException::class)
    fun invalidPrayerDayWindowIsRejected() {

        UdzurFreezePolicy.isOrangeDayFrozen(
            periods = emptyList(),
            dayStartMillis = nextSubuh,
            nextSubuhMillis = dayStart
        )
    }
}