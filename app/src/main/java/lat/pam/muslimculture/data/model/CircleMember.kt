package lat.pam.muslimculture.data.model

data class CircleMember(
    val uid: String,
    val name: String,
    val dailyOrangeStreak: Int,
    val onTimeBlueStreak: Int,
    val hasPrayedCurrentTime: Boolean,
    val isUdzurActive: Boolean = false
)