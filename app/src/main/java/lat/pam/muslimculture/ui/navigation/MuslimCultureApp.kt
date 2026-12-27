package lat.pam.muslimculture.ui.navigation
import lat.pam.muslimculture.domain.prayer.PrayerScheduleStore
import lat.pam.muslimculture.domain.prayer.PrayerTimeCalculator
import lat.pam.muslimculture.data.repository.PrayerRepository
import lat.pam.muslimculture.data.local.database.MuslimCultureDatabase
import androidx.compose.runtime.key
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.foundation.layout.Box

import android.content.res.Configuration
import androidx.activity.compose.BackHandler
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.saveable.rememberSaveableStateHolder
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.dp
import lat.pam.muslimculture.R
import lat.pam.muslimculture.core.theme.SenjaTheme
import lat.pam.muslimculture.ui.components.SenjaPanel
import lat.pam.muslimculture.ui.alarm.AlarmPreferencesScreen
import androidx.compose.ui.platform.LocalContext
import lat.pam.muslimculture.domain.alarm.PrayerAlarmCoordinator
import lat.pam.muslimculture.ui.udzur.UdzurModeToggle
import lat.pam.muslimculture.ui.home.HomeScreen
import lat.pam.muslimculture.data.local.preferences.LocationPreferences
import kotlinx.coroutines.flow.first
import java.time.ZoneId
import lat.pam.muslimculture.ui.auth.AuthScreen
import lat.pam.muslimculture.ui.auth.UserUiState

enum class AppRoute(val label: String, val icon: Int = 0) {
    HOME("Beranda", R.drawable.mc_beranda),
    QIBLA("Kiblat", R.drawable.mc_kiblat),
    CIRCLE("Circle", R.drawable.mc_circle),
    STATISTICS("Statistik", R.drawable.mc_statistik),
    SETTINGS("Pengaturan"),
    ALARM("Alarm"),
    AUTH("Masuk")
}

private val tabs = listOf(AppRoute.HOME, AppRoute.QIBLA, AppRoute.CIRCLE, AppRoute.STATISTICS)

@Composable
fun MuslimCultureApp(
    account: UserUiState? = null,
    onAuthenticate: ((String, String, Boolean, (String?) -> Unit) -> Unit)? = null,
    onLogout: () -> Unit = {},
    alarmProfileId: String? = null
) {
    SenjaTheme {
        if (account != null) {
            when {
                !account.isAuthStateKnown -> {
                    Box(
                        modifier = Modifier.fillMaxSize(),
                        contentAlignment = Alignment.Center
                    ) {
                        CircularProgressIndicator()
                    }
                    return@SenjaTheme
                }



                !account.isIdentityReady ||
                    account.profileId == null || (account.currentUser != null && account.profileId != account.currentUser.uid) -> {
                    Box(
                        modifier = Modifier.fillMaxSize(),
                        contentAlignment = Alignment.Center
                    ) {
                        Column(
                            horizontalAlignment = Alignment.CenterHorizontally
                        ) {
                            if (account.errorMessage == null) {
                                CircularProgressIndicator()
                                Text("Menyiapkan akun...")
                            } else {
                                Text(account.errorMessage)
                                TextButton(onClick = onLogout) {
                                    Text("Keluar akun")
                                }
                            }
                        }
                    }
                    return@SenjaTheme
                }
            }
        }

        key(account?.profileId) {
        var tab by rememberSaveable { mutableStateOf(AppRoute.HOME.name) }
        var overlay by rememberSaveable { mutableStateOf<String?>(null) }
        var authFromSettings by rememberSaveable { mutableStateOf(false) }
        val route = AppRoute.valueOf(overlay ?: tab)
        val holder = rememberSaveableStateHolder()
        fun goBack() {
            when {
                route == AppRoute.ALARM || (route == AppRoute.AUTH && authFromSettings) -> overlay = AppRoute.SETTINGS.name
                overlay != null -> overlay = null
                else -> tab = AppRoute.HOME.name
            }
        }
        LaunchedEffect(account?.currentUser?.uid, route) {
            if (route == AppRoute.AUTH && account?.currentUser != null) goBack()
        }
        BackHandler(enabled = route != AppRoute.HOME) {
            if (account?.isAuthenticating != true) goBack()
        }

        Scaffold(
            containerColor = MaterialTheme.colorScheme.background,
            bottomBar = {
                if (overlay == null) SenjaNavigation(AppRoute.valueOf(tab)) { tab = it.name }
            }
        ) { padding ->
            holder.SaveableStateProvider(route.name) {
                Column(Modifier.fillMaxSize().padding(padding).testTag("route_" + route.name)) {
                    if (route == AppRoute.HOME) {
                        HomeScreen(
                            profileId = account?.profileId?.takeIf {
                                account.isIdentityReady == true
                            },
                            onSettings = {
                                overlay = AppRoute.SETTINGS.name
                            }
                        )
                    } else if (route == AppRoute.AUTH && onAuthenticate != null) {
                        AuthScreen(onSubmit = onAuthenticate, onCancel = { goBack() })
                    } else {
                        Column(
                            Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(20.dp),
                            verticalArrangement = Arrangement.spacedBy(16.dp)
                        ) {
                            if (overlay != null) TextButton(onClick = { goBack() }) { Text("Kembali") }
                            Text(route.label, style = MaterialTheme.typography.headlineLarge)
                            when (route) {
                                AppRoute.QIBLA -> SenjaPanel {
                                    Text("Arah kiblat belum tersedia.", style = MaterialTheme.typography.titleMedium)
                                    Text("Menunggu integrasi lokasi dan sensor perangkat.")
                                }
                                AppRoute.CIRCLE -> SenjaPanel {
                                    Text("Circle ibadah", style = MaterialTheme.typography.titleMedium)
                                    Text("Kelompok ibadah akan tersedia setelah integrasi akun.")
                                    if (account?.currentUser == null) {
                                        Button(onClick = { authFromSettings = false; overlay = AppRoute.AUTH.name }) { Text("Masuk") }
                                    } else {
                                        Text("Akun terhubung. Fitur Circle belum tersedia.")
                                    }
                                }
                                AppRoute.STATISTICS -> SenjaPanel {
                                    Text("Riwayat ibadah", style = MaterialTheme.typography.titleMedium)
                                    Text("Kalender bulanan dan statistik akan dihubungkan pada tahap selanjutnya.")
                                }
                                AppRoute.SETTINGS -> SenjaPanel {
                                    Text("Preferensi ibadah", style = MaterialTheme.typography.titleMedium)

                                    val activeProfile = account?.profileId

                                    if (account?.isIdentityReady == true && activeProfile != null) {
                                        val context = LocalContext.current
                                        val alarmController = remember(context) {
                                            PrayerAlarmCoordinator.get(context)
                                        }

                                        key(activeProfile) {
                                            UdzurModeToggle(
                                                profileId = activeProfile,
                                                preferencesRepository = alarmController.preferences,
                                                currentZone = {
                                                    LocationPreferences(context).savedLocation.first()?.let { location ->
                                                        val zone = ZoneId.of(location.zoneId)
                                                        val date = java.time.LocalDate.now(zone)

                                                        kotlinx.coroutines.withContext(kotlinx.coroutines.Dispatchers.IO) {
                                                            val database = MuslimCultureDatabase.getInstance(context)
                                                            val repository = PrayerRepository(database)
                                                            val timeline = PrayerTimeCalculator.timeline(location, date)
                                                            PrayerScheduleStore(repository).save(activeProfile, timeline)
                                                        }

                                                        zone
                                                    }
                                                }
                                            )
                                        }
                                    }
                                    Text("Tampilan mengikuti tema terang atau gelap perangkat.")
                                    OutlinedButton(onClick = { overlay = AppRoute.ALARM.name },
                                        modifier = Modifier.fillMaxWidth()) { Text("Pengaturan alarm") }
                                    if (account?.currentUser != null) {
                                        Text(account.currentUser.email ?: "Pengguna")
                                        OutlinedButton(onClick = onLogout,
                                            modifier = Modifier.fillMaxWidth()) { Text("Keluar akun") }
                                    } else {
                                        OutlinedButton(onClick = { authFromSettings = true; overlay = AppRoute.AUTH.name },
                                            modifier = Modifier.fillMaxWidth()) { Text("Akun / Masuk") }
                                    }
                                    if (account != null) {
                                        if (!account.isIdentityReady) Text(account.errorMessage ?: "Memuat identitas profil...")
                                        if (account.isSyncing) Text("Menyinkronkan data...")
                                        account.syncErrorMessage?.let {
                                            Text("Sinkronisasi gagal: $it", color = MaterialTheme.colorScheme.error)
                                        }
                                    }
                                }
                                AppRoute.ALARM -> {
                                    if (
                                        account?.isIdentityReady == true &&
                                        alarmProfileId != null &&
                                        account.profileId == alarmProfileId
                                    ) {
                                        AlarmPreferencesScreen(
                                            onDismiss = { goBack() }
                                        )
                                    } else {
                                        SenjaPanel {
                                            Text("Menyiapkan pengaturan alarm...")
                                        }
                                    }
                                }
                                AppRoute.AUTH -> SenjaPanel {
                                    Text("Akun Muslim Culture", style = MaterialTheme.typography.titleMedium)
                                    Text("Autentikasi menunggu integrasi Firebase. Tidak ada kredensial yang dikumpulkan.")
                                }
                            }
                        }
                    }
                }
            }
        }
        }
    }
}

@Composable
private fun SenjaNavigation(selectedRoute: AppRoute, onSelect: (AppRoute) -> Unit) {
    Surface(
        modifier = Modifier.navigationBarsPadding().padding(horizontal = 12.dp, vertical = 8.dp),
        color = MaterialTheme.colorScheme.surface,
        shape = MaterialTheme.shapes.large,
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
        shadowElevation = 3.dp
    ) {
        Row(Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()).selectableGroup().padding(5.dp),
            horizontalArrangement = Arrangement.SpaceEvenly) {
            tabs.forEach { tab ->
                val active = tab == selectedRoute
                val tint = if (active) MaterialTheme.colorScheme.onPrimaryContainer
                    else MaterialTheme.colorScheme.onSurfaceVariant
                Surface(
                    modifier = Modifier.widthIn(min = 72.dp),
                    color = if (active) MaterialTheme.colorScheme.primaryContainer
                        else MaterialTheme.colorScheme.surface,
                    shape = MaterialTheme.shapes.medium
                ) {
                    Column(
                        Modifier.selectable(selected = active, role = Role.Tab, onClick = { onSelect(tab) })
                            .testTag("tab_" + tab.name).heightIn(min = 56.dp).padding(horizontal = 9.dp, vertical = 6.dp),
                        horizontalAlignment = Alignment.CenterHorizontally,
                        verticalArrangement = Arrangement.Center
                    ) {
                        Icon(painterResource(tab.icon), contentDescription = null,
                            modifier = Modifier.size(22.dp), tint = tint)
                        Text(tab.label, style = MaterialTheme.typography.labelMedium, color = tint)
                    }
                }
            }
        }
    }
}

@Preview(name = "Senja - terang", widthDp = 390, heightDp = 844, showBackground = true)
@Preview(name = "Senja - gelap", widthDp = 390, heightDp = 844, showBackground = true,
    uiMode = Configuration.UI_MODE_NIGHT_YES)
@Preview(name = "Senja - layar kecil", widthDp = 320, heightDp = 640, fontScale = 1.3f, showBackground = true)
@Composable
private fun AppPreview() { MuslimCultureApp() }
