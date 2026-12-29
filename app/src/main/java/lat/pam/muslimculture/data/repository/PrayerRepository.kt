
package lat.pam.muslimculture.data.repository

import androidx.room.withTransaction
import lat.pam.muslimculture.data.local.database.MuslimCultureDatabase
import lat.pam.muslimculture.data.local.entity.PrayerCheckInEntity
import lat.pam.muslimculture.data.local.entity.PrayerScheduleEntity
import lat.pam.muslimculture.data.model.PrayerType
import java.time.LocalDate
import java.time.ZoneId
import java.time.Instant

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
        saveSchedulesInternal(schedules, preserveExistingDay = false)
    }

    /** Save a historical day only if no schedule for that date is stored yet. */
    suspend fun saveSchedulesIfMissing(schedules: List<PrayerScheduleEntity>) {
        saveSchedulesInternal(schedules, preserveExistingDay = true)
    }

    private suspend fun saveSchedulesInternal(
        schedules: List<PrayerScheduleEntity>,
        preserveExistingDay: Boolean
    ) {
        require(schedules.size == 5)

        val first = schedules.first()

        require(first.profileId.isNotBlank())
        require(first.locationKey.isNotBlank())

        val prayerDate = LocalDate.parse(first.prayerDate)
        val zone = ZoneId.of(first.zoneId)

        require(
            prayerDate.toString() == first.prayerDate
        )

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

        // Waktu terbit hanya boleh dimiliki jadwal Subuh.
        require(schedules.all {
            it.prayerType == PrayerType.SUBUH.name ||
                    it.sunriseMillis == null
        }) {
            "Sunrise hanya boleh disimpan pada jadwal Subuh"
        }

        val subuh = schedules.first {
            it.prayerType == PrayerType.SUBUH.name
        }

        val dzuhur = schedules.first {
            it.prayerType == PrayerType.DZUHUR.name
        }

        // Data lama masih dapat memiliki sunrise null.
        subuh.sunriseMillis?.let { sunrise ->

            require(
                sunrise > subuh.scheduledAtMillis
            ) {
                "Waktu terbit harus setelah waktu Subuh"
            }

            require(
                sunrise < dzuhur.scheduledAtMillis
            ) {
                "Waktu terbit harus sebelum waktu Dzuhur"
            }

            val sunriseDate = Instant
                .ofEpochMilli(sunrise)
                .atZone(zone)
                .toLocalDate()

            require(sunriseDate == prayerDate) {
                "Tanggal sunrise tidak sesuai jadwal shalat"
            }
        }

        database.withTransaction {
            if (
                !preserveExistingDay ||
                scheduleDao.countByDate(
                    first.profileId,
                    first.prayerDate
                ) == 0
            ) {
                scheduleDao.upsertAll(schedules)
            }
        }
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
