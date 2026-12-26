
package lat.pam.muslimculture.data.repository

import androidx.room.withTransaction
import lat.pam.muslimculture.data.local.database.MuslimCultureDatabase
import lat.pam.muslimculture.data.local.entity.PrayerCheckInEntity
import lat.pam.muslimculture.data.local.entity.PrayerScheduleEntity
import lat.pam.muslimculture.data.model.PrayerType
import java.time.LocalDate
import java.time.ZoneId

class PrayerRepository(
    private val database: MuslimCultureDatabase
) {
    private val checkInDao = database.prayerCheckInDao()
    private val scheduleDao = database.prayerScheduleDao()

    private val prayerTypes = PrayerType.entries.map {
        it.name
    }.toSet()

    fun observeCheckIns(
        profileId: String,
        prayerDate: String
    ) = checkInDao.observeByDate(profileId, prayerDate)

    suspend fun getCheckIns(
        profileId: String,
        prayerDate: String
    ) = checkInDao.getByDate(profileId, prayerDate)

    fun observeHistory(
        profileId: String,
        startDate: String,
        endDate: String
    ) = checkInDao.observeHistory(
        profileId,
        startDate,
        endDate
    )

    suspend fun findCheckIn(
        profileId: String,
        prayerDate: String,
        prayerType: String
    ) = checkInDao.findCheckIn(
        profileId,
        prayerDate,
        prayerType
    )

    suspend fun recordCheckIn(
        checkIn: PrayerCheckInEntity
    ): Boolean {
        validateCheckIn(checkIn)

        val result = checkInDao.insert(
            checkIn.copy(
                updatedAtMillis = System.currentTimeMillis(),
                isSynced = false
            )
        )

        return result != -1L
    }

    suspend fun recordCheckInsAtomically(
        checkIns: List<PrayerCheckInEntity>
    ): Boolean {
        require(checkIns.isNotEmpty())

        checkIns.forEach { validateCheckIn(it) }

        val first = checkIns.first()

        require(checkIns.all {
            it.profileId == first.profileId &&
                it.prayerDate == first.prayerDate
        })

        require(
            checkIns.map { it.prayerType }.distinct().size ==
                checkIns.size
        )

        return database.withTransaction {
            for (checkIn in checkIns) {
                val existing = checkInDao.findCheckIn(
                    checkIn.profileId,
                    checkIn.prayerDate,
                    checkIn.prayerType
                )

                if (existing != null) {
                    return@withTransaction false
                }
            }

            val now = System.currentTimeMillis()

            checkInDao.insertBatch(
                checkIns.map {
                    it.copy(
                        updatedAtMillis = now,
                        isSynced = false
                    )
                }
            )

            true
        }
    }

    suspend fun getPendingSync(
        profileId: String
    ) = checkInDao.getPendingSync(profileId)

    suspend fun markCheckInSyncedIfUnchanged(
        checkIn: PrayerCheckInEntity
    ): Boolean {
        require(checkIn.profileId.isNotBlank())

        return checkInDao.markSyncedIfUnchanged(
            profileId = checkIn.profileId,
            prayerDate = checkIn.prayerDate,
            prayerType = checkIn.prayerType,
            uploadedUpdatedAtMillis = checkIn.updatedAtMillis
        ) > 0
    }

    suspend fun restoreCheckInFromCloud(
        profileId: String,
        cloudCheckIn: PrayerCheckInEntity
    ) {
        require(profileId.isNotBlank())
        require(cloudCheckIn.profileId == profileId) {
            "Profile ID data Cloud tidak sesuai."
        }

        validateCheckIn(cloudCheckIn)

        database.withTransaction {
            val localCheckIn = checkInDao.findCheckIn(
                profileId = profileId,
                prayerDate = cloudCheckIn.prayerDate,
                prayerType = cloudCheckIn.prayerType
            )

            if (
                localCheckIn == null ||
                cloudCheckIn.updatedAtMillis > localCheckIn.updatedAtMillis
            ) {
                checkInDao.upsert(
                    cloudCheckIn.copy(isSynced = true)
                )
            } else if (
                cloudCheckIn.updatedAtMillis == localCheckIn.updatedAtMillis &&
                localCheckIn.isSynced
            ) {
                checkInDao.upsert(
                    cloudCheckIn.copy(isSynced = true)
                )
            }
        }
    }

    suspend fun saveSchedules(
        schedules: List<PrayerScheduleEntity>
    ) {
        require(schedules.size == 5)

        val first = schedules.first()

        require(first.profileId.isNotBlank())
        require(first.locationKey.isNotBlank())

        require(
            LocalDate.parse(first.prayerDate).toString() ==
                first.prayerDate
        )

        ZoneId.of(first.zoneId)

        require(
            schedules.map { it.prayerType }.toSet() ==
                prayerTypes
        )

        require(schedules.all {
            it.profileId == first.profileId &&
                it.prayerDate == first.prayerDate &&
                it.locationKey == first.locationKey &&
                it.zoneId == first.zoneId &&
                it.scheduledAtMillis > 0L
        })

        scheduleDao.upsertAll(schedules)
    }

    fun observeSchedules(
        profileId: String,
        prayerDate: String,
        locationKey: String
    ) = scheduleDao.observeByDate(
        profileId,
        prayerDate,
        locationKey
    )

    suspend fun getSchedules(
        profileId: String,
        prayerDate: String,
        locationKey: String
    ) = scheduleDao.getByDate(
        profileId,
        prayerDate,
        locationKey
    )

    private fun validateCheckIn(
        checkIn: PrayerCheckInEntity
    ) {
        require(checkIn.profileId.isNotBlank())

        require(
            LocalDate.parse(checkIn.prayerDate).toString() ==
                checkIn.prayerDate
        )

        require(checkIn.prayerType in prayerTypes)
        require(checkIn.scheduledAtMillis > 0L)
        require(checkIn.checkedInAtMillis > 0L)

        ZoneId.of(checkIn.zoneId)

        require(
            checkIn.jamaType == null ||
                checkIn.jamaType in setOf("TAQDIM", "TAKHIR")
        )
    }

    suspend fun getAllCheckIns(
        profileId: String
    ): List<PrayerCheckInEntity> {
        require(profileId.isNotBlank())

        return checkInDao.getAllByProfile(profileId)
    }
}
