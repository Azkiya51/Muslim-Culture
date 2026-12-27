package lat.pam.muslimculture.ui.home

import lat.pam.muslimculture.data.local.database.MuslimCultureDatabase
import lat.pam.muslimculture.data.model.PrayerType
import lat.pam.muslimculture.data.repository.PrayerRepository
import lat.pam.muslimculture.domain.worship.WorshipRecoveryContext
import java.time.LocalDate
import java.time.ZoneId

internal class HomeRecovery(database: MuslimCultureDatabase) {
    private val schedules = database.prayerScheduleDao()
    private val prayers = PrayerRepository(database)

    suspend fun contextFor(profileId: String, today: LocalDate, zone: ZoneId): WorshipRecoveryContext {
        val first = prayers.getAllCheckIns(profileId)
            .map { LocalDate.parse(it.prayerDate) }
            .filter { !it.isAfter(today) }
            .minOrNull() ?: today
        return WorshipRecoveryContext(
            firstTrackedDate = first,
            currentZone = zone,
            resolveLocationKey = { date ->
                val rows = schedules.getHistoricalDay(profileId, date.toString())
                val keys = rows.map { it.locationKey }.distinct()
                val zones = rows.map { it.zoneId }.distinct()
                if (rows.size == 5 &&
                    rows.map { it.prayerType }.toSet() == PrayerType.entries.map { it.name }.toSet() &&
                    zones.size == 1
                ) keys.singleOrNull()?.takeIf { it.isNotBlank() } else null
            }
        )
    }
}
