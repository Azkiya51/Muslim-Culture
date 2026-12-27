package lat.pam.muslimculture.data.local

import android.content.Context
import androidx.room.Room
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import lat.pam.muslimculture.data.local.database.MuslimCultureDatabase
import org.json.JSONArray
import org.json.JSONObject
import org.junit.Assert.*
import org.junit.Test
import org.junit.runner.RunWith
import java.util.UUID

@RunWith(AndroidJUnit4::class)
class SunriseMigrationTest {

    private val instrumentation =
        InstrumentationRegistry.getInstrumentation()

    private val context = instrumentation.targetContext

    private val schemaPath =
        "lat.pam.muslimculture.data.local.database.MuslimCultureDatabase/1.json"

    private fun createVersionOneDatabase(databaseName: String) {

        val schemaText = runCatching {
            instrumentation.context.assets
                .open(schemaPath)
                .bufferedReader()
                .use { it.readText() }
        }.getOrElse {
            context.assets
                .open(schemaPath)
                .bufferedReader()
                .use { it.readText() }
        }

        val schema = JSONObject(schemaText)
            .getJSONObject("database")

        assertEquals(1, schema.getInt("version"))

        val entities = schema.getJSONArray("entities")

        context.openOrCreateDatabase(
            databaseName,
            Context.MODE_PRIVATE,
            null
        ).use { db ->

            db.beginTransaction()

            try {
                // Membuat tabel berdasarkan schema Room versi 1.
                for (i in 0 until entities.length()) {

                    val entity = entities.getJSONObject(i)
                    val tableName = entity.getString("tableName")

                    val createSql = entity
                        .getString("createSql")
                        .replace("\${TABLE_NAME}", tableName)

                    db.execSQL(createSql)

                    val indices =
                        entity.optJSONArray("indices")
                            ?: JSONArray()

                    for (j in 0 until indices.length()) {

                        val indexSql = indices
                            .getJSONObject(j)
                            .getString("createSql")
                            .replace("\${TABLE_NAME}", tableName)

                        db.execSQL(indexSql)
                    }
                }

                // Membuat informasi identitas schema Room lama.
                val setupQueries =
                    schema.getJSONArray("setupQueries")

                for (i in 0 until setupQueries.length()) {
                    db.execSQL(setupQueries.getString(i))
                }

                db.version = 1

                // Data jadwal shalat sebelum migrasi.
                db.execSQL(
                    """
                    INSERT INTO prayer_schedules (
                        profileId,
                        prayerDate,
                        prayerType,
                        scheduledAtMillis,
                        zoneId,
                        locationKey,
                        calculatedAtMillis
                    ) VALUES (
                        'local',
                        '2026-12-27',
                        'SUBUH',
                        1798320600000,
                        'Asia/Jakarta',
                        'jakarta',
                        1798320600000
                    )
                    """.trimIndent()
                )

                // Data check-in sebelum migrasi.
                db.execSQL(
                    """
                    INSERT INTO prayer_check_ins (
                        profileId,
                        prayerDate,
                        prayerType,
                        scheduledAtMillis,
                        checkedInAtMillis,
                        zoneId,
                        isOnTime,
                        isCongregation,
                        jamaType,
                        updatedAtMillis,
                        isSynced
                    ) VALUES (
                        'local',
                        '2026-12-27',
                        'SUBUH',
                        1798320600000,
                        1798320900000,
                        'Asia/Jakarta',
                        1,
                        0,
                        NULL,
                        1798320900000,
                        0
                    )
                    """.trimIndent()
                )

                // Data streak sebelum migrasi.
                db.execSQL(
                    """
                    INSERT INTO streak_states (
                        profileId,
                        dailyOrangeStreak,
                        onTimeBlueStreak,
                        lastFinalizedPrayerDate,
                        updatedAtMillis,
                        isSynced
                    ) VALUES (
                        'local',
                        5,
                        12,
                        '2026-12-26',
                        1798320900000,
                        0
                    )
                    """.trimIndent()
                )

                db.setTransactionSuccessful()

            } finally {
                db.endTransaction()
            }
        }
    }

    @Test
    fun migrationPreservesExistingData() {

        val databaseName =
            "sunrise-migration-${UUID.randomUUID()}.db"

        try {
            // Membuat database versi 1 dari schema asli.
            createVersionOneDatabase(databaseName)

            // Membuka database menggunakan Room versi terbaru.
            val database = Room.databaseBuilder(
                context,
                MuslimCultureDatabase::class.java,
                databaseName
            )
                .addMigrations(
                    MuslimCultureDatabase.MIGRATION_1_2
                )
                .build()

            try {
                // Membuka database akan menjalankan migrasi Room.
                val db = database.openHelper.writableDatabase

                assertEquals(2, db.version)

                // Memastikan jadwal lama tidak hilang.
                db.query(
                    """
                    SELECT
                        prayerType,
                        scheduledAtMillis,
                        sunriseMillis
                    FROM prayer_schedules
                    WHERE profileId = 'local'
                    """.trimIndent()
                ).use { cursor ->

                    assertTrue(cursor.moveToFirst())
                    assertEquals("SUBUH", cursor.getString(0))
                    assertEquals(
                        1798320600000L,
                        cursor.getLong(1)
                    )

                    assertTrue(cursor.isNull(2))
                }

                // Memastikan check-in lama tidak hilang.
                db.query(
                    """
                    SELECT
                        prayerType,
                        isOnTime,
                        isSynced
                    FROM prayer_check_ins
                    WHERE profileId = 'local'
                    """.trimIndent()
                ).use { cursor ->

                    assertTrue(cursor.moveToFirst())
                    assertEquals("SUBUH", cursor.getString(0))
                    assertEquals(1, cursor.getInt(1))
                    assertEquals(0, cursor.getInt(2))
                }

                // Memastikan kedua streak tidak hilang.
                db.query(
                    """
                    SELECT
                        dailyOrangeStreak,
                        onTimeBlueStreak
                    FROM streak_states
                    WHERE profileId = 'local'
                    """.trimIndent()
                ).use { cursor ->

                    assertTrue(cursor.moveToFirst())
                    assertEquals(5, cursor.getInt(0))
                    assertEquals(12, cursor.getInt(1))
                }

                // Memastikan kolom baru dapat menyimpan data.
                val sunriseMillis = 1798325100000L

                db.execSQL(
                    """
                    UPDATE prayer_schedules
                    SET sunriseMillis = $sunriseMillis
                    WHERE profileId = 'local'
                    AND prayerType = 'SUBUH'
                    """.trimIndent()
                )

                db.query(
                    """
                    SELECT sunriseMillis
                    FROM prayer_schedules
                    WHERE profileId = 'local'
                    AND prayerType = 'SUBUH'
                    """.trimIndent()
                ).use { cursor ->

                    assertTrue(cursor.moveToFirst())
                    assertEquals(
                        sunriseMillis,
                        cursor.getLong(0)
                    )
                }

            } finally {
                database.close()
            }

        } finally {
            // Hanya menghapus database pengujian.
            context.deleteDatabase(databaseName)
        }
    }
}