
package lat.pam.muslimculture.domain.prayer

import com.batoulapps.adhan.CalculationMethod
import com.batoulapps.adhan.Coordinates
import com.batoulapps.adhan.Madhab
import com.batoulapps.adhan.PrayerTimes
import com.batoulapps.adhan.data.DateComponents
import lat.pam.muslimculture.data.model.PrayerSchedule
import lat.pam.muslimculture.data.model.PrayerType
import lat.pam.muslimculture.data.model.UserLocation
import java.time.LocalDate
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import java.util.Date

object PrayerTimeCalculator {

    fun calculate(
        location: UserLocation,
        date: LocalDate
    ): List<PrayerSchedule> {

        val zone = ZoneId.of(location.zoneId)

        val coordinates = Coordinates(
            location.latitude,
            location.longitude
        )

        val dateComponents = DateComponents(
            date.year,
            date.monthValue,
            date.dayOfMonth
        )

        val parameters =
            CalculationMethod.SINGAPORE.getParameters()

        parameters.madhab = Madhab.SHAFI

        val prayerTimes = PrayerTimes(
            coordinates,
            dateComponents,
            parameters
        )

        val formatter =
            DateTimeFormatter.ofPattern("HH:mm z")
                .withZone(zone)

        val times: List<Pair<PrayerType, Date?>> =
            listOf(
                PrayerType.SUBUH to prayerTimes.fajr,
                PrayerType.DZUHUR to prayerTimes.dhuhr,
                PrayerType.ASHAR to prayerTimes.asr,
                PrayerType.MAGHRIB to prayerTimes.maghrib,
                PrayerType.ISYA to prayerTimes.isha
            )

        if (times.any { it.second == null }) {
            return emptyList()
        }

        return times.mapNotNull { (type, time) ->

            time?.let {

                PrayerSchedule(
                    type = type,
                    timeMillis = it.time,
                    formattedTime = formatter.format(
                        it.toInstant()
                    )
                )
            }
        }
    }
}