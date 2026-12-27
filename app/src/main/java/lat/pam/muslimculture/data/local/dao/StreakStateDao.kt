package lat.pam.muslimculture.data.local.dao

import androidx.room.Dao
import androidx.room.Query
import androidx.room.Upsert
import kotlinx.coroutines.flow.Flow
import lat.pam.muslimculture.data.local.entity.StreakStateEntity

@Dao
interface StreakStateDao {

    @Upsert
    suspend fun upsert(state: StreakStateEntity)

    @Query("""
        SELECT * FROM streak_states
        WHERE profileId = :profileId
        LIMIT 1
    """)
    fun observeState(
        profileId: String
    ): Flow<StreakStateEntity?>

    @Query("""
        SELECT * FROM streak_states
        WHERE profileId = :profileId
        LIMIT 1
    """)
    suspend fun getState(
        profileId: String
    ): StreakStateEntity?

    @Query("""
        SELECT * FROM streak_states
        WHERE profileId = :profileId
        AND isSynced = 0
        LIMIT 1
    """)
    suspend fun getPendingSync(
        profileId: String
    ): StreakStateEntity?

    @Query("""
        SELECT * FROM streak_states
        WHERE isSynced = 0
    """)
    fun observeAllPendingSync(): Flow<List<StreakStateEntity>>

    @Query("""
        UPDATE streak_states
        SET isSynced = 1
        WHERE profileId = :profileId
        AND updatedAtMillis = :uploadedUpdatedAtMillis
        AND isSynced = 0
    """)
    suspend fun markSyncedIfUnchanged(
        profileId: String,
        uploadedUpdatedAtMillis: Long
    ): Int

    @Query("""
        DELETE FROM streak_states
        WHERE profileId = :profileId
    """)
    suspend fun deleteByProfile(
        profileId: String
    ): Int
}