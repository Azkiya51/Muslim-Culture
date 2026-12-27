
package lat.pam.muslimculture.data.local.dao

import androidx.room.Dao
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.Query
import androidx.room.Upsert
import kotlinx.coroutines.flow.Flow
import lat.pam.muslimculture.data.local.entity.PrayerCheckInEntity

@Dao
interface PrayerCheckInDao {

    @Insert(onConflict = OnConflictStrategy.IGNORE)
    suspend fun insert(checkIn: PrayerCheckInEntity): Long

    @Insert(onConflict = OnConflictStrategy.ABORT)
    suspend fun insertBatch(checkIns: List<PrayerCheckInEntity>)

    @Upsert
    suspend fun upsert(checkIn: PrayerCheckInEntity)

    @Query("""
        SELECT * FROM prayer_check_ins
        WHERE profileId = :profileId
        AND prayerDate = :prayerDate
        ORDER BY scheduledAtMillis ASC
    """)
    fun observeByDate(
        profileId: String,
        prayerDate: String
    ): Flow<List<PrayerCheckInEntity>>

    @Query("""
        SELECT * FROM prayer_check_ins
        WHERE profileId = :profileId
        AND prayerDate = :prayerDate
        ORDER BY scheduledAtMillis ASC
    """)
    suspend fun getByDate(
        profileId: String,
        prayerDate: String
    ): List<PrayerCheckInEntity>

    @Query("""
        SELECT * FROM prayer_check_ins
        WHERE profileId = :profileId
        AND prayerDate BETWEEN :startDate AND :endDate
        ORDER BY prayerDate ASC, scheduledAtMillis ASC
    """)
    fun observeHistory(
        profileId: String,
        startDate: String,
        endDate: String
    ): Flow<List<PrayerCheckInEntity>>

    @Query("""
        SELECT * FROM prayer_check_ins
        WHERE profileId = :profileId
        AND prayerDate = :prayerDate
        AND prayerType = :prayerType
        LIMIT 1
    """)
    suspend fun findCheckIn(
        profileId: String,
        prayerDate: String,
        prayerType: String
    ): PrayerCheckInEntity?

    @Query("""
        SELECT * FROM prayer_check_ins
        WHERE profileId = :profileId
        AND isSynced = 0
        ORDER BY updatedAtMillis ASC
    """)
    suspend fun getPendingSync(
        profileId: String
    ): List<PrayerCheckInEntity>

    @Query("""
        SELECT * FROM prayer_check_ins
        WHERE isSynced = 0
        ORDER BY updatedAtMillis ASC
    """)
    fun observeAllPendingSync(): Flow<List<PrayerCheckInEntity>>

    @Query("""
        UPDATE prayer_check_ins
        SET isSynced = 1
        WHERE profileId = :profileId
        AND prayerDate = :prayerDate
        AND prayerType = :prayerType
        AND updatedAtMillis = :uploadedUpdatedAtMillis
        AND isSynced = 0
    """)
    suspend fun markSyncedIfUnchanged(
        profileId: String,
        prayerDate: String,
        prayerType: String,
        uploadedUpdatedAtMillis: Long
    ): Int

    @Query("""
        SELECT * FROM prayer_check_ins
        WHERE profileId = :profileId
        ORDER BY prayerDate ASC, scheduledAtMillis ASC
    """)
    suspend fun getAllByProfile(
        profileId: String
    ): List<PrayerCheckInEntity>

    @Query("""
        DELETE FROM prayer_check_ins
        WHERE profileId = :profileId
    """)
    suspend fun deleteByProfile(
        profileId: String
    ): Int
}
