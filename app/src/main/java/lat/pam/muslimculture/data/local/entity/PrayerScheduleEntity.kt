package lat.pam.muslimculture.data.local.entity

import androidx.room.Entity

@Entity(
    tableName = "prayer_schedules",
    primaryKeys = ["profileId", "prayerDate", "prayerType"]
)
data class PrayerScheduleEntity(
    val profileId: String,
    val prayerDate: String,
    val prayerType: String,
    val scheduledAtMillis: Long,
    val zoneId: String,
    val locationKey: String,
    val calculatedAtMillis: Long,
    val sunriseMillis: Long? = null
)