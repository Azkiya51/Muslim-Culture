package lat.pam.muslimculture.domain.streak

import androidx.room.withTransaction
import lat.pam.muslimculture.data.local.database.MuslimCultureDatabase
import lat.pam.muslimculture.data.repository.PrayerRepository
import lat.pam.muslimculture.data.repository.StreakRepository
import lat.pam.muslimculture.domain.udzur.UdzurFreezePolicy
import lat.pam.muslimculture.domain.udzur.UdzurPeriod

enum class BlueStreakStatus {
    UPDATED,
    UNCHANGED,
    FROZEN,
    HISTORY_MISMATCH,
    UNKNOWN_UDZUR_HISTORY
}

data class BlueStreakResult(
    val previousCount: Int,
    val currentCount: Int,
    val status: BlueStreakStatus
)

class BlueStreakUseCase(
    private val database: MuslimCultureDatabase
) {

    private val prayerRepository =
        PrayerRepository(database)

    private val streakRepository =
        StreakRepository(database)

    suspend fun recalculate(
        profileId: String,
        freezeActive: Boolean,
        frozenPeriods: Collection<UdzurPeriod> =
            emptyList(),
        hasUnknownUdzurHistory: Boolean = false
    ): BlueStreakResult {

        require(profileId.isNotBlank())

        return database.withTransaction {

            val currentState =
                streakRepository.getState(profileId)

            val previousCount =
                currentState.onTimeBlueStreak

            // Selama Udzur aktif, counter tidak berubah.
            if (freezeActive) {

                return@withTransaction BlueStreakResult(
                    previousCount = previousCount,
                    currentCount = previousCount,
                    status = BlueStreakStatus.FROZEN
                )
            }

            // Jangan menghitung ulang apabila riwayat
            // periode Udzur belum diketahui.
            if (hasUnknownUdzurHistory) {

                return@withTransaction BlueStreakResult(
                    previousCount = previousCount,
                    currentCount = previousCount,
                    status =
                        BlueStreakStatus.UNKNOWN_UDZUR_HISTORY
                )
            }

            // Mengambil semua riwayat check-in.
            val checkIns =
                prayerRepository.getAllCheckIns(profileId)

            // Check-in selama periode Udzur
            // tidak memperoleh Api Biru.
            val eligibleCheckIns = checkIns.filterNot {
                    checkIn ->

                UdzurFreezePolicy.isBlueCheckInFrozen(
                    periods = frozenPeriods,
                    checkedInAtMillis =
                        checkIn.checkedInAtMillis
                )
            }

            val calculatedCount =
                BlueStreakCalculator.calculateTotal(
                    profileId = profileId,
                    checkIns = eligibleCheckIns
                )

            // Melindungi counter ketika riwayat
            // belum lengkap atau tidak konsisten.
            if (calculatedCount < previousCount) {

                return@withTransaction BlueStreakResult(
                    previousCount = previousCount,
                    currentCount = previousCount,
                    status = BlueStreakStatus.HISTORY_MISMATCH
                )
            }

            // Tidak menulis ulang counter yang sama.
            if (calculatedCount == previousCount) {

                return@withTransaction BlueStreakResult(
                    previousCount = previousCount,
                    currentCount = previousCount,
                    status = BlueStreakStatus.UNCHANGED
                )
            }

            // Hanya memperbarui Api Biru.
            val updatedState =
                streakRepository.updateState(profileId) {
                        state ->

                    state.copy(
                        onTimeBlueStreak = calculatedCount
                    )
                }

            BlueStreakResult(
                previousCount = previousCount,
                currentCount =
                    updatedState.onTimeBlueStreak,
                status = BlueStreakStatus.UPDATED
            )
        }
    }
}