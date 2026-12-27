
package lat.pam.muslimculture.data.model

import java.time.ZoneId

data class UserLocation(
    val latitude: Double,
    val longitude: Double,
    val zoneId: String,
    val locationName: String? = null,
    val accuracy: Float? = null,
    val updatedAtMillis: Long = System.currentTimeMillis(),
    val isManual: Boolean = false
) {
    init {
        require(latitude in -90.0..90.0)
        require(longitude in -180.0..180.0)
        ZoneId.of(zoneId)
    }
}
