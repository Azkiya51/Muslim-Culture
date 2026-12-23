package lat.pam.muslimculture.domain.streak

import androidx.room.withTransaction
import lat.pam.muslimculture.data.local.database.MuslimCultureDatabase
import lat.pam.muslimculture.data.model.PrayerType
import lat.pam.muslimculture.data.repository.PrayerRepository
import lat.pam.muslimculture.data.repository.StreakRepository
import java.time.Clock
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneId

class OrangeStreakUseCase(
    private val database: MuslimCultureDatabase,
    private val clock: Clock = Clock.systemUTC()
) {

    private val prayerRepository =
        PrayerRepository(database)

    private val streakRepository =
        StreakRepository(database)

    suspend fun evaluateDay(
        profileId: String,
        prayerDate: LocalDate,
        locationKey: String,
        freezeDay: Boolean
    ): OrangeStreakEvaluation {

        require(profileId.isNotBlank())
        require(locationKey.isNotBlank())

        return database.withTransaction {

            // Mengambil streak yang tersimpan.
            val storedState = streakRepository.getState(
                profileId
            )

            val previousState = OrangeStreakState(
                count = storedState.dailyOrangeStreak,

                lastFinalizedDate =
                    storedState.lastFinalizedPrayerDate
                        ?.let { LocalDate.parse(it) }
            )

            // Mengambil riwayat check-in pada tanggal ibadah.
            val checkIns = prayerRepository.getCheckIns(
                profileId = profileId,
                prayerDate = prayerDate.toString()
            )

            // Mengubah nama jenis shalat menjadi enum.
            val checkedPrayerTypes = checkIns.mapNotNull {
                    checkIn ->

                PrayerType.entries.firstOrNull {
                    it.name == checkIn.prayerType
                }
            }

            // Menentukan akhir hari ibadah dari Subuh esok.
            val tomorrow = prayerDate.plusDays(1)

            val nextDaySchedules =
                prayerRepository.getSchedules(
                    profileId = profileId,
                    prayerDate = tomorrow.toString(),
                    locationKey = locationKey
                )

            val nextSubuh = nextDaySchedules.firstOrNull {
                it.prayerType == PrayerType.SUBUH.name
            }

            // Memastikan waktu Subuh sesuai tanggal dan zona.
            val nextSubuhMillis = nextSubuh?.let { schedule ->

                runCatching {

                    val zone = ZoneId.of(schedule.zoneId)

                    val scheduleDate = Instant
                        .ofEpochMilli(schedule.scheduledAtMillis)
                        .atZone(zone)
                        .toLocalDate()

                    if (scheduleDate == tomorrow) {
                        schedule.scheduledAtMillis
                    } else {
                        null
                    }

                }.getOrNull()
            }

            // Evaluasi Api Oranye.
            val evaluation =
                OrangeStreakCalculator.evaluateDay(
                    previousState = previousState,
                    prayerDate = prayerDate,
                    checkedPrayerTypes = checkedPrayerTypes,
                    nextSubuhMillis = nextSubuhMillis,
                    currentTimeMillis = clock.millis(),
                    freezeDay = freezeDay
                )

            // Hanya simpan jika terjadi finalisasi yang valid.
            when (evaluation.status) {

                OrangeStreakStatus.COMPLETED,
                OrangeStreakStatus.MISSED,
                OrangeStreakStatus.FROZEN -> {

                    streakRepository.updateState(profileId) {
                            currentState ->

                        currentState.copy(

                            dailyOrangeStreak =
                                evaluation.state.count,

                            lastFinalizedPrayerDate =
                                evaluation.state.lastFinalizedDate
                                    ?.toString()
                        )
                    }
                }

                OrangeStreakStatus.WAITING_FOR_DAY_END,
                OrangeStreakStatus.ALREADY_FINALIZED,
                OrangeStreakStatus.PREVIOUS_DAY_PENDING,
                OrangeStreakStatus.INVALID_DAY_WINDOW -> {
                    // Tidak mengubah database.
                }
            }

            evaluation
        }
    }
}