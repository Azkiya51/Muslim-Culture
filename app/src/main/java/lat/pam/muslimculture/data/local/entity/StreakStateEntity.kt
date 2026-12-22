package lat.pam.muslimculture.data.local.entity

import androidx.room.Entity
import androidx.room.PrimaryKey

@Entity(tableName = "streak_states")
data class StreakStateEntity(
    @PrimaryKey
    val profileId: String,
    val dailyOrangeStreak: Int = 0,
    val onTimeBlueStreak: Int = 0,
    val lastFinalizedPrayerDate: String? = null,
    val updatedAtMillis: Long,
    val isSynced: Boolean = false
)