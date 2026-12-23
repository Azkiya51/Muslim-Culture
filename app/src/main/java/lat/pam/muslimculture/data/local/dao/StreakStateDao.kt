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
}