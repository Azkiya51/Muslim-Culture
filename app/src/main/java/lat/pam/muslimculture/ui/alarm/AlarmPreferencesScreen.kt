package lat.pam.muslimculture.ui.alarm

import android.Manifest
import android.content.ActivityNotFoundException
import android.content.Intent
import android.net.Uri
import android.os.Build
import android.provider.Settings
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.flow.collect
import kotlinx.coroutines.launch
import lat.pam.muslimculture.data.local.preferences.AlarmMode
import lat.pam.muslimculture.data.local.preferences.UserPreferences
import lat.pam.muslimculture.domain.alarm.PrayerAlarmCoordinator
import lat.pam.muslimculture.domain.alarm.PrayerAlarmNotifications

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun AlarmPreferencesScreen(onDismiss: () -> Unit) {
    val context = LocalContext.current
    val controller = remember(context) { PrayerAlarmCoordinator.get(context) }
    val profileId by controller.activeProfileId.collectAsState()
    val policy by controller.mandatoryPolicy.collectAsState()
    val status by controller.state.collectAsState()
    val scope = rememberCoroutineScope()

    var preferences by remember(profileId) { mutableStateOf<UserPreferences?>(null) }
    var saving by remember { mutableStateOf(false) }
    var error by remember { mutableStateOf<String?>(null) }

    LaunchedEffect(profileId) {
        try {
            controller.preferences.observePreferences(profileId).collect {
                preferences = it
                error = null
            }
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            preferences = null
            error = "Gagal memuat preferensi. Coba buka kembali."
        }
    }

    fun save(action: suspend () -> Unit) {
        if (saving) return
        saving = true
        error = null
        scope.launch {
            try {
                action()
                controller.refresh()
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                error = "Pengaturan gagal disimpan. Silakan coba kembali."
            } finally {
                saving = false
            }
        }
    }

    fun openSettings(intent: Intent) {
        try {
            context.startActivity(intent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
        } catch (e: ActivityNotFoundException) {
            error = "Pengaturan Android tidak tersedia pada perangkat ini."
        } catch (e: SecurityException) {
            error = "Pengaturan tersebut tidak dapat dibuka."
        }
    }

    val notificationLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.RequestPermission()
    ) {
        scope.launch { controller.refresh() }
    }

    LaunchedEffect(Unit) { controller.refresh() }

    ModalBottomSheet(
        onDismissRequest = onDismiss
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .verticalScroll(rememberScrollState())
                .padding(horizontal = 20.dp)
                .padding(bottom = 24.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            Text("Alarm & notifikasi", style = MaterialTheme.typography.headlineSmall)

            Row(
                Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text("Notifikasi waktu shalat", modifier = Modifier.weight(1f))
                Switch(
                    checked = preferences?.notificationsEnabled == true,
                    enabled = preferences != null && !saving,
                    onCheckedChange = { enabled ->
                        save { controller.preferences.setNotificationsEnabled(profileId, enabled) }
                    }
                )
            }

            Text("Pilihan suara", style = MaterialTheme.typography.titleMedium)
            for ((mode, label) in listOf(
                AlarmMode.ADHAN to "Adzan",
                AlarmMode.TAKBIR to "Takbir singkat",
                AlarmMode.VIBRATION to "Getar saja"
            )) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    RadioButton(
                        selected = preferences?.alarmMode == mode,
                        enabled = preferences != null && !saving,
                        onClick = {
                            save { controller.preferences.setAlarmMode(profileId, mode) }
                        }
                    )
                    Text(label)
                }
            }

            HorizontalDivider()
            Text("Izin Android", style = MaterialTheme.typography.titleMedium)

            Text(if (status.notificationPermission) {
                "Izin notifikasi tersedia."
            } else "Notifikasi diblokir. Jadwal shalat tetap dapat digunakan.")

            if (!status.notificationPermission && Build.VERSION.SDK_INT >= 33) {
                Button(onClick = {
                    notificationLauncher.launch(Manifest.permission.POST_NOTIFICATIONS)
                }) { Text("Izinkan notifikasi") }
            }
            OutlinedButton(onClick = {
                openSettings(Intent(Settings.ACTION_APP_NOTIFICATION_SETTINGS)
                    .putExtra(Settings.EXTRA_APP_PACKAGE, context.packageName))
            }) { Text("Pengaturan notifikasi Android") }

            Text(if (status.exactPermission) {
                "Izin alarm tepat waktu tersedia."
            } else "Alarm perkiraan digunakan jika izin alarm tepat waktu ditolak.")

            if (Build.VERSION.SDK_INT >= 31 && !status.exactPermission) {
                Button(onClick = {
                    openSettings(Intent(
                        Settings.ACTION_REQUEST_SCHEDULE_EXACT_ALARM,
                        Uri.parse("package:${context.packageName}")
                    ))
                }) { Text("Izinkan alarm tepat waktu") }
            }

            val selectedMode = preferences?.alarmMode
            if (selectedMode != null) {
                OutlinedButton(onClick = {
                    openSettings(Intent(Settings.ACTION_CHANNEL_NOTIFICATION_SETTINGS)
                        .putExtra(Settings.EXTRA_APP_PACKAGE, context.packageName)
                        .putExtra(Settings.EXTRA_CHANNEL_ID,
                            PrayerAlarmNotifications.channelId(selectedMode)))
                }) { Text("Atur kanal suara / getar") }
            }
            if (!status.channelAvailable) {
                Text("Kanal pilihan diblokir oleh Android.",
                    color = MaterialTheme.colorScheme.error)
            }
            Text("Volume, mode Jangan Ganggu, kanal dan penghematan baterai Android dapat memengaruhi bunyi serta ketepatan alarm.",
                style = MaterialTheme.typography.bodySmall)

            HorizontalDivider()
            Text("Pengingat wajib absen (MC-13)", style = MaterialTheme.typography.titleMedium)

            Row(
                Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text("Pengingat check-in", modifier = Modifier.weight(1f))
                Switch(
                    checked = policy.enabled,
                    enabled = preferences != null && !saving,
                    onCheckedChange = { enabled ->
                        save { controller.setMandatoryPolicy(policy.copy(enabled = enabled)) }
                    }
                )
            }
            if (policy.enabled) {
                Text("Pengingat setelah masuk waktu shalat")
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    for (minutes in listOf(5, 15, 30)) {
                        FilterChip(
                            selected = policy.delayMinutes == minutes,
                            enabled = !saving,
                            onClick = {
                                save { controller.setMandatoryPolicy(policy.copy(delayMinutes = minutes)) }
                            },
                            label = { Text("$minutes menit") }
                        )
                    }
                }
                Text(if (preferences?.isUdzurActive == true) {
                    "Mode Udzur aktif: pengingat wajib absen dihentikan; notifikasi adzan tetap mengikuti pilihan kamu."
                } else "Pengingat hanya untuk check-in yang belum tercatat dan masih dalam jendela waktu aktif.",
                    style = MaterialTheme.typography.bodySmall)
                OutlinedButton(onClick = {
                    openSettings(Intent(Settings.ACTION_CHANNEL_NOTIFICATION_SETTINGS)
                        .putExtra(Settings.EXTRA_APP_PACKAGE, context.packageName)
                        .putExtra(Settings.EXTRA_CHANNEL_ID, PrayerAlarmNotifications.MANDATORY_CHANNEL))
                }) { Text("Kanal pengingat wajib absen") }
            }

            HorizontalDivider()
            Text("Status penjadwalan", style = MaterialTheme.typography.titleMedium)
            Text(status.message)
            Text("Alarm shalat: ${status.prayerAlarms} · pengingat absen: ${status.mandatoryAlarms}")
            if (status.approximate) {
                Text("Pengiriman dapat terlambat karena pembatasan OS.",
                    color = MaterialTheme.colorScheme.error)
            }
            error?.let { Text(it, color = MaterialTheme.colorScheme.error) }

            OutlinedButton(
                onClick = { save { } },
                enabled = !saving,
                modifier = Modifier.fillMaxWidth()
            ) { Text(if (saving) "Memperbarui..." else "Perbarui jadwal alarm") }

            Text("Audio: adzan — Aishatu98; takbir — Bod lnga klang. Wikimedia Commons, CC0 1.0.",
                style = MaterialTheme.typography.bodySmall)
            TextButton(onClick = onDismiss, modifier = Modifier.align(Alignment.End)) {
                Text("Selesai")
            }
        }
    }
}
