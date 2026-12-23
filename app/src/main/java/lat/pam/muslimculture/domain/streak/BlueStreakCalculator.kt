package lat.pam.muslimculture.domain.streak

import lat.pam.muslimculture.data.local.entity.PrayerCheckInEntity

object BlueStreakCalculator {

    const val ON_TIME_WINDOW_MILLIS = 30 * 60 * 1000L

    fun isCheckInOnTime(
        adzanTimeMillis: Long,
        checkInTimeMillis: Long
    ): Boolean {

        // Menolak timestamp yang tidak valid.
        if (adzanTimeMillis <= 0L) {
            return false
        }

        // Menolak check-in sebelum waktu adzan.
        if (checkInTimeMillis < adzanTimeMillis) {
            return false
        }

        val difference =
            checkInTimeMillis - adzanTimeMillis

        // Batas tepat waktu: 0 sampai 30 menit.
        return difference in 0L..ON_TIME_WINDOW_MILLIS
    }

    fun calculateTotal(
        profileId: String,
        checkIns: Collection<PrayerCheckInEntity>
    ): Int {

        require(profileId.isNotBlank())

        return checkIns
            .asSequence()

            // Memastikan data berasal dari pengguna yang sama.
            .filter {
                it.profileId == profileId
            }

            // Mencegah check-in yang sama dihitung dua kali.
            .distinctBy {
                Triple(
                    it.profileId,
                    it.prayerDate,
                    it.prayerType
                )
            }

            // Menghitung check-in tepat waktu
            // berdasarkan timestamp sebenarnya.
            .count {
                isCheckInOnTime(
                    adzanTimeMillis =
                        it.scheduledAtMillis,

                    checkInTimeMillis =
                        it.checkedInAtMillis
                )
            }
    }
}