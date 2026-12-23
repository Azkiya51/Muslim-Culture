package lat.pam.muslimculture.data.local.entity

import androidx.room.Entity
import androidx.room.Index

@Entity(
    tableName = "prayer_check_ins",
    primaryKeys = ["profileId", "prayerDate", "prayerType"],
    indices = [
        Index(value = ["profileId", "isSynced"])
    ]
)
data class PrayerCheckInEntity(
    val profileId: String,
    val prayerDate: String,
    val prayerType: String,
    val scheduledAtMillis: Long,
    val checkedInAtMillis: Long,
    val zoneId: String,
    val isOnTime: Boolean = false,
    val isCongregation: Boolean = false,
    val jamaType: String? = null,
    val updatedAtMillis: Long,
    val isSynced: Boolean = false
)