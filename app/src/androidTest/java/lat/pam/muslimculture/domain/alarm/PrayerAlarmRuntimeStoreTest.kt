package lat.pam.muslimculture.domain.alarm

import android.content.Context
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import lat.pam.muslimculture.R
import lat.pam.muslimculture.data.local.preferences.AlarmMode
import lat.pam.muslimculture.data.model.PrayerType
import org.junit.Assert.*
import org.junit.Test
import org.junit.runner.RunWith
import java.time.LocalDate
import java.util.UUID

@RunWith(AndroidJUnit4::class)
class PrayerAlarmRuntimeStoreTest {
    private val context = InstrumentationRegistry.getInstrumentation().targetContext

    @Test fun planAndDeliveryLedgerSurviveStoreRecreation() {
        val name = "alarm_test_${UUID.randomUUID()}"
        val prefs = context.getSharedPreferences(name, Context.MODE_PRIVATE)
        try {
            val event = PrayerAlarmEvent(
                "profile-a", LocalDate.of(2026, 2, 19), PrayerType.SUBUH,
                AlarmKind.PRAYER_START, 1771450860000L, 1771450860000L,
                "location-a", "Asia/Jakarta"
            )
            val first = PrayerAlarmRuntimeStore(context, prefs)
            first.setActiveProfile(event.profileId)
            assertFalse(first.profilePaused())
            first.pauseProfile()
            assertTrue(PrayerAlarmRuntimeStore(context, prefs).profilePaused())
            first.setActiveProfile(event.profileId)
            assertFalse(first.profilePaused())
            first.setPolicy(event.profileId, MandatoryReminderPolicy(true, 5))
            first.savePlan(listOf(event))
            assertTrue(first.claimDelivery(event))
            // Reopen the persisted data with a new instance; not an OS reboot.
            val reopened = PrayerAlarmRuntimeStore(context, prefs)
            assertEquals(event.profileId, reopened.activeProfile())
            assertEquals(listOf(event), reopened.plan())
            assertEquals(MandatoryReminderPolicy(true, 5), reopened.policy(event.profileId))
            assertTrue(reopened.wasDelivered(event))
            assertFalse(reopened.claimDelivery(event))
            assertFalse(reopened.claimDelivery(event.copy(
                locationKey = "location-b", triggerMillis = event.triggerMillis + 60_000
            )))
            assertTrue(reopened.claimDelivery(event.copy(profileId = "profile-b")))
            assertTrue(reopened.claimDelivery(event.copy(kind = AlarmKind.MANDATORY_CHECK_IN)))
        } finally {
            prefs.edit().clear().commit()
            context.deleteSharedPreferences(name)
        }
    }

    @Test fun bundledAudioResourcesAndChannelModesAreDistinct() {
        // Verify raw audio signatures only, not audible device playback.
        for (id in listOf(R.raw.prayer_adhan, R.raw.prayer_takbir)) {
            val bytes = ByteArray(4)
            context.resources.openRawResource(id).use { input ->
                var pos = 0
                while (pos < bytes.size) {
                    val count = input.read(bytes, pos, bytes.size - pos)
                    assertTrue(count > 0)
                    pos += count
                }
            }
            assertEquals("OggS", String(bytes, Charsets.US_ASCII))
        }
        val channels = AlarmMode.entries.map(PrayerAlarmNotifications::channelId)
        assertEquals(3, channels.distinct().size)
        assertFalse(PrayerAlarmNotifications.MANDATORY_CHANNEL in channels)
    }
}
