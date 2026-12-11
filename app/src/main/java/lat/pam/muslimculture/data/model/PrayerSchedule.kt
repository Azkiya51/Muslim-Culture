package lat.pam.muslimculture.data.model

data class PrayerSchedule(
    val type: PrayerType,
    val timeMillis: Long,
    val formattedTime: String,
    val isCheckedIn: Boolean = false,
    val isOnTime: Boolean = false,
    val isCongregation: Boolean = false,
    val isJama: Boolean = false
)