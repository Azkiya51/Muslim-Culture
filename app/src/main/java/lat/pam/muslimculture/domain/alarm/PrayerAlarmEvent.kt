package lat.pam.muslimculture.domain.alarm

import lat.pam.muslimculture.data.model.PrayerType
import org.json.JSONObject
import java.security.MessageDigest
import java.time.LocalDate

internal enum class AlarmKind { PRAYER_START, MANDATORY_CHECK_IN }

data class MandatoryReminderPolicy(
    val enabled: Boolean = false,
    val delayMinutes: Int = 15
) {
    init {
        require(delayMinutes in 5..30)
    }
}

internal data class PrayerAlarmEvent(
    val profileId: String,
    val date: LocalDate,
    val type: PrayerType,
    val kind: AlarmKind,
    val prayerMillis: Long,
    val triggerMillis: Long,
    val locationKey: String,
    val zoneId: String
) {
    // The logical key is deliberately independent of location and trigger time.
    // Rescheduling the same prayer of the same local day must not alert twice.
    val logicalKey: String
        get() = keyOf(profileId, date.toString(), type.name, kind.name)

    val id: String
        get() = keyOf(logicalKey, locationKey, zoneId, triggerMillis.toString())

    fun toJson() = JSONObject()
        .put("profile", profileId)
        .put("date", date.toString())
        .put("type", type.name)
        .put("kind", kind.name)
        .put("prayer", prayerMillis)
        .put("trigger", triggerMillis)
        .put("locationKey", locationKey)
        .put("zone", zoneId)

    companion object {
        fun fromJson(json: JSONObject) = PrayerAlarmEvent(
            profileId = json.getString("profile"),
            date = LocalDate.parse(json.getString("date")),
            type = PrayerType.valueOf(json.getString("type")),
            kind = AlarmKind.valueOf(json.getString("kind")),
            prayerMillis = json.getLong("prayer"),
            triggerMillis = json.getLong("trigger"),
            locationKey = json.getString("locationKey"),
            zoneId = json.getString("zone")
        )
    }
}

internal fun keyOf(vararg parts: String): String {
    val raw = parts.joinToString("|") { "${it.length}:$it" }
    return MessageDigest.getInstance("SHA-256")
        .digest(raw.toByteArray(Charsets.UTF_8))
        .joinToString("") { "%02x".format(java.util.Locale.ROOT, it.toInt() and 0xff) }
}
