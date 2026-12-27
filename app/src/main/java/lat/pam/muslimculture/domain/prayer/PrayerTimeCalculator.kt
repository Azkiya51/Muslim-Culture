package lat.pam.muslimculture.domain.prayer

import com.batoulapps.adhan.CalculationMethod
import com.batoulapps.adhan.CalculationParameters
import com.batoulapps.adhan.Coordinates
import com.batoulapps.adhan.PrayerAdjustments
import com.batoulapps.adhan.PrayerTimes
import com.batoulapps.adhan.data.DateComponents
import lat.pam.muslimculture.data.model.PrayerSchedule
import lat.pam.muslimculture.data.model.PrayerType
import lat.pam.muslimculture.data.model.UserLocation
import java.security.MessageDigest
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneId
import java.time.temporal.ChronoUnit
import java.time.format.DateTimeFormatter
import java.util.Date
import java.util.Locale

/**
 * Pure, offline calculator. Does not request location or connect to a server.
 * Uses the Adhan 1.2.1 dependency already present in the project.
 */
object PrayerTimeCalculator {

    // Maintains compatibility with callers of the earlier calculator.
    fun calculate(
        location: UserLocation,
        date: LocalDate,
        config: PrayerCalculationConfig = PrayerCalculationConfig.DEFAULT
    ): List<PrayerSchedule> = calculateDay(location, date, config).prayers

    fun calculateDay(
        location: UserLocation,
        date: LocalDate,
        config: PrayerCalculationConfig = PrayerCalculationConfig.DEFAULT
    ): PrayerDaySchedule {
        val zone = ZoneId.of(location.zoneId)
        val parameters = CalculationParameters(
            config.subuhAngle,
            config.isyaAngle,
            CalculationMethod.OTHER
        ).apply {
            madhab = config.madhab
            highLatitudeRule = config.highLatitudeRule
            // No hidden preset offsets; apply the configured offsets exactly once.
            methodAdjustments = PrayerAdjustments()
            adjustments = PrayerAdjustments().apply {
                fajr = config.offsets.subuh
                sunrise = config.offsets.terbit
                dhuhr = config.offsets.dzuhur
                asr = config.offsets.ashar
                maghrib = config.offsets.maghrib
                isha = config.offsets.isya
            }
        }

        val times = PrayerTimes(
            Coordinates(location.latitude, location.longitude),
            DateComponents(date.year, date.monthValue, date.dayOfMonth),
            parameters
        )

        val formatter = DateTimeFormatter.ofPattern("HH:mm z", Locale.forLanguageTag("id-ID"))
            .withZone(zone)

        val raw: List<Pair<PrayerType, Date?>> = listOf(
            PrayerType.SUBUH to times.fajr,
            PrayerType.DZUHUR to times.dhuhr,
            PrayerType.ASHAR to times.asr,
            PrayerType.MAGHRIB to times.maghrib,
            PrayerType.ISYA to times.isha
        )

        val prayers = raw.map { (type, time) ->
            requireNotNull(time) { "Waktu ${type.displayName} gagal dihitung." }
            PrayerSchedule(
                type = type,
                timeMillis = time.toInstant().truncatedTo(ChronoUnit.SECONDS).toEpochMilli(),
                formattedTime = formatter.format(time.toInstant())
            )
        }

        return PrayerDaySchedule(
            date = date,
            zoneId = zone.id,
            locationKey = locationKey(location, config),
            prayers = prayers,
            sunriseMillis = requireNotNull(times.sunrise) {
                "Waktu terbit gagal dihitung."
            }.toInstant().truncatedTo(ChronoUnit.SECONDS).toEpochMilli()
        )
    }

    /** Today is a local calendar date, not a fixed 24-hour UTC interval. */
    fun timeline(
        location: UserLocation,
        date: LocalDate,
        config: PrayerCalculationConfig = PrayerCalculationConfig.DEFAULT
    ): PrayerTimeline = PrayerTimeline(
        yesterday = calculateDay(location, date.minusDays(1), config),
        today = calculateDay(location, date, config),
        tomorrow = calculateDay(location, date.plusDays(1), config)
    )

    fun timelineAt(
        location: UserLocation,
        nowMillis: Long = System.currentTimeMillis(),
        config: PrayerCalculationConfig = PrayerCalculationConfig.DEFAULT
    ): PrayerTimeline {
        val date = Instant.ofEpochMilli(nowMillis)
            .atZone(ZoneId.of(location.zoneId)).toLocalDate()
        return timeline(location, date, config)
    }

    /**
     * Stable cache identity includes coordinates, time zone and ALL method
     * parameters. It does not embed raw coordinates in the key. Keep it local;
     * hashing coordinates is not anonymization.
     */
    fun locationKey(
        location: UserLocation,
        config: PrayerCalculationConfig = PrayerCalculationConfig.DEFAULT
    ): String {
        val o = config.offsets
        val inputs = listOf(
            "adhan-java-1.2.1",
            location.latitude.toString(), location.longitude.toString(),
            ZoneId.of(location.zoneId).id, config.methodId,
            config.subuhAngle.toString(), config.isyaAngle.toString(),
            config.madhab.name, config.highLatitudeRule.name,
            o.subuh.toString(), o.terbit.toString(), o.dzuhur.toString(),
            o.ashar.toString(), o.maghrib.toString(), o.isya.toString()
        ).joinToString("|") { "${it.length}:$it" }
        return MessageDigest.getInstance("SHA-256")
            .digest(inputs.toByteArray(Charsets.UTF_8))
            .joinToString("") { "%02x".format(Locale.ROOT, it.toInt() and 0xff) }
    }
}
