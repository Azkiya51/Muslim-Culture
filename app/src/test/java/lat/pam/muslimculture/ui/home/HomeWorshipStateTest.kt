package lat.pam.muslimculture.ui.home

import lat.pam.muslimculture.data.model.PrayerSchedule
import lat.pam.muslimculture.data.model.PrayerType
import lat.pam.muslimculture.data.model.UserLocation
import lat.pam.muslimculture.domain.prayer.PrayerTimeCalculator
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test
import java.time.LocalDate

class HomeWorshipStateTest {
    private val timeline = PrayerTimeCalculator.timeline(
        UserLocation(-6.17, 106.82, "Asia/Jakarta"), LocalDate.of(2026, 2, 19)
    )
    private val loaded = HomeWorshipState(isLoading = false)
    private val subuh = timeline.today.prayers.first()
    private val sunrise = timeline.today.sunriseMillis

    private fun label(prayer: PrayerSchedule, now: Long, state: HomeWorshipState = loaded) =
        state.rowStatus(prayer, timeline.statusAt(now), now)

    @Test fun sunriseClosesSubuhAndLeavesDzuhurNext() {
        assertEquals(PrayerRowStatus.ACTIVE, label(subuh, sunrise - 1))
        assertEquals(PrayerRowStatus.EXPIRED, label(subuh, sunrise))
        assertEquals(PrayerRowStatus.NEXT, label(timeline.today.prayers[1], sunrise))
    }

    @Test fun recordedPrayerKeepsItsLabelAtAndAfterWindowEnd() {
        val recorded = loaded.copy(completedPrayers = setOf(PrayerType.SUBUH))
        assertEquals(PrayerRowStatus.RECORDED, label(subuh, subuh.timeMillis, recorded))
        assertEquals(PrayerRowStatus.RECORDED, label(subuh, sunrise, recorded))
    }

    @Test fun unknownLocalDataDoesNotImplyMissedPrayer() {
        assertNull(label(subuh, sunrise, HomeWorshipState()))
        assertNull(label(subuh, sunrise, loaded.copy(hasError = true)))
    }

    @Test fun afterIsyaOnlyTomorrowsSubuhIsNext() {
        val now = timeline.today.prayers.last().timeMillis
        assertEquals(PrayerRowStatus.EXPIRED, label(subuh, now))
        assertEquals(PrayerRowStatus.NEXT, label(timeline.tomorrow.prayers.first(), now))
        assertNull(label(timeline.tomorrow.prayers.last(), now))
    }
}
