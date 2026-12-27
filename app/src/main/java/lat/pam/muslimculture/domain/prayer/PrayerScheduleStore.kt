package lat.pam.muslimculture.domain.prayer

import lat.pam.muslimculture.data.local.entity.PrayerScheduleEntity
import lat.pam.muslimculture.data.model.PrayerType
import lat.pam.muslimculture.data.repository.PrayerRepository

/**
 * Menyimpan jadwal shalat aktual ke Room Database.
 *
 * Waktu terbit matahari disimpan pada jadwal Subuh
 * sebagai batas akhir waktu check-in.
 */
class PrayerScheduleStore(
    private val repository: PrayerRepository
) {

    suspend fun save(
        profileId: String,
        timeline: PrayerTimeline,
        calculatedAtMillis: Long = System.currentTimeMillis()
    ) {
        require(profileId.isNotBlank())
        require(calculatedAtMillis > 0L)

        for (day in listOf(
            timeline.yesterday,
            timeline.today,
            timeline.tomorrow
        )) {

            val entities = day.prayers.map { prayer ->

                PrayerScheduleEntity(
                    profileId = profileId,
                    prayerDate = day.date.toString(),
                    prayerType = prayer.type.name,
                    scheduledAtMillis = prayer.timeMillis,
                    zoneId = day.zoneId,
                    locationKey = day.locationKey,
                    calculatedAtMillis = calculatedAtMillis,
                    sunriseMillis = if (
                        prayer.type == PrayerType.SUBUH
                    ) {
                        day.sunriseMillis
                    } else {
                        null
                    }
                )
            }

            // Pertahankan jadwal historis ketika pengguna
            // berpindah lokasi.
            if (day.date == timeline.yesterday.date) {
                repository.saveSchedulesIfMissing(entities)
            } else {
                repository.saveSchedules(entities)
            }
        }
    }
}