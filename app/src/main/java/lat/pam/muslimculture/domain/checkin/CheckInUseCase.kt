package lat.pam.muslimculture.domain.checkin

import lat.pam.muslimculture.data.local.entity.PrayerCheckInEntity
import lat.pam.muslimculture.data.model.PrayerType
import lat.pam.muslimculture.data.repository.PrayerRepository
import lat.pam.muslimculture.domain.streak.StreakCalculator
import java.time.Clock
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneId

enum class CheckInResult {
    SUCCESS,
    TOO_EARLY,
    TOO_LATE,
    ALREADY_CHECKED_IN,
    SCHEDULE_NOT_FOUND,
    INVALID_SCHEDULE,
    INVALID_INPUT
}

class CheckInUseCase(
    private val prayerRepository: PrayerRepository,
    private val streakCalculator: StreakCalculator = StreakCalculator(),
    private val clock: Clock = Clock.systemUTC()
) {

    suspend fun execute(
        profileId: String,
        prayerDate: LocalDate,
        prayerType: PrayerType,
        locationKey: String,
        isCongregation: Boolean
    ): CheckInResult {

        if (profileId.isBlank() || locationKey.isBlank()) {
            return CheckInResult.INVALID_INPUT
        }

        // Mengambil jadwal shalat dari database lokal.
        val schedules = prayerRepository.getSchedules(
            profileId = profileId,
            prayerDate = prayerDate.toString(),
            locationKey = locationKey
        )

        val currentSchedule = schedules.firstOrNull {
            it.prayerType == prayerType.name
        } ?: return CheckInResult.SCHEDULE_NOT_FOUND

        // Menentukan shalat berikutnya.
        val nextPrayerType = when (prayerType) {
            PrayerType.SUBUH -> PrayerType.DZUHUR
            PrayerType.DZUHUR -> PrayerType.ASHAR
            PrayerType.ASHAR -> PrayerType.MAGHRIB
            PrayerType.MAGHRIB -> PrayerType.ISYA
            PrayerType.ISYA -> PrayerType.SUBUH
        }

        // Khusus Isya, ambil jadwal Subuh hari berikutnya.
        val nextPrayerDate = if (prayerType == PrayerType.ISYA) {
            prayerDate.plusDays(1)
        } else {
            prayerDate
        }

        val nextSchedules = if (nextPrayerDate == prayerDate) {
            schedules
        } else {
            prayerRepository.getSchedules(
                profileId = profileId,
                prayerDate = nextPrayerDate.toString(),
                locationKey = locationKey
            )
        }

        val nextSchedule = nextSchedules.firstOrNull {
            it.prayerType == nextPrayerType.name
        } ?: return CheckInResult.SCHEDULE_NOT_FOUND

        // Memastikan zona waktu jadwal konsisten.
        if (currentSchedule.zoneId != nextSchedule.zoneId) {
            return CheckInResult.INVALID_SCHEDULE
        }

        val zone = runCatching {
            ZoneId.of(currentSchedule.zoneId)
        }.getOrNull()
            ?: return CheckInResult.INVALID_SCHEDULE

        val currentScheduleDate = Instant
            .ofEpochMilli(currentSchedule.scheduledAtMillis)
            .atZone(zone)
            .toLocalDate()

        val nextScheduleDate = Instant
            .ofEpochMilli(nextSchedule.scheduledAtMillis)
            .atZone(zone)
            .toLocalDate()

        if (
            currentScheduleDate != prayerDate ||
            nextScheduleDate != nextPrayerDate
        ) {
            return CheckInResult.INVALID_SCHEDULE
        }

        // Menentukan batas akhir waktu check-in.
        val endExclusiveMillis = if (
            prayerType == PrayerType.SUBUH
        ) {

            // Subuh berakhir ketika matahari terbit,
            // bukan ketika masuk waktu Dzuhur.
            val sunrise = currentSchedule.sunriseMillis
                ?: return CheckInResult.INVALID_SCHEDULE

            val sunriseDate = Instant
                .ofEpochMilli(sunrise)
                .atZone(zone)
                .toLocalDate()

            if (
                sunrise <= currentSchedule.scheduledAtMillis ||
                sunrise >= nextSchedule.scheduledAtMillis ||
                sunriseDate != prayerDate
            ) {
                return CheckInResult.INVALID_SCHEDULE
            }

            sunrise

        } else {

            // Shalat lainnya tetap menggunakan batas sebelumnya.
            nextSchedule.scheduledAtMillis
        }

// Mengambil waktu check-in aktual.
        val currentTime = clock.millis()

// Melakukan validasi jendela waktu.
        val validation = PrayerCheckInValidator.validate(
            currentTimeMillis = currentTime,
            prayerStartMillis = currentSchedule.scheduledAtMillis,
            nextPrayerStartMillis = endExclusiveMillis
        )

        when (validation) {
            CheckInValidationResult.TOO_EARLY ->
                return CheckInResult.TOO_EARLY

            CheckInValidationResult.TOO_LATE ->
                return CheckInResult.TOO_LATE

            CheckInValidationResult.INVALID_SCHEDULE ->
                return CheckInResult.INVALID_SCHEDULE

            CheckInValidationResult.VALID -> Unit
        }

        // Menentukan apakah check-in termasuk tepat waktu.
        val isOnTime = streakCalculator.isCheckInOnTime(
            adzanTimeMillis = currentSchedule.scheduledAtMillis,
            checkInTimeMillis = currentTime
        )

        // Membentuk data check-in.
        val checkIn = PrayerCheckInEntity(
            profileId = profileId,
            prayerDate = prayerDate.toString(),
            prayerType = prayerType.name,
            scheduledAtMillis = currentSchedule.scheduledAtMillis,
            checkedInAtMillis = currentTime,
            zoneId = currentSchedule.zoneId,
            isOnTime = isOnTime,
            isCongregation = isCongregation,
            jamaType = null,
            updatedAtMillis = currentTime,
            isSynced = false
        )

        // Simpan data dan cegah check-in ganda.
        val saved = prayerRepository.recordCheckIn(checkIn)

        return if (saved) {
            CheckInResult.SUCCESS
        } else {
            CheckInResult.ALREADY_CHECKED_IN
        }
    }
}