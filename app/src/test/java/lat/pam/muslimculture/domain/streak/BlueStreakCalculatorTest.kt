package lat.pam.muslimculture.domain.streak

import lat.pam.muslimculture.data.local.entity.PrayerCheckInEntity
import lat.pam.muslimculture.data.model.PrayerType
import org.junit.Assert.*
import org.junit.Test
import java.time.LocalDate
import java.time.ZoneId

class BlueStreakCalculatorTest {

    private val profileId = "mc09_test_user"

    private val prayerDate =
        LocalDate.of(2026, 12, 23)

    private val zone = ZoneId.of("Asia/Jakarta")

    private val adzanTime = prayerDate
        .atTime(12, 0)
        .atZone(zone)
        .toInstant()
        .toEpochMilli()

    private fun sampleCheckIn(
        type: PrayerType = PrayerType.DZUHUR,
        date: LocalDate = prayerDate,
        offsetMillis: Long = 0L,
        owner: String = profileId,
        storedOnTime: Boolean = true
    ): PrayerCheckInEntity {

        val hour = when (type) {
            PrayerType.SUBUH -> 4
            PrayerType.DZUHUR -> 12
            PrayerType.ASHAR -> 15
            PrayerType.MAGHRIB -> 18
            PrayerType.ISYA -> 19
        }

        val scheduledTime = date
            .atTime(hour, 0)
            .atZone(zone)
            .toInstant()
            .toEpochMilli()

        return PrayerCheckInEntity(
            profileId = owner,
            prayerDate = date.toString(),
            prayerType = type.name,
            scheduledAtMillis = scheduledTime,
            checkedInAtMillis =
                scheduledTime + offsetMillis,
            zoneId = zone.id,
            isOnTime = storedOnTime,
            isCongregation = false,
            updatedAtMillis =
                scheduledTime + offsetMillis,
            isSynced = false
        )
    }

    // Test 1: Tepat saat adzan.
    @Test
    fun checkInAtAdzanIsOnTime() {

        assertTrue(
            BlueStreakCalculator.isCheckInOnTime(
                adzanTime,
                adzanTime
            )
        )
    }

    // Test 2: Check-in 15 menit setelah adzan.
    @Test
    fun fifteenMinutesAfterAdzanIsOnTime() {

        assertTrue(
            BlueStreakCalculator.isCheckInOnTime(
                adzanTime,
                adzanTime + 15 * 60_000L
            )
        )
    }

    // Test 3: Tepat 30 menit masih On-Time.
    @Test
    fun exactThirtyMinutesIsOnTime() {

        assertTrue(
            BlueStreakCalculator.isCheckInOnTime(
                adzanTime,
                adzanTime + 30 * 60_000L
            )
        )
    }

    // Test 4: 30 menit + 1 milidetik bukan On-Time.
    @Test
    fun beyondThirtyMinutesIsNotOnTime() {

        assertFalse(
            BlueStreakCalculator.isCheckInOnTime(
                adzanTime,
                adzanTime + 30 * 60_000L + 1L
            )
        )
    }

    // Test 5: Check-in sebelum adzan.
    @Test
    fun checkInBeforeAdzanIsNotOnTime() {

        assertFalse(
            BlueStreakCalculator.isCheckInOnTime(
                adzanTime,
                adzanTime - 1L
            )
        )
    }

    // Test 6: Timestamp adzan tidak valid.
    @Test
    fun invalidAdzanTimeIsRejected() {

        assertFalse(
            BlueStreakCalculator.isCheckInOnTime(
                0L,
                adzanTime
            )
        )

        assertFalse(
            BlueStreakCalculator.isCheckInOnTime(
                -1L,
                adzanTime
            )
        )
    }

    // Test 7: Check-in ganda dihitung satu kali.
    @Test
    fun duplicateCheckInOnlyCountsOnce() {

        val entry = sampleCheckIn()

        val duplicate = entry.copy(
            isSynced = true
        )

        val total = BlueStreakCalculator.calculateTotal(
            profileId,
            listOf(entry, duplicate)
        )

        assertEquals(1, total)
    }

    // Test 8: Jenis dan tanggal shalat yang berbeda.
    @Test
    fun uniqueCheckInsAcrossDatesAreCounted() {

        val entries = listOf(
            sampleCheckIn(
                type = PrayerType.SUBUH
            ),

            sampleCheckIn(
                type = PrayerType.DZUHUR
            ),

            sampleCheckIn(
                type = PrayerType.SUBUH,
                date = prayerDate.plusDays(1)
            )
        )

        val total = BlueStreakCalculator.calculateTotal(
            profileId,
            entries
        )

        assertEquals(3, total)
    }

    // Test 9: Data pengguna lain tidak ikut dihitung.
    @Test
    fun otherProfilesAreExcluded() {

        val entries = listOf(
            sampleCheckIn(),

            sampleCheckIn(
                type = PrayerType.ASHAR,
                owner = "other_user"
            )
        )

        val total = BlueStreakCalculator.calculateTotal(
            profileId,
            entries
        )

        assertEquals(1, total)
    }

    // Test 10: Check-in terlambat tidak mereset Api Biru.
    @Test
    fun lateCheckInDoesNotResetCumulativeTotal() {

        val entries = listOf(
            sampleCheckIn(
                type = PrayerType.SUBUH
            ),

            sampleCheckIn(
                type = PrayerType.DZUHUR,
                offsetMillis = 15 * 60_000L
            ),

            sampleCheckIn(
                type = PrayerType.ASHAR,
                offsetMillis = 45 * 60_000L
            )
        )

        val total = BlueStreakCalculator.calculateTotal(
            profileId,
            entries
        )

        assertEquals(2, total)
    }

    // Test 11: Status dihitung dari timestamp,
    // bukan hanya flag isOnTime yang tersimpan.
    @Test
    fun actualTimestampDeterminesOnTimeStatus() {

        val entries = listOf(
            sampleCheckIn(
                type = PrayerType.SUBUH,
                offsetMillis = 5 * 60_000L,
                storedOnTime = false
            ),

            sampleCheckIn(
                type = PrayerType.DZUHUR,
                offsetMillis = 45 * 60_000L,
                storedOnTime = true
            )
        )

        val total = BlueStreakCalculator.calculateTotal(
            profileId,
            entries
        )

        assertEquals(1, total)
    }

    // Test 12: Pengguna belum memiliki riwayat.
    @Test
    fun emptyHistoryReturnsZero() {

        val total = BlueStreakCalculator.calculateTotal(
            profileId,
            emptyList()
        )

        assertEquals(0, total)
    }

    // Test 13: Kompatibilitas dengan StreakCalculator MC-07.
    @Test
    fun legacyCalculatorUsesSameOnTimeRule() {

        val calculator = StreakCalculator()

        val offsets = listOf(
            -1L,
            0L,
            15 * 60_000L,
            30 * 60_000L,
            30 * 60_000L + 1L
        )

        offsets.forEach { offset ->

            val checkInTime = adzanTime + offset

            assertEquals(
                BlueStreakCalculator.isCheckInOnTime(
                    adzanTime,
                    checkInTime
                ),

                calculator.isCheckInOnTime(
                    adzanTime,
                    checkInTime
                )
            )
        }
    }
}