package lat.pam.muslimculture.domain.prayer

import lat.pam.muslimculture.data.local.entity.PrayerScheduleEntity
import lat.pam.muslimculture.data.repository.PrayerRepository

/**
 * Optional bridge to the team's existing local Room schema.
 * Call from a ViewModel/use case with the real selected profileId, not a
 * fabricated profile. Persist each complete day before check-in/alarm setup.
 */
class PrayerScheduleStore(private val repository: PrayerRepository) {
    suspend fun save(
        profileId: String,
        timeline: PrayerTimeline,
        calculatedAtMillis: Long = System.currentTimeMillis()
    ) {
        require(profileId.isNotBlank())
        require(calculatedAtMillis > 0L)
        for (day in listOf(timeline.yesterday, timeline.today, timeline.tomorrow)) {
            val entities = day.prayers.map { prayer ->
                PrayerScheduleEntity(
                    profileId = profileId,
                    prayerDate = day.date.toString(),
                    prayerType = prayer.type.name,
                    scheduledAtMillis = prayer.timeMillis,
                    zoneId = day.zoneId,
                    locationKey = day.locationKey,
                    calculatedAtMillis = calculatedAtMillis
                )
            }
            // The primary key in MC-02 omits locationKey. Preserve an existing
            // historical timetable instead of rewriting yesterday after travel.
            if (day.date == timeline.yesterday.date) {
                repository.saveSchedulesIfMissing(entities)
            } else {
                repository.saveSchedules(entities)
            }
        }
    }
}
