package lat.pam.muslimculture.data.local.database

import android.content.Context
import androidx.room.Database
import androidx.room.Room
import androidx.room.RoomDatabase
import androidx.room.migration.Migration
import androidx.sqlite.db.SupportSQLiteDatabase
import lat.pam.muslimculture.data.local.dao.PrayerCheckInDao
import lat.pam.muslimculture.data.local.dao.PrayerScheduleDao
import lat.pam.muslimculture.data.local.dao.StreakStateDao
import lat.pam.muslimculture.data.local.entity.PrayerCheckInEntity
import lat.pam.muslimculture.data.local.entity.PrayerScheduleEntity
import lat.pam.muslimculture.data.local.entity.StreakStateEntity

@Database(
    entities = [
        PrayerCheckInEntity::class,
        PrayerScheduleEntity::class,
        StreakStateEntity::class
    ],
    version = 2,
    exportSchema = true
)
abstract class MuslimCultureDatabase : RoomDatabase() {

    abstract fun prayerCheckInDao(): PrayerCheckInDao

    abstract fun prayerScheduleDao(): PrayerScheduleDao

    abstract fun streakStateDao(): StreakStateDao

    companion object {

        val MIGRATION_1_2 = object : Migration(1, 2) {

            override fun migrate(db: SupportSQLiteDatabase) {
                db.execSQL(
                    """
                    ALTER TABLE prayer_schedules
                    ADD COLUMN sunriseMillis INTEGER
                    """.trimIndent()
                )
            }
        }

        @Volatile
        private var INSTANCE: MuslimCultureDatabase? = null

        fun getInstance(context: Context): MuslimCultureDatabase {
            return INSTANCE ?: synchronized(this) {
                INSTANCE ?: Room.databaseBuilder(
                    context.applicationContext,
                    MuslimCultureDatabase::class.java,
                    "muslim_culture.db"
                )
                    .addMigrations(MIGRATION_1_2)
                    .build()
                    .also {
                        INSTANCE = it
                    }
            }
        }
    }
}