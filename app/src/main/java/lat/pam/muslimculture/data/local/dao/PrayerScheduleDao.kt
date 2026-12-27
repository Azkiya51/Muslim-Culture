package lat.pam.muslimculture.data.local.dao

import androidx.room.Dao
import androidx.room.Query
import androidx.room.Upsert
import kotlinx.coroutines.flow.Flow
import lat.pam.muslimculture.data.local.entity.PrayerScheduleEntity

@Dao
interface PrayerScheduleDao {

    @Query("SELECT COUNT(*) FROM prayer_schedules WHERE profileId = :profileId AND prayerDate = :prayerDate")
    suspend fun countByDate(profileId: String, prayerDate: String): Int

    @Upsert
    suspend fun upsertAll(
        schedules: List<PrayerScheduleEntity>
    )

    @Query("""
        SELECT * FROM prayer_schedules
        WHERE profileId = :profileId
        AND prayerDate = :prayerDate
        AND locationKey = :locationKey
        ORDER BY scheduledAtMillis ASC
    """)
    fun observeByDate(
        profileId: String,
        prayerDate: String,
        locationKey: String
    ): Flow<List<PrayerScheduleEntity>>

    @Query("""
        SELECT * FROM prayer_schedules
        WHERE profileId = :profileId
        AND prayerDate = :prayerDate
        AND locationKey = :locationKey
        ORDER BY scheduledAtMillis ASC
    """)
    suspend fun getByDate(
        profileId: String,
        prayerDate: String,
        locationKey: String
    ): List<PrayerScheduleEntity>

    @Query("""
    SELECT * FROM prayer_schedules
    WHERE profileId = :profileId
    AND prayerDate = :prayerDate
    ORDER BY scheduledAtMillis ASC
""")
    suspend fun getByProfileAndDate(
        profileId: String,
        prayerDate: String
    ): List<PrayerScheduleEntity>

    suspend fun getHistoricalDay(
        profileId: String,
        prayerDate: String
    ): List<PrayerScheduleEntity> =
        getByProfileAndDate(profileId, prayerDate)
}