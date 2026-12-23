
package lat.pam.muslimculture.domain.safar

import androidx.room.withTransaction
import kotlinx.coroutines.flow.first
import lat.pam.muslimculture.data.local.database.MuslimCultureDatabase
import lat.pam.muslimculture.data.local.entity.PrayerCheckInEntity
import lat.pam.muslimculture.data.local.entity.PrayerScheduleEntity
import lat.pam.muslimculture.data.local.preferences.PreferencesRepository
import lat.pam.muslimculture.data.repository.PrayerRepository
import lat.pam.muslimculture.domain.streak.BlueStreakCalculator
import java.time.Clock
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneId

enum class JamaCheckInStatus {
    PREVIEW_READY,
    SUCCESS,
    SAFAR_INACTIVE,
    TOO_EARLY,
    TOO_LATE,
    ALREADY_CHECKED_IN,
    SCHEDULE_NOT_FOUND,
    INVALID_SCHEDULE,
    INVALID_INPUT,
    JAMA_TYPE_CHANGED
}

data class JamaCheckInResult(
    val status: JamaCheckInStatus,
    val jamaType: JamaType? = null
)

class JamaCheckInUseCase(
    private val database: MuslimCultureDatabase,
    private val preferencesRepository: PreferencesRepository,
    private val clock: Clock = Clock.systemUTC()
) {

    private val prayerRepository =
        PrayerRepository(database)

    suspend fun preview(
        profileId: String,
        prayerDate: LocalDate,
        pair: JamaPair,
        locationKey: String
    ): JamaCheckInResult {

        return process(
            profileId = profileId,
            prayerDate = prayerDate,
            pair = pair,
            locationKey = locationKey,
            isFirstPrayerCongregation = false,
            isSecondPrayerCongregation = false,
            expectedJamaType = null,
            previewOnly = true
        )
    }

    suspend fun execute(
        profileId: String,
        prayerDate: LocalDate,
        pair: JamaPair,
        locationKey: String,
        isFirstPrayerCongregation: Boolean = false,
        isSecondPrayerCongregation: Boolean = false,
        expectedJamaType: JamaType? = null
    ): JamaCheckInResult {

        return process(
            profileId = profileId,
            prayerDate = prayerDate,
            pair = pair,
            locationKey = locationKey,
            isFirstPrayerCongregation = isFirstPrayerCongregation,
            isSecondPrayerCongregation = isSecondPrayerCongregation,
            expectedJamaType = expectedJamaType,
            previewOnly = false
        )
    }

    private suspend fun process(
        profileId: String,
        prayerDate: LocalDate,
        pair: JamaPair,
        locationKey: String,
        isFirstPrayerCongregation: Boolean,
        isSecondPrayerCongregation: Boolean,
        expectedJamaType: JamaType?,
        previewOnly: Boolean
    ): JamaCheckInResult {

        // Validasi input pengguna.
        if (
            profileId.isBlank() ||
            locationKey.isBlank()
        ) {
            return JamaCheckInResult(
                JamaCheckInStatus.INVALID_INPUT
            )
        }

        // Memastikan Mode Safar aktif.
        val preferences = preferencesRepository
            .observePreferences(profileId)
            .first()

        if (!preferences.isSafarActive) {
            return JamaCheckInResult(
                JamaCheckInStatus.SAFAR_INACTIVE
            )
        }

        val followingDate = runCatching {
            pair.followingPrayerDate(prayerDate)
        }.getOrNull()
            ?: return JamaCheckInResult(
                JamaCheckInStatus.INVALID_INPUT
            )

        // Membaca jadwal dan menyimpan check-in
        // dalam transaksi Room yang sama.
        return database.withTransaction<JamaCheckInResult> {

            val schedules =
                prayerRepository.getSchedules(
                    profileId = profileId,
                    prayerDate = prayerDate.toString(),
                    locationKey = locationKey
                )

            val firstSchedule =
                schedules.firstOrNull {
                    it.prayerType ==
                            pair.firstPrayer.name
                } ?: return@withTransaction JamaCheckInResult(
                JamaCheckInStatus.SCHEDULE_NOT_FOUND
            )

            val secondSchedule =
                schedules.firstOrNull {
                    it.prayerType ==
                            pair.secondPrayer.name
                } ?: return@withTransaction JamaCheckInResult(
                JamaCheckInStatus.SCHEDULE_NOT_FOUND
            )

            // Khusus Maghrib-Isya, mengambil Subuh esok.
            val followingSchedules =
                if (followingDate == prayerDate) {
                    schedules
                } else {
                    prayerRepository.getSchedules(
                        profileId = profileId,
                        prayerDate = followingDate.toString(),
                        locationKey = locationKey
                    )
                }

            val followingSchedule =
                followingSchedules.firstOrNull {
                    it.prayerType ==
                            pair.followingPrayer.name
                } ?: return@withTransaction JamaCheckInResult(
                JamaCheckInStatus.SCHEDULE_NOT_FOUND
            )

            // Memastikan ketiga jadwal berada
            // pada zona waktu yang konsisten.
            if (
                firstSchedule.zoneId !=
                secondSchedule.zoneId ||
                firstSchedule.zoneId !=
                followingSchedule.zoneId
            ) {
                return@withTransaction JamaCheckInResult(
                    JamaCheckInStatus.INVALID_SCHEDULE
                )
            }

            val zone = runCatching {
                ZoneId.of(firstSchedule.zoneId)
            }.getOrNull()
                ?: return@withTransaction JamaCheckInResult(
                JamaCheckInStatus.INVALID_SCHEDULE
            )

            // Memastikan jadwal sesuai tanggal ibadah.
            if (
                !isValidScheduleDate(
                    firstSchedule,
                    prayerDate,
                    zone
                ) ||
                !isValidScheduleDate(
                    secondSchedule,
                    prayerDate,
                    zone
                ) ||
                !isValidScheduleDate(
                    followingSchedule,
                    followingDate,
                    zone
                )
            ) {
                return@withTransaction JamaCheckInResult(
                    JamaCheckInStatus.INVALID_SCHEDULE
                )
            }

            // Waktu check-in aktual saat konfirmasi.
            val currentTime = clock.millis()

            // Deteksi jama' otomatis.
            val detection =
                JamaCheckInValidator.detectJamaType(
                    currentTimeMillis = currentTime,
                    firstPrayerStartMillis =
                        firstSchedule.scheduledAtMillis,
                    secondPrayerStartMillis =
                        secondSchedule.scheduledAtMillis,
                    followingPrayerStartMillis =
                        followingSchedule.scheduledAtMillis
                )

            val jamaType = detection.jamaType
                ?: return@withTransaction JamaCheckInResult(
                    status = when (detection.status) {
                        JamaCheckInValidationResult.TOO_EARLY ->
                            JamaCheckInStatus.TOO_EARLY

                        JamaCheckInValidationResult.TOO_LATE ->
                            JamaCheckInStatus.TOO_LATE

                        JamaCheckInValidationResult.INVALID_SCHEDULE ->
                            JamaCheckInStatus.INVALID_SCHEDULE

                        JamaCheckInValidationResult.INVALID_INPUT,
                        JamaCheckInValidationResult.VALID ->
                            JamaCheckInStatus.INVALID_INPUT
                    }
                )
            if (previewOnly) {

                val firstExists = prayerRepository.findCheckIn(
                    profileId = profileId,
                    prayerDate = prayerDate.toString(),
                    prayerType = pair.firstPrayer.name
                ) != null

                val secondExists = prayerRepository.findCheckIn(
                    profileId = profileId,
                    prayerDate = prayerDate.toString(),
                    prayerType = pair.secondPrayer.name
                ) != null

                if (firstExists || secondExists) {

                    return@withTransaction JamaCheckInResult(
                        JamaCheckInStatus.ALREADY_CHECKED_IN
                    )
                }

                return@withTransaction JamaCheckInResult(
                    status = JamaCheckInStatus.PREVIEW_READY,
                    jamaType = jamaType
                )
            }
            // Jika waktu berubah sejak dialog dibuka,
            // pengguna harus mengonfirmasi jenis yang baru.
            if (
                expectedJamaType != null &&
                expectedJamaType != jamaType
            ) {
                return@withTransaction JamaCheckInResult(
                    status = JamaCheckInStatus.JAMA_TYPE_CHANGED,
                    jamaType = jamaType
                )
            }

            val firstCheckIn = buildCheckIn(
                profileId = profileId,
                prayerDate = prayerDate,
                schedule = firstSchedule,
                currentTime = currentTime,
                jamaType = jamaType,
                isCongregation = isFirstPrayerCongregation
            )

            val secondCheckIn = buildCheckIn(
                profileId = profileId,
                prayerDate = prayerDate,
                schedule = secondSchedule,
                currentTime = currentTime,
                jamaType = jamaType,
                isCongregation = isSecondPrayerCongregation
            )

            // Menyimpan kedua shalat sekaligus.
            // Jika salah satu sudah tercatat,
            // transaksi tidak menambahkan keduanya.
            val saved =
                prayerRepository.recordCheckInsAtomically(
                    listOf(
                        firstCheckIn,
                        secondCheckIn
                    )
                )

            if (saved) {
                JamaCheckInResult(
                    status = JamaCheckInStatus.SUCCESS,
                    jamaType = jamaType
                )
            } else {
                JamaCheckInResult(
                    status = JamaCheckInStatus.ALREADY_CHECKED_IN
                )
            }
        }
    }

    private fun isValidScheduleDate(
        schedule: PrayerScheduleEntity,
        expectedDate: LocalDate,
        zone: ZoneId
    ): Boolean {

        if (schedule.scheduledAtMillis <= 0L) {
            return false
        }

        return runCatching {

            Instant
                .ofEpochMilli(schedule.scheduledAtMillis)
                .atZone(zone)
                .toLocalDate() == expectedDate

        }.getOrDefault(false)
    }

    private fun buildCheckIn(
        profileId: String,
        prayerDate: LocalDate,
        schedule: PrayerScheduleEntity,
        currentTime: Long,
        jamaType: JamaType,
        isCongregation: Boolean
    ): PrayerCheckInEntity {

        // Validasi tepat waktu dilakukan
        // secara individual pada setiap shalat.
        val isOnTime =
            BlueStreakCalculator.isCheckInOnTime(
                adzanTimeMillis =
                    schedule.scheduledAtMillis,
                checkInTimeMillis = currentTime
            )

        return PrayerCheckInEntity(
            profileId = profileId,
            prayerDate = prayerDate.toString(),
            prayerType = schedule.prayerType,
            scheduledAtMillis =
                schedule.scheduledAtMillis,
            checkedInAtMillis = currentTime,
            zoneId = schedule.zoneId,
            isOnTime = isOnTime,
            isCongregation = isCongregation,
            jamaType = jamaType.name,
            updatedAtMillis = currentTime,
            isSynced = false
        )
    }
}
