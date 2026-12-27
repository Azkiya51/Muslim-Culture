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

    private val dayWindowResolver =
        OrangeStreakDayWindowResolver(database)

    suspend fun evaluateDay(
        profileId: String,
        prayerDate: LocalDate,
        locationKey: String,
        freezeDay: Boolean,
        dayWindow: OrangeStreakDayWindow? = null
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
                    locationKey = dayWindow?.nextLocationKey
                        ?: locationKey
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

            // Validasi ulang window di dalam transaksi.
            // Jangan gunakan konteks yang sudah berubah.
            val verifiedNextSubuhMillis =
                if (dayWindow == null) {

                    nextSubuhMillis

                } else {

                    val latestWindow =
                        dayWindowResolver.resolve(
                            profileId,
                            prayerDate
                        )

                    val checkInsWithinWindow =
                        checkIns.all { record ->

                            record.checkedInAtMillis >=
                                dayWindow.dayStartMillis &&
                            record.checkedInAtMillis <
                                dayWindow.nextSubuhMillis
                        }

                    if (
                        latestWindow == dayWindow &&
                        dayWindow.currentLocationKey == locationKey &&
                        nextSubuhMillis == dayWindow.nextSubuhMillis &&
                        checkInsWithinWindow
                    ) {

                        nextSubuhMillis

                    } else {

                        null
                    }
                }

            // Evaluasi Api Oranye.
            val evaluation =
                OrangeStreakCalculator.evaluateDay(
                    previousState = previousState,
                    prayerDate = prayerDate,
                    checkedPrayerTypes = checkedPrayerTypes,
                    nextSubuhMillis = verifiedNextSubuhMillis,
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