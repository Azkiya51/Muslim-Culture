package lat.pam.muslimculture

import android.os.Bundle
import android.util.Log
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.lifecycleScope
import androidx.lifecycle.repeatOnLifecycle
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.launch
import lat.pam.muslimculture.domain.alarm.PrayerAlarmCoordinator
import lat.pam.muslimculture.domain.alarm.PrayerAlarmNotifications
import lat.pam.muslimculture.ui.alarm.AlarmPreferencesScreen
import lat.pam.muslimculture.ui.home.HomeScreen

class MainActivity : ComponentActivity() {
    private val alarms by lazy { PrayerAlarmCoordinator.get(this) }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        PrayerAlarmNotifications.createChannels(this)

        lifecycleScope.launch {
            repeatOnLifecycle(Lifecycle.State.STARTED) {
                try {
                    alarms.observeChanges()
                } catch (e: CancellationException) {
                    throw e
                } catch (e: Exception) {
                    Log.w("PrayerAlarm", "Preference observer stopped", e)
                    alarms.refresh()
                }
            }
        }

        setContent {
            var showAlarmSettings by rememberSaveable { mutableStateOf(false) }
            HomeScreen(onOpenAlarmSettings = { showAlarmSettings = true })
            if (showAlarmSettings) {
                AlarmPreferencesScreen(onDismiss = { showAlarmSettings = false })
            }
        }
    }

    override fun onResume() {
        super.onResume()
        // Re-check OS permissions after returning from system settings.
        lifecycleScope.launch { alarms.refresh() }
    }
}
