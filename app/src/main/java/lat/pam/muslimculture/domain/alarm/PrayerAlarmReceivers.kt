package lat.pam.muslimculture.domain.alarm

import android.app.AlarmManager
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.util.Log
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.launch
import kotlinx.coroutines.withTimeout

class PrayerAlarmReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) {
        val app = context.applicationContext
        val coordinator = PrayerAlarmCoordinator.get(app)
        when (intent.action) {
            PrayerAlarmCoordinator.ACTION_FIRE -> {
                val id = intent.data?.lastPathSegment ?: return
                runAsync { coordinator.deliver(id) }
            }
            PrayerAlarmCoordinator.ACTION_REFRESH ->
                runAsync { coordinator.refresh() }
        }
    }
}

class PrayerAlarmSystemReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) {
        val action = intent.action ?: return
        if (action !in setOf(
                Intent.ACTION_BOOT_COMPLETED, Intent.ACTION_MY_PACKAGE_REPLACED,
                Intent.ACTION_TIME_CHANGED, Intent.ACTION_TIMEZONE_CHANGED,
                AlarmManager.ACTION_SCHEDULE_EXACT_ALARM_PERMISSION_STATE_CHANGED
            )
        ) return
        val app = context.applicationContext
        // A boot/time jump invalidates due-but-undelivered events; never replay
        // missed prayers on a reboot or a manual clock/time-zone change.
        runAsync {
            PrayerAlarmCoordinator.get(app).refresh(
                keepDue = action == AlarmManager.ACTION_SCHEDULE_EXACT_ALARM_PERMISSION_STATE_CHANGED
            )
        }
    }
}

private fun BroadcastReceiver.runAsync(block: suspend () -> Unit) {
    val pending = goAsync()
    CoroutineScope(SupervisorJob() + Dispatchers.IO).launch {
        try {
            withTimeout(8_000L) { block() }
        } catch (e: Exception) {
            Log.w("PrayerAlarm", "Alarm broadcast did not finish normally", e)
        } finally {
            pending.finish()
        }
    }
}
