package lat.pam.muslimculture.domain.streak

import lat.pam.muslimculture.data.model.PrayerType
import org.junit.Assert.assertEquals
import org.junit.Test
import java.time.LocalDate
import java.time.ZoneId

class OrangeStreakCalculatorTest {

    private val zone = ZoneId.of("Asia/Jakarta")

    private val prayerDate =
        LocalDate.of(2026, 12, 23)

    private val allPrayers = PrayerType.entries.toList()

    private val fourPrayers = allPrayers.filter {
        it != PrayerType.ISYA
    }

    private val previousState = OrangeStreakState(
        count = 14,
        lastFinalizedDate = prayerDate.minusDays(1)
    )

    private fun endOfDay(date: LocalDate): Long {
        return date.plusDays(1)
            .atTime(4, 30)
            .atZone(zone)
            .toInstant()
            .toEpochMilli()
    }

    private fun evaluate(
        state: OrangeStreakState = previousState,
        date: LocalDate = prayerDate,
        checkedPrayers: Collection<PrayerType> = allPrayers,
        endMillis: Long? = endOfDay(date),
        nowMillis: Long = endOfDay(date),
        freezeDay: Boolean = false
    ): OrangeStreakEvaluation {

        return OrangeStreakCalculator.evaluateDay(
            previousState = state,
            prayerDate = date,
            checkedPrayerTypes = checkedPrayers,
            nextSubuhMillis = endMillis,
            currentTimeMillis = nowMillis,
            freezeDay = freezeDay
        )
    }

    // Test 1: Lima shalat lengkap menambah streak.
    @Test
    fun fivePrayersIncreaseStreak() {

        val result = evaluate()

        assertEquals(
            OrangeStreakStatus.COMPLETED,
            result.status
        )

        assertEquals(15, result.state.count)
        assertEquals(prayerDate, result.state.lastFinalizedDate)
    }

    // Test 2: Lima shalat lengkap sebelum hari berakhir.
    @Test
    fun completedDayBeforeEndDoesNotFinalize() {

        val result = evaluate(
            nowMillis = endOfDay(prayerDate) - 1L
        )

        assertEquals(
            OrangeStreakStatus.WAITING_FOR_DAY_END,
            result.status
        )

        assertEquals(previousState, result.state)
    }

    // Test 3: Empat shalat sebelum akhir hari.
    @Test
    fun incompleteDayBeforeEndDoesNotResetStreak() {

        val result = evaluate(
            checkedPrayers = fourPrayers,
            nowMillis = endOfDay(prayerDate) - 1L
        )

        assertEquals(
            OrangeStreakStatus.WAITING_FOR_DAY_END,
            result.status
        )

        assertEquals(previousState, result.state)
    }

    // Test 4: Empat shalat setelah akhir hari.
    @Test
    fun incompleteDayAfterEndResetsStreak() {

        val result = evaluate(
            checkedPrayers = fourPrayers
        )

        assertEquals(
            OrangeStreakStatus.MISSED,
            result.status
        )

        assertEquals(0, result.state.count)
        assertEquals(prayerDate, result.state.lastFinalizedDate)
    }

    // Test 5: Duplikat tidak menggantikan shalat yang terlewat.
    @Test
    fun duplicatePrayersDoNotCountAsFiveUniquePrayers() {

        val duplicatedPrayers =
            fourPrayers + PrayerType.SUBUH

        val result = evaluate(
            checkedPrayers = duplicatedPrayers
        )

        assertEquals(
            OrangeStreakStatus.MISSED,
            result.status
        )

        assertEquals(0, result.state.count)
    }

    // Test 6: Lima shalat lengkap dengan tambahan duplikat.
    @Test
    fun completedDayWithDuplicatesOnlyIncreasesOnce() {

        val result = evaluate(
            checkedPrayers = allPrayers + PrayerType.SUBUH
        )

        assertEquals(
            OrangeStreakStatus.COMPLETED,
            result.status
        )

        assertEquals(15, result.state.count)
    }

    // Test 7: Evaluasi ulang tanggal yang sama.
    @Test
    fun sameDateCannotBeFinalizedTwice() {

        val firstResult = evaluate()

        val secondResult = evaluate(
            state = firstResult.state
        )

        assertEquals(
            OrangeStreakStatus.ALREADY_FINALIZED,
            secondResult.status
        )

        assertEquals(firstResult.state, secondResult.state)
        assertEquals(15, secondResult.state.count)
    }

    // Test 8: Tanggal lama tidak bisa dihitung ulang.
    @Test
    fun olderDateDoesNotChangeStreak() {

        val result = evaluate(
            date = prayerDate.minusDays(2)
        )

        assertEquals(
            OrangeStreakStatus.ALREADY_FINALIZED,
            result.status
        )

        assertEquals(previousState, result.state)
    }

    // Test 9: Tidak boleh melewati tanggal sebelumnya.
    @Test
    fun skippedDateMustBeEvaluatedFirst() {

        val result = evaluate(
            date = prayerDate.plusDays(1)
        )

        assertEquals(
            OrangeStreakStatus.PREVIOUS_DAY_PENDING,
            result.status
        )

        assertEquals(previousState, result.state)
    }

    // Test 10: Jadwal Subuh berikutnya tidak tersedia.
    @Test
    fun missingNextSubuhDoesNotChangeStreak() {

        val result = evaluate(
            endMillis = null
        )

        assertEquals(
            OrangeStreakStatus.INVALID_DAY_WINDOW,
            result.status
        )

        assertEquals(previousState, result.state)
    }

    // Test 11: Timestamp tidak valid.
    @Test
    fun invalidTimestampDoesNotChangeStreak() {

        val result = evaluate(
            endMillis = 0L
        )

        assertEquals(
            OrangeStreakStatus.INVALID_DAY_WINDOW,
            result.status
        )

        assertEquals(previousState, result.state)
    }

    // Test 12: Mode freeze dengan shalat tidak lengkap.
    @Test
    fun frozenIncompleteDayPreservesStreak() {

        val result = evaluate(
            checkedPrayers = emptyList(),
            freezeDay = true
        )

        assertEquals(
            OrangeStreakStatus.FROZEN,
            result.status
        )

        assertEquals(14, result.state.count)
        assertEquals(prayerDate, result.state.lastFinalizedDate)
    }

    // Test 13: Mode freeze dengan lima shalat lengkap.
    @Test
    fun frozenCompletedDayDoesNotIncreaseStreak() {

        val result = evaluate(
            freezeDay = true
        )

        assertEquals(
            OrangeStreakStatus.FROZEN,
            result.status
        )

        assertEquals(14, result.state.count)
        assertEquals(prayerDate, result.state.lastFinalizedDate)
    }

    // Test 14: Evaluasi beberapa hari secara berurutan.
    @Test
    fun multipleOfflineDaysAreEvaluatedSequentially() {

        val dayOne = prayerDate
        val dayTwo = prayerDate.plusDays(1)
        val dayThree = prayerDate.plusDays(2)

        val now = endOfDay(dayThree)

        val firstResult = evaluate(
            date = dayOne,
            nowMillis = now
        )

        assertEquals(15, firstResult.state.count)

        val secondResult = evaluate(
            state = firstResult.state,
            date = dayTwo,
            checkedPrayers = fourPrayers,
            nowMillis = now
        )

        assertEquals(0, secondResult.state.count)

        val thirdResult = evaluate(
            state = secondResult.state,
            date = dayThree,
            nowMillis = now
        )

        assertEquals(1, thirdResult.state.count)
        assertEquals(
            dayThree,
            thirdResult.state.lastFinalizedDate
        )
    }

    // Test 15: Pengguna baru tanpa riwayat streak.
    @Test
    fun firstCompletedDayStartsStreakAtOne() {

        val result = evaluate(
            state = OrangeStreakState()
        )

        assertEquals(
            OrangeStreakStatus.COMPLETED,
            result.status
        )

        assertEquals(1, result.state.count)
    }
}