package lat.pam.muslimculture.domain.udzur

import lat.pam.muslimculture.data.local.database.MuslimCultureDatabase
import lat.pam.muslimculture.data.local.preferences.PreferencesRepository
import lat.pam.muslimculture.domain.streak.BlueStreakResult
import lat.pam.muslimculture.domain.streak.BlueStreakUseCase

class UdzurBlueStreakUseCase(
    database: MuslimCultureDatabase,
    private val preferencesRepository:
    PreferencesRepository
) {

    private val blueStreakUseCase =
        BlueStreakUseCase(database)

    suspend fun recalculate(
        profileId: String
    ): BlueStreakResult {

        require(profileId.isNotBlank())

        // Membaca status dan riwayat Udzur
        // dari DataStore.
        val history =
            preferencesRepository.getUdzurHistory(
                profileId
            )

        // Menghitung Api Biru berdasarkan
        // kebijakan freeze yang tersimpan.
        return blueStreakUseCase.recalculate(
            profileId = profileId,

            freezeActive = history.isActive,

            frozenPeriods = history.periods,

            hasUnknownUdzurHistory =
                history.hasUnknownHistory
        )
    }
}