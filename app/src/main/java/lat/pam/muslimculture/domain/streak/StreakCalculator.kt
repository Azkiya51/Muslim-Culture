package lat.pam.muslimculture.domain.streak

import lat.pam.muslimculture.data.model.PrayerSchedule
import lat.pam.muslimculture.data.model.StreakSummary

class StreakCalculator {

    companion object {
        const val ON_TIME_WINDOW_MILLIS = 30 * 60 * 1000L
    }

    fun isCheckInOnTime(
        adzanTimeMillis: Long,
        checkInTimeMillis: Long
    ): Boolean {

        return BlueStreakCalculator.isCheckInOnTime(
            adzanTimeMillis = adzanTimeMillis,
            checkInTimeMillis = checkInTimeMillis
        )
    }

    fun calculateNextStreak(
        previousSummary: StreakSummary,
        todaySchedules: List<PrayerSchedule>
    ): StreakSummary {
        val completedCount = todaySchedules.count { it.isCheckedIn }
        val allFiveCompleted = completedCount == 5
        val allCheckedOnTime = allFiveCompleted && todaySchedules.all { it.isOnTime }

        if (previousSummary.isUdzurActive) {
            return previousSummary.copy(completedTodayCount = completedCount)
        }

        val nextOrange = if (allFiveCompleted) {
            previousSummary.dailyOrangeStreak + 1
        } else {
            0
        }

        val nextBlue = if (allCheckedOnTime) {
            previousSummary.onTimeBlueStreak + 1
        } else {
            0
        }

        return previousSummary.copy(
            dailyOrangeStreak = nextOrange,
            onTimeBlueStreak = nextBlue,
            completedTodayCount = completedCount
        )
    }
}