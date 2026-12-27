
package lat.pam.muslimculture.data.repository

import androidx.room.withTransaction
import lat.pam.muslimculture.data.local.database.MuslimCultureDatabase
import lat.pam.muslimculture.data.local.entity.StreakStateEntity

class StreakRepository(
    private val database: MuslimCultureDatabase
) {
    private val streakDao = database.streakStateDao()

    fun observeState(profileId: String) =
        streakDao.observeState(profileId)

    suspend fun getState(
        profileId: String
    ): StreakStateEntity {
        require(profileId.isNotBlank())

        return streakDao.getState(profileId)
            ?: StreakStateEntity(
                profileId = profileId,
                updatedAtMillis = 0L
            )
    }

    suspend fun updateState(
        profileId: String,
        transform: (StreakStateEntity) -> StreakStateEntity
    ): StreakStateEntity {

        require(profileId.isNotBlank())

        return database.withTransaction {
            val current = getState(profileId)
            val updated = transform(current)

            require(updated.profileId == profileId)
            require(updated.dailyOrangeStreak >= 0)
            require(updated.onTimeBlueStreak >= 0)

            val result = updated.copy(
                updatedAtMillis = System.currentTimeMillis(),
                isSynced = false
            )

            streakDao.upsert(result)

            result
        }
    }

    suspend fun getPendingSync(
        profileId: String
    ): StreakStateEntity? {
        require(profileId.isNotBlank())

        return streakDao.getPendingSync(profileId)
    }

    suspend fun markSyncedIfUnchanged(
        profileId: String,
        uploadedUpdatedAtMillis: Long
    ): Boolean {
        require(profileId.isNotBlank())

        return streakDao.markSyncedIfUnchanged(
            profileId = profileId,
            uploadedUpdatedAtMillis = uploadedUpdatedAtMillis
        ) > 0
    }

    suspend fun restoreStreakFromCloud(
        profileId: String,
        cloudStreak: StreakStateEntity
    ) {
        require(profileId.isNotBlank())
        require(cloudStreak.profileId == profileId) {
            "Profile ID data Cloud tidak sesuai."
        }
        require(cloudStreak.dailyOrangeStreak >= 0)
        require(cloudStreak.onTimeBlueStreak >= 0)
        require(cloudStreak.updatedAtMillis > 0L)

        database.withTransaction {
            val localStreak = streakDao.getState(profileId)

            if (
                localStreak == null ||
                cloudStreak.updatedAtMillis > localStreak.updatedAtMillis
            ) {
                streakDao.upsert(
                    cloudStreak.copy(isSynced = true)
                )
            } else if (
                cloudStreak.updatedAtMillis == localStreak.updatedAtMillis &&
                localStreak.isSynced
            ) {
                streakDao.upsert(
                    cloudStreak.copy(isSynced = true)
                )
            }
        }
    }
}
