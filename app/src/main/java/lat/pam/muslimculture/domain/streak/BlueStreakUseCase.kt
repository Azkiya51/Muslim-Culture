package lat.pam.muslimculture.domain.streak

import androidx.room.withTransaction
import lat.pam.muslimculture.data.local.database.MuslimCultureDatabase
import lat.pam.muslimculture.data.repository.PrayerRepository
import lat.pam.muslimculture.data.repository.StreakRepository

enum class BlueStreakStatus {
    UPDATED,
    UNCHANGED,
    FROZEN,
    HISTORY_MISMATCH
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
        freezeActive: Boolean
    ): BlueStreakResult {

        require(profileId.isNotBlank())

        return database.withTransaction {

            // Mengambil streak yang tersimpan.
            val currentState =
                streakRepository.getState(profileId)

            val previousCount =
                currentState.onTimeBlueStreak

            // Mempertahankan Api Biru selama mode freeze.
            if (freezeActive) {

                return@withTransaction BlueStreakResult(
                    previousCount = previousCount,
                    currentCount = previousCount,
                    status = BlueStreakStatus.FROZEN
                )
            }

            // Mengambil seluruh riwayat check-in pengguna.
            val checkIns =
                prayerRepository.getAllCheckIns(profileId)

            // Menghitung check-in tepat waktu yang unik.
            val calculatedCount =
                BlueStreakCalculator.calculateTotal(
                    profileId = profileId,
                    checkIns = checkIns
                )

            // Melindungi counter apabila riwayat lokal
            // belum lengkap atau tidak konsisten.
            if (calculatedCount < previousCount) {

                return@withTransaction BlueStreakResult(
                    previousCount = previousCount,
                    currentCount = previousCount,
                    status = BlueStreakStatus.HISTORY_MISMATCH
                )
            }

            // Tidak melakukan penulisan database
            // apabila counter tidak berubah.
            if (calculatedCount == previousCount) {

                return@withTransaction BlueStreakResult(
                    previousCount = previousCount,
                    currentCount = previousCount,
                    status = BlueStreakStatus.UNCHANGED
                )
            }

            // Memperbarui Api Biru tanpa mengubah Api Oranye.
            val updatedState =
                streakRepository.updateState(profileId) {
                        state ->

                    state.copy(
                        onTimeBlueStreak = calculatedCount
                    )
                }

            BlueStreakResult(
                previousCount = previousCount,
                currentCount = updatedState.onTimeBlueStreak,
                status = BlueStreakStatus.UPDATED
            )
        }
    }
}