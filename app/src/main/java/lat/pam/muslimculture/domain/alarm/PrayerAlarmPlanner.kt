package lat.pam.muslimculture.domain.alarm

import lat.pam.muslimculture.data.model.PrayerType
import lat.pam.muslimculture.domain.prayer.PrayerTimeline

internal object PrayerAlarmPlanner {
    fun candidates(
        timeline: PrayerTimeline,
        profileId: String,
        allowPrayer: Boolean,
        allowMandatory: Boolean,
        policy: MandatoryReminderPolicy
    ): List<PrayerAlarmEvent> {
        val days = listOf(timeline.yesterday, timeline.today, timeline.tomorrow)
        val starts = days.flatMap { day ->
            day.prayers.map { prayer ->
                PrayerAlarmEvent(
                    profileId, day.date, prayer.type, AlarmKind.PRAYER_START,
                    prayer.timeMillis, prayer.timeMillis, day.locationKey, day.zoneId
                )
            }
        }
        val result = if (allowPrayer) starts.toMutableList() else mutableListOf()
        if (allowMandatory) {
            for ((index, start) in starts.withIndex()) {
                val deadline = if (start.type == PrayerType.SUBUH) {
                    days.first { it.date == start.date }.sunriseMillis
                } else starts.getOrNull(index + 1)?.prayerMillis
                val due = start.prayerMillis + policy.delayMinutes * 60_000L
                // If the next boundary is not in the timeline, the next refresh
                // will calculate it; never set a reminder outside the window.
                if (deadline != null && due < deadline) {
                    result.add(start.copy(
                        kind = AlarmKind.MANDATORY_CHECK_IN, triggerMillis = due
                    ))
                }
            }
        }
        return result
    }

    fun upcoming(
        candidates: List<PrayerAlarmEvent>,
        nowMillis: Long,
        wasDelivered: (PrayerAlarmEvent) -> Boolean
    ): List<PrayerAlarmEvent> = candidates.filter {
        it.triggerMillis > nowMillis && !wasDelivered(it)
    }.groupBy { it.kind to it.type }.values.map { events ->
        events.minBy { it.triggerMillis }
    }
}
