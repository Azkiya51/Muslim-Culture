
package lat.pam.muslimculture.domain.streak

import androidx.room.withTransaction
import lat.pam.muslimculture.data.local.database.MuslimCultureDatabase
import lat.pam.muslimculture.data.model.PrayerType
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneId

data class OrangeStreakDayWindow(
    val currentLocationKey: String,
    val nextLocationKey: String,
    val currentZoneId: String,
    val nextZoneId: String,
    val dayStartMillis: Long,
    val nextSubuhMillis: Long
)

class OrangeStreakDayWindowResolver(
    private val database: MuslimCultureDatabase
) {

    private val scheduleDao =
        database.prayerScheduleDao()

    suspend fun resolve(
        profileId: String,
        prayerDate: LocalDate
    ): OrangeStreakDayWindow? {

        require(profileId.isNotBlank())

        return database.withTransaction {

            val current = readDay(
                profileId,
                prayerDate
            ) ?: return@withTransaction null

            val next = readDay(
                profileId,
                prayerDate.plusDays(1)
            ) ?: return@withTransaction null

            // Bandingkan timestamp aktual, bukan jam lokal.
            // Subuh berikutnya harus terjadi setelah Isya.
            if (next.subuhMillis <= current.isyaMillis) {
                return@withTransaction null
            }

            OrangeStreakDayWindow(
                currentLocationKey = current.locationKey,
                nextLocationKey = next.locationKey,
                currentZoneId = current.zoneId,
                nextZoneId = next.zoneId,
                dayStartMillis = current.subuhMillis,
                nextSubuhMillis = next.subuhMillis
            )
        }
    }

    suspend fun hasValidDay(
        profileId: String,
        date: LocalDate
    ): Boolean {

        require(profileId.isNotBlank())

        return database.withTransaction {

            readDay(profileId, date) != null
        }
    }

    private suspend fun readDay(
        profileId: String,
        date: LocalDate
    ): HistoricalDay? {

        val schedules = scheduleDao.getByProfileAndDate(
            profileId = profileId,
            prayerDate = date.toString()
        )

        val expectedTypes = PrayerType.entries.map {
            it.name
        }

        // Kelima jenis shalat harus tersedia
        // dan memiliki urutan waktu yang benar.
        if (schedules.map { it.prayerType } != expectedTypes) {
            return null
        }

        val first = schedules.first()

        if (first.locationKey.isBlank()) {
            return null
        }

        val zone = runCatching {
            ZoneId.of(first.zoneId)
        }.getOrNull() ?: return null

        val consistent = schedules.all { schedule ->

            schedule.profileId == profileId &&
                    schedule.prayerDate == date.toString() &&
                    schedule.locationKey == first.locationKey &&
                    schedule.zoneId == first.zoneId &&
                    schedule.scheduledAtMillis > 0L &&
                    Instant.ofEpochMilli(
                        schedule.scheduledAtMillis
                    ).atZone(zone).toLocalDate() == date
        }

        if (!consistent) {
            return null
        }

        val ordered = schedules.zipWithNext().all {
                (previous, next) ->

            next.scheduledAtMillis >
                    previous.scheduledAtMillis
        }

        if (!ordered) {
            return null
        }

        return HistoricalDay(
            locationKey = first.locationKey,
            zoneId = zone.id,
            subuhMillis = first.scheduledAtMillis,
            isyaMillis = schedules.last().scheduledAtMillis
        )
    }

    private data class HistoricalDay(
        val locationKey: String,
        val zoneId: String,
        val subuhMillis: Long,
        val isyaMillis: Long
    )
}
