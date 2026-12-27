package lat.pam.muslimculture.domain.alarm

import lat.pam.muslimculture.data.model.PrayerType
import lat.pam.muslimculture.data.repository.PrayerRepository
import lat.pam.muslimculture.domain.udzur.MandatoryReminderGate
import java.time.LocalDate

/** Final check-in gate; same profile and Room repository as WorshipCoordinator. */
internal class MandatoryReminderEligibility(
    private val gate: MandatoryReminderGate,
    private val repository: PrayerRepository
) {
    suspend fun canSend(profileId: String, date: LocalDate, type: PrayerType): Boolean =
        gate.canSendMandatoryReminder(profileId) &&
            repository.findCheckIn(profileId, date.toString(), type.name) == null
}
