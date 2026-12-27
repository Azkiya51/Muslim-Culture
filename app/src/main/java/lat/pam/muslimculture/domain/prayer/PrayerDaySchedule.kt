package lat.pam.muslimculture.domain.prayer

import lat.pam.muslimculture.data.model.PrayerSchedule
import lat.pam.muslimculture.data.model.PrayerType
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneId

/**
 * Five prayer starts, plus sunrise (the end of the Subuh window).
 * All timestamps use Unix epoch milliseconds.
 */
data class PrayerDaySchedule(
    val date: LocalDate,
    val zoneId: String,
    val locationKey: String,
    val prayers: List<PrayerSchedule>,
    val sunriseMillis: Long
) {
    init {
        val zone = ZoneId.of(zoneId)
        require(locationKey.isNotBlank())
        require(prayers.map { it.type } == PrayerType.entries.toList()) {
            "Jadwal harus berisi Subuh, Dzuhur, Ashar, Maghrib, Isya."
        }
        require(prayers.zipWithNext().all { (a, b) -> a.timeMillis < b.timeMillis }) {
            "Timestamp jadwal tidak berurutan."
        }
        require(prayers.all {
            it.timeMillis > 0L &&
                Instant.ofEpochMilli(it.timeMillis).atZone(zone).toLocalDate() == date
        }) { "Tanggal jadwal tidak cocok dengan zona waktu lokasi." }
        require(sunriseMillis > prayers[0].timeMillis &&
            sunriseMillis < prayers[1].timeMillis) {
            "Waktu terbit harus di antara Subuh dan Dzuhur."
        }
        require(Instant.ofEpochMilli(sunriseMillis).atZone(zone).toLocalDate() == date)
    }
}

/** Date and zone distinguish today's Subuh from tomorrow's Subuh. */
data class PrayerOccurrence(
    val date: LocalDate,
    val zoneId: String,
    val locationKey: String,
    val schedule: PrayerSchedule
)

data class PrayerStatus(
    val active: PrayerOccurrence?,
    val next: PrayerOccurrence?,
    val remainingMillis: Long?
)

data class PrayerTimeline(
    val yesterday: PrayerDaySchedule,
    val today: PrayerDaySchedule,
    val tomorrow: PrayerDaySchedule
) {
    init {
        require(yesterday.date == today.date.minusDays(1))
        require(tomorrow.date == today.date.plusDays(1))
        require(listOf(yesterday, today, tomorrow).all {
            it.zoneId == today.zoneId && it.locationKey == today.locationKey
        })
        require(yesterday.prayers.last().timeMillis < today.prayers.first().timeMillis)
        require(today.prayers.last().timeMillis < tomorrow.prayers.first().timeMillis)
    }

    val locationKey: String get() = today.locationKey

    /**
     * Resolve the active and next prayer for an instant on today's local date.
     *
     * Operational policy: Isya remains active until next local Subuh;
     * Subuh ends at calculated sunrise, after which no prayer is active
     * until Dzuhur. Check-in/Jama policy is a separate team responsibility.
     */
    fun statusAt(nowMillis: Long): PrayerStatus {
        val date = Instant.ofEpochMilli(nowMillis)
            .atZone(ZoneId.of(today.zoneId)).toLocalDate()
        require(date == today.date) {
            "Tanggal berubah; hitung kembali timeline untuk tanggal lokal ini."
        }
        val days = listOf(yesterday, today, tomorrow)
        val occurrences = days.flatMap { day ->
            day.prayers.map { prayer ->
                PrayerOccurrence(day.date, day.zoneId, day.locationKey, prayer)
            }
        }
        val lastStarted = occurrences.lastOrNull {
            it.schedule.timeMillis <= nowMillis
        }
        val active = lastStarted?.takeUnless {
            it.schedule.type == PrayerType.SUBUH &&
                nowMillis >= days.first { day -> day.date == it.date }.sunriseMillis
        }
        val next = occurrences.firstOrNull {
            it.schedule.timeMillis > nowMillis
        }
        return PrayerStatus(
            active = active,
            next = next,
            remainingMillis = next?.let { it.schedule.timeMillis - nowMillis }
        )
    }
}
