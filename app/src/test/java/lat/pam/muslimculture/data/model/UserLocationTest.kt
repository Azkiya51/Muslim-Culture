package lat.pam.muslimculture.data.model

import org.junit.Assert.*
import org.junit.Test
import java.time.DateTimeException

class UserLocationTest {
    @Test fun manualCoordinatesAndZoneAreRetained() {
        val location = UserLocation(-6.9, 107.6, "Asia/Jakarta", isManual = true)
        assertEquals(-6.9, location.latitude, 0.0)
        assertEquals(107.6, location.longitude, 0.0)
        assertEquals("Asia/Jakarta", location.zoneId)
        assertTrue(location.isManual)
    }

    @Test fun rejectsOutOfRangeAndNonFiniteCoordinates() {
        val invalid = listOf(91.0 to 100.0, -91.0 to 100.0,
            0.0 to 181.0, 0.0 to -181.0, Double.NaN to 100.0,
            0.0 to Double.POSITIVE_INFINITY)
        invalid.forEach { (lat, lng) ->
            assertThrows(IllegalArgumentException::class.java) {
                UserLocation(lat, lng, "Asia/Jakarta")
            }
        }
    }

    @Test fun rejectsInvalidTimeZone() {
        assertThrows(DateTimeException::class.java) {
            UserLocation(0.0, 0.0, "Not/AZone")
        }
    }
}
