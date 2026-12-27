package lat.pam.muslimculture.domain.worship

import androidx.room.withTransaction
import lat.pam.muslimculture.data.local.database.MuslimCultureDatabase
import lat.pam.muslimculture.data.model.PrayerType
import lat.pam.muslimculture.data.repository.PrayerRepository
import lat.pam.muslimculture.data.repository.StreakRepository
import lat.pam.muslimculture.domain.streak.OrangeStreakDayWindowResolver
import java.time.Clock
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneId

/**
 * Menyediakan konteks recovery Api Oranye
 * berdasarkan riwayat ibadah yang tersimpan.
 */
class WorshipRecoveryContextProvider(
    private val database: MuslimCultureDatabase,
    private val clock: Clock = Clock.systemUTC()
) {

    private val prayerRepository =
        PrayerRepository(database)

    private val streakRepository =
        StreakRepository(database)

    private val scheduleDao =
        database.prayerScheduleDao()

    private val dayWindowResolver =
        OrangeStreakDayWindowResolver(database)

    /**
     * Menghasilkan konteks recovery untuk profil tertentu.
     *
     * Mengembalikan null apabila belum ada riwayat
     * tracking yang valid.
     */
    suspend fun create(
        profileId: String,
        currentZone: ZoneId,
        maxDaysPerRun: Int = 31
    ): WorshipRecoveryContext? {

        require(profileId.isNotBlank())
        require(maxDaysPerRun > 0)

        val today = LocalDate.now(
            clock.withZone(currentZone)
        )

        val startingDate = database.withTransaction {

            val state = streakRepository.getState(
                profileId
            )

            val lastFinalized =
                state.lastFinalizedPrayerDate

            // Lanjutkan dari tanggal yang belum difinalisasi.
            if (lastFinalized != null) {

                val finalizedDate =
                    parseDate(lastFinalized)
                        ?: return@withTransaction null

                if (!finalizedDate.isBefore(today)) {
                    return@withTransaction null
                }

                return@withTransaction finalizedDate
                    .plusDays(1)
            }

            // Jangan menentukan ulang awal tracking
            // jika state streak lama tidak konsisten.
            if (state.dailyOrangeStreak > 0) {
                return@withTransaction null
            }

            // Gunakan tanggal check-in pertama sebagai
            // awal tracking, bukan jadwal dummy.
            val checkIns = prayerRepository
                .getAllCheckIns(profileId)

            var earliestDate: LocalDate? = null

            for (record in checkIns) {

                val date = parseDate(record.prayerDate)
                    ?: return@withTransaction null

                if (earliestDate == null ||
                    date.isBefore(earliestDate)
                ) {
                    earliestDate = date
                }
            }

            earliestDate?.takeUnless {
                it.isAfter(today)
            }

        } ?: return null

        return WorshipRecoveryContext(
            firstTrackedDate = startingDate,
            currentZone = currentZone,
            maxDaysPerRun = maxDaysPerRun,

            resolveDayWindow = { prayerDate ->

                dayWindowResolver.resolve(
                    profileId = profileId,
                    prayerDate = prayerDate
                )
            },

            resolveLocationKey = { prayerDate ->

                resolveHistoricalLocationKey(
                    profileId = profileId,
                    prayerDate = prayerDate
                )
            }
        )
    }

    private suspend fun resolveHistoricalLocationKey(
        profileId: String,
        prayerDate: LocalDate
    ): String? = database.withTransaction {

        val current = readHistoricalDay(
            profileId = profileId,
            prayerDate = prayerDate
        ) ?: return@withTransaction null

        val next = readHistoricalDay(
            profileId = profileId,
            prayerDate = prayerDate.plusDays(1)
        ) ?: return@withTransaction null

        // Recovery yang ada saat ini menggunakan
        // lokasi yang sama untuk kedua batas hari.
        if (
            current.locationKey != next.locationKey ||
            current.zone != next.zone ||
            next.subuhMillis <= current.subuhMillis
        ) {
            return@withTransaction null
        }

        current.locationKey
    }

    private suspend fun readHistoricalDay(
        profileId: String,
        prayerDate: LocalDate
    ): HistoricalDay? {

        val schedules = scheduleDao.getByProfileAndDate(
            profileId = profileId,
            prayerDate = prayerDate.toString()
        )

        // Pastikan kelima jadwal tersedia.
        if (schedules.size != PrayerType.entries.size) {
            return null
        }

        val expectedTypes = PrayerType.entries.map {
            it.name
        }

        // Jadwal dari DAO sudah diurutkan berdasarkan waktu.
        if (
            schedules.map { it.prayerType } != expectedTypes
        ) {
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
                schedule.prayerDate == prayerDate.toString() &&
                schedule.locationKey == first.locationKey &&
                schedule.zoneId == first.zoneId &&
                schedule.scheduledAtMillis > 0L &&
                Instant.ofEpochMilli(
                    schedule.scheduledAtMillis
                ).atZone(zone).toLocalDate() == prayerDate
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
            zone = zone,
            subuhMillis = first.scheduledAtMillis
        )
    }

    private fun parseDate(value: String): LocalDate? =
        runCatching {
            LocalDate.parse(value)
        }.getOrNull()

    private data class HistoricalDay(
        val locationKey: String,
        val zone: ZoneId,
        val subuhMillis: Long
    )
}