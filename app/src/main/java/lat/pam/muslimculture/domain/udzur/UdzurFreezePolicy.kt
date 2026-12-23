package lat.pam.muslimculture.domain.udzur

data class UdzurPeriod(
    val startedAtMillis: Long,
    val endedAtMillis: Long? = null
) {

    init {

        require(startedAtMillis > 0L)

        require(
            endedAtMillis == null ||
                    endedAtMillis >= startedAtMillis
        )
    }

    fun contains(timestampMillis: Long): Boolean {

        if (timestampMillis < startedAtMillis) {
            return false
        }

        return endedAtMillis == null ||
                timestampMillis < endedAtMillis
    }

    fun overlaps(
        windowStartMillis: Long,
        windowEndMillis: Long
    ): Boolean {

        require(windowStartMillis > 0L)
        require(windowEndMillis > windowStartMillis)

        // Periode tanpa durasi tidak membekukan hari.
        if (endedAtMillis == startedAtMillis) {
            return false
        }

        val periodEnd =
            endedAtMillis ?: Long.MAX_VALUE

        return startedAtMillis < windowEndMillis &&
                periodEnd > windowStartMillis
    }
}

object UdzurFreezePolicy {

    fun isOrangeDayFrozen(
        periods: Collection<UdzurPeriod>,
        dayStartMillis: Long,
        nextSubuhMillis: Long
    ): Boolean {

        require(dayStartMillis > 0L)
        require(nextSubuhMillis > dayStartMillis)

        // Hari ibadah dibekukan jika bersinggungan
        // dengan periode Udzur.
        return periods.any { period ->

            period.overlaps(
                windowStartMillis = dayStartMillis,
                windowEndMillis = nextSubuhMillis
            )
        }
    }

    fun isBlueCheckInFrozen(
        periods: Collection<UdzurPeriod>,
        checkedInAtMillis: Long
    ): Boolean {

        return periods.any { period ->

            period.contains(checkedInAtMillis)
        }
    }

    fun isModeActiveAt(
        periods: Collection<UdzurPeriod>,
        currentTimeMillis: Long
    ): Boolean {

        return periods.any { period ->

            period.contains(currentTimeMillis)
        }
    }

    fun shouldSendMandatoryReminder(
        notificationsEnabled: Boolean,
        udzurActive: Boolean
    ): Boolean {

        return notificationsEnabled && !udzurActive
    }
}