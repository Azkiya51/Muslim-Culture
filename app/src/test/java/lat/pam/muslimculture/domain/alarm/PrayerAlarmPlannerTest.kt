package lat.pam.muslimculture.domain.alarm

import lat.pam.muslimculture.data.model.PrayerType
import lat.pam.muslimculture.data.model.UserLocation
import lat.pam.muslimculture.domain.prayer.PrayerTimeCalculator
import org.junit.Assert.*
import org.junit.Test
import java.time.LocalDate

class PrayerAlarmPlannerTest {
    private val profile = "profile-test"
    private val day = LocalDate.of(2026, 2, 19)
    private val timeline = PrayerTimeCalculator.timeline(
        UserLocation(-6.1667, 106.8167, "Asia/Jakarta"), day
    )

    @Test fun fiveAlarmsRollOverAfterIsya() {
        val now = timeline.today.prayers.last().timeMillis + 60_000
        val all = PrayerAlarmPlanner.candidates(
            timeline, profile, true, false, MandatoryReminderPolicy()
        )
        val upcoming = PrayerAlarmPlanner.upcoming(all, now) { false }
        assertEquals(5, upcoming.size)
        assertEquals(PrayerType.entries.toSet(), upcoming.map { it.type }.toSet())
        assertTrue(upcoming.all {
            it.date == day.plusDays(1) &&
                it.triggerMillis == it.prayerMillis &&
                it.profileId == profile
        })
        assertEquals(5, upcoming.map { it.id }.toSet().size)
    }

    @Test fun mandatoryDisabledOrUdzurDoesNotRemovePrayerStartAlarms() {
        val all = PrayerAlarmPlanner.candidates(
            timeline, profile, true, false, MandatoryReminderPolicy(enabled = true)
        )
        assertTrue(all.isNotEmpty())
        assertTrue(all.all { it.kind == AlarmKind.PRAYER_START })
        val enabled = PrayerAlarmPlanner.candidates(
            timeline, profile, true, true, MandatoryReminderPolicy(enabled = true)
        )
        val mandatory = enabled.filter { it.kind == AlarmKind.MANDATORY_CHECK_IN }
        assertTrue(mandatory.isNotEmpty())
        assertTrue(mandatory.all { it.triggerMillis - it.prayerMillis == 15 * 60_000L })
    }

    @Test fun deliveredLogicalEventDoesNotReappearAfterLocationOrClockChange() {
        val now = timeline.today.prayers.first().timeMillis - 60_000
        val all = PrayerAlarmPlanner.candidates(
            timeline, profile, true, false, MandatoryReminderPolicy()
        )
        val first = PrayerAlarmPlanner.upcoming(all, now) { false }
            .first { it.type == PrayerType.SUBUH }
        val relocated = first.copy(
            locationKey = "other-location",
            prayerMillis = first.prayerMillis + 60_000,
            triggerMillis = first.triggerMillis + 60_000
        )
        assertEquals(first.logicalKey, relocated.logicalKey)
        assertNotEquals(first.id, relocated.id)
        assertNotEquals(first.logicalKey, first.copy(profileId = "other-profile").logicalKey)
        val adjusted = all.filterNot { it.id == first.id } + relocated
        val next = PrayerAlarmPlanner.upcoming(adjusted, now) {
            it.logicalKey == first.logicalKey
        }
        assertEquals(5, next.size)
        assertTrue(next.none { it.logicalKey == first.logicalKey })
        assertEquals(day.plusDays(1), next.first { it.type == PrayerType.SUBUH }.date)
    }

    @Test fun noAllowedChannelsProducesNoCandidates() {
        val all = PrayerAlarmPlanner.candidates(
            timeline, profile, false, false, MandatoryReminderPolicy()
        )
        assertTrue(all.isEmpty())
    }
}
