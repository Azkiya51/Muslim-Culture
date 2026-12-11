package lat.pam.muslimculture.data.model

data class StreakSummary(
    val dailyOrangeStreak: Int = 0,
    val onTimeBlueStreak: Int = 0,
    val isUdzurActive: Boolean = false,
    val isSafarActive: Boolean = false,
    val completedTodayCount: Int = 0
)