package lat.pam.muslimculture.domain.alarm

import android.content.Context
import android.content.SharedPreferences
import org.json.JSONArray

/**
 * Device-only alarm metadata. No raw location coordinates and no audio
 * streaming. Accessed under the coordinator's mutex.
 */
internal class PrayerAlarmRuntimeStore(
    context: Context,
    isolatedPreferences: SharedPreferences? = null
) {
    private val prefs: SharedPreferences = isolatedPreferences ?: context.applicationContext.getSharedPreferences(
        "prayer_alarm_runtime", Context.MODE_PRIVATE
    )

    fun activeProfile(): String =
        prefs.getString("profile", null)?.takeIf { it.isNotBlank() } ?: LOCAL_PROFILE_ID

    fun profilePaused(): Boolean = prefs.getBoolean("profile_paused", false)

    fun pauseProfile() {
        check(prefs.edit().putBoolean("profile_paused", true).commit())
    }

    fun setActiveProfile(profileId: String) {
        check(prefs.edit()
            .putString("profile", profileId)
            .putBoolean("profile_paused", false)
            .commit())
    }

    fun policy(profileId: String) = MandatoryReminderPolicy(
        enabled = prefs.getBoolean("mandatory_enabled_" + keyOf(profileId), false),
        delayMinutes = prefs.getInt("mandatory_delay_" + keyOf(profileId), 15).coerceIn(5, 30)
    )

    fun setPolicy(profileId: String, policy: MandatoryReminderPolicy) {
        check(prefs.edit()
            .putBoolean("mandatory_enabled_" + keyOf(profileId), policy.enabled)
            .putInt("mandatory_delay_" + keyOf(profileId), policy.delayMinutes)
            .commit())
    }

    fun plan(): List<PrayerAlarmEvent> = runCatching {
        val array = JSONArray(prefs.getString("plan", "[]") ?: "[]")
        (0 until array.length()).map {
            PrayerAlarmEvent.fromJson(array.getJSONObject(it))
        }
    }.getOrDefault(emptyList())

    fun savePlan(events: List<PrayerAlarmEvent>) {
        val array = JSONArray()
        events.forEach { array.put(it.toJson()) }
        check(prefs.edit().putString("plan", array.toString()).commit())
    }

    private fun deliveryLedger(): Set<String> =
        prefs.getStringSet("delivered", emptySet())?.toSet().orEmpty()

    private fun deliveryRecord(event: PrayerAlarmEvent): String =
        "${event.date.toEpochDay()}:${event.logicalKey}"

    fun wasDelivered(event: PrayerAlarmEvent): Boolean =
        deliveryRecord(event) in deliveryLedger()

    /**
     * Commit before posting. Prevent repeat delivery even after process death.
     * Retain recent 60 days; clock changes within that period do not duplicate.
     */
    fun claimDelivery(event: PrayerAlarmEvent): Boolean {
        val record = deliveryRecord(event)
        val previous = deliveryLedger()
        if (record in previous) return false
        val cutoff = event.date.minusDays(60).toEpochDay()
        val retained = previous.filter {
            (it.substringBefore(':').toLongOrNull() ?: Long.MIN_VALUE) >= cutoff
        }.toMutableSet()
        retained.add(record)
        return prefs.edit().putStringSet("delivered", retained).commit()
    }

    companion object {
        // Explicit local/offline profile, not a fabricated authenticated user.
        const val LOCAL_PROFILE_ID = "local-device"
    }
}
