

package lat.pam.muslimculture.ui.home

import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.repeatOnLifecycle
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.collect
import kotlinx.coroutines.flow.retryWhen
import kotlinx.coroutines.withContext
import lat.pam.muslimculture.R
import lat.pam.muslimculture.data.model.UserLocation
import lat.pam.muslimculture.data.model.PrayerType
import lat.pam.muslimculture.data.local.preferences.LocationPreferences
import lat.pam.muslimculture.data.local.database.MuslimCultureDatabase
import lat.pam.muslimculture.data.repository.PrayerRepository
import lat.pam.muslimculture.domain.prayer.PrayerScheduleStore
import lat.pam.muslimculture.domain.prayer.PrayerTimeCalculator
import lat.pam.muslimculture.ui.components.SenjaPanel
import lat.pam.muslimculture.data.local.preferences.PreferencesRepository
import lat.pam.muslimculture.domain.worship.WorshipCoordinator
import lat.pam.muslimculture.domain.prayer.PrayerOccurrence
import lat.pam.muslimculture.domain.checkin.CheckInResult
import lat.pam.muslimculture.ui.checkin.PrayerCheckInDialog
import lat.pam.muslimculture.ui.udzur.UdzurModeToggle
import lat.pam.muslimculture.ui.safar.SafarModeToggle
import lat.pam.muslimculture.ui.safar.JamaCheckInDialog
import lat.pam.muslimculture.domain.safar.JamaPair
import lat.pam.muslimculture.domain.safar.JamaCheckInUseCase
import lat.pam.muslimculture.domain.safar.JamaCheckInResult
import lat.pam.muslimculture.domain.safar.JamaCheckInStatus
import lat.pam.muslimculture.ui.location.LocationPermissionControl
import java.io.IOException
import java.time.Instant
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import java.util.Locale

private val prayerIcons = listOf(
    R.drawable.mc_subuh,
    R.drawable.mc_dzuhur,
    R.drawable.mc_ashar,
    R.drawable.mc_maghrib,
    R.drawable.mc_isya
)

@Composable
fun HomeScreen(
    onSettings: () -> Unit,
    profileId: String? = null
) {
    val context = LocalContext.current
    val cs = MaterialTheme.colorScheme

    val preferences = remember(context) {
        LocationPreferences(context)
    }

    var location by remember {
        mutableStateOf<UserLocation?>(null)
    }

    var loading by remember { mutableStateOf(true) }
    var locationError by remember { mutableStateOf(false) }

    LaunchedEffect(preferences) {
        preferences.savedLocation
            .retryWhen { cause, _ ->
                if (cause is IOException) {
                    loading = false
                    locationError = true
                    delay(3000L)
                    true
                } else false
            }
            .collect {
                location = it
                loading = false
                locationError = false
            }
    }

    var nowMillis by remember {
        mutableLongStateOf(System.currentTimeMillis())
    }

    val lifecycleOwner = LocalLifecycleOwner.current
    var resumeVersion by remember { mutableIntStateOf(0) }

    LaunchedEffect(lifecycleOwner) {
        lifecycleOwner.lifecycle.repeatOnLifecycle(Lifecycle.State.RESUMED) {
            nowMillis = System.currentTimeMillis()
            resumeVersion++
            while (true) {
                nowMillis = System.currentTimeMillis()
                delay(1000L)
            }
        }
    }

    val zone = location?.let {
        ZoneId.of(it.zoneId)
    } ?: ZoneId.systemDefault()

    val today = Instant.ofEpochMilli(nowMillis)
        .atZone(zone)
        .toLocalDate()

    val worship = rememberHomeWorshipState(profileId, today)

    val timeline = remember(
        location?.latitude,
        location?.longitude,
        location?.zoneId,
        today
    ) {
        location?.let {
            runCatching {
                PrayerTimeCalculator.timeline(it, today)
            }.getOrNull()
        }
    }

    val prayerStore = remember(context) {
        PrayerScheduleStore(
            PrayerRepository(
                MuslimCultureDatabase.getInstance(context)
            )
        )
    }

    var retryStorage by remember(profileId, timeline) {
        mutableIntStateOf(0)
    }

    var storageReady by remember(profileId, timeline, resumeVersion, retryStorage) {
        mutableStateOf(false)
    }

    var storageError by remember(profileId, timeline, resumeVersion, retryStorage) {
        mutableStateOf(false)
    }

    LaunchedEffect(profileId, timeline, resumeVersion, retryStorage) {
        val id = profileId ?: return@LaunchedEffect
        val calculated = timeline ?: return@LaunchedEffect

        storageReady = false
        storageError = false

        try {
            withContext(Dispatchers.IO) {
                prayerStore.save(id, calculated)
            }
            storageReady = true
        } catch (e: CancellationException) {
            throw e
        } catch (_: Exception) {
            storageError = true
        }
    }

    var showTomorrow by rememberSaveable {
        mutableStateOf(false)
    }

    var showLocation by rememberSaveable {
        mutableStateOf(false)
    }

    val status = timeline?.statusAt(nowMillis)
    val nextPrayer = status?.next?.schedule
    val activePrayer = status?.active?.schedule
    val activeOccurrence = status?.active
    val activeWorship = rememberHomeWorshipState(profileId, activeOccurrence?.date ?: today)
    val modePreferences = remember(context) { PreferencesRepository(context) }
    val coordinator = remember(context) {
        WorshipCoordinator(
            MuslimCultureDatabase.getInstance(context),
            modePreferences
        )
    }
    var recoveryMessage by remember(profileId, timeline) { mutableStateOf<String?>(null) }
    var retryRecovery by remember(profileId, timeline) { mutableIntStateOf(0) }
    LaunchedEffect(profileId, timeline, resumeVersion, storageReady, retryRecovery, activeOccurrence?.date, activeOccurrence?.schedule?.type) {
        val id = profileId ?: return@LaunchedEffect
        if (!storageReady || timeline == null) return@LaunchedEffect
        try {
            val result = coordinator.refreshStreaks(id, currentZone = zone)
            recoveryMessage = result.recoveryMessage()
        } catch (e: CancellationException) {
            throw e
        } catch (_: Exception) {
            recoveryMessage = "Pembaruan streak gagal. Silakan coba lagi."
        }
    }
    var selected by remember(profileId, timeline, resumeVersion) {
        mutableStateOf<PrayerOccurrence?>(null)
    }

    val canCheckIn = profileId != null && storageReady && !storageError &&
        !activeWorship.isLoading && !activeWorship.hasError &&
        activeOccurrence != null && activeOccurrence.schedule.type !in activeWorship.completedPrayers

    var safarActive by remember(profileId) { mutableStateOf(false) }
    LaunchedEffect(profileId, modePreferences) {
        val id = profileId ?: return@LaunchedEffect
        try {
            modePreferences.observePreferences(id).collect { safarActive = it.isSafarActive }
        } catch (e: CancellationException) {
            throw e
        } catch (_: Exception) {
            safarActive = false
        }
    }
    val jamaPair = when (activeOccurrence?.schedule?.type) {
        PrayerType.DZUHUR, PrayerType.ASHAR -> JamaPair.DZUHUR_ASHAR
        PrayerType.MAGHRIB, PrayerType.ISYA -> JamaPair.MAGHRIB_ISYA
        else -> null
    }
    val jamaUseCase = remember(context, modePreferences) {
        JamaCheckInUseCase(MuslimCultureDatabase.getInstance(context), modePreferences)
    }
    var jamaTarget by remember(profileId, timeline, resumeVersion, safarActive) {
        mutableStateOf<Pair<PrayerOccurrence, JamaPair>?>(null)
    }
    val canJama = safarActive && canCheckIn && jamaPair != null &&
        jamaPair.firstPrayer !in activeWorship.completedPrayers &&
        jamaPair.secondPrayer !in activeWorship.completedPrayers
    val pendingJama = jamaTarget
    if (pendingJama != null && profileId != null && safarActive) {
        val (occurrence, pair) = pendingJama

        fun validateJamaTarget(): JamaCheckInResult? {
            if (!safarActive) {
                return JamaCheckInResult(JamaCheckInStatus.SAFAR_INACTIVE)
            }

            if (!storageReady || storageError) {
                return JamaCheckInResult(JamaCheckInStatus.SCHEDULE_NOT_FOUND)
            }

            val confirmationTime = System.currentTimeMillis()
            val confirmationDate = Instant.ofEpochMilli(confirmationTime)
                .atZone(zone)
                .toLocalDate()

            if (confirmationDate != today) {
                return JamaCheckInResult(JamaCheckInStatus.INVALID_SCHEDULE)
            }

            val current = timeline?.statusAt(confirmationTime)?.active

            if (
                current == null ||
                current.date != occurrence.date ||
                current.locationKey != occurrence.locationKey ||
                current.schedule.type !in setOf(pair.firstPrayer, pair.secondPrayer)
            ) {
                return JamaCheckInResult(JamaCheckInStatus.TOO_LATE)
            }

            return null
        }

        JamaCheckInDialog(
            profileId = profileId,
            prayerDate = occurrence.date,
            pair = pair,
            locationKey = occurrence.locationKey,
            jamaCheckInUseCase = jamaUseCase,
            onDismissRequest = { jamaTarget = null },
            onSuccess = { jamaTarget = null },
            onPreview = {
                validateJamaTarget() ?: coordinator.previewJama(
                    profileId,
                    occurrence.date,
                    pair,
                    occurrence.locationKey
                )
            },
            onExecute = execute@{ expected, first, second ->
                validateJamaTarget()?.let {
                    return@execute it
                }

                val action = coordinator.checkInJama(
                    profileId = profileId,
                    prayerDate = occurrence.date,
                    pair = pair,
                    locationKey = occurrence.locationKey,
                    expectedJamaType = expected,
                    isFirstPrayerCongregation = first,
                    isSecondPrayerCongregation = second,
                    currentZone = zone
                )
                if (action.result.status == JamaCheckInStatus.SUCCESS) {
                    recoveryMessage = action.streakRefresh?.recoveryMessage()
                }
                action.result
            }
        )
    }
    val target = selected
    if (target != null && profileId != null) {
        key(profileId, target) {
            PrayerCheckInDialog(
                prayerType = target.schedule.type,
                prayerDate = target.date,
                onDismissRequest = { selected = null },
                onConfirm = { congregation ->
                    val confirmationTime = System.currentTimeMillis()
                    val confirmationDate = Instant.ofEpochMilli(confirmationTime)
                        .atZone(zone)
                        .toLocalDate()

                    val current = if (
                        storageReady &&
                        !storageError &&
                        confirmationDate == today
                    ) {
                        timeline?.statusAt(confirmationTime)?.active
                    } else {
                        null
                    }
                    if (current != target) {
                        CheckInResult.TOO_LATE
                    } else {
                        val action = coordinator.checkIn(
                            profileId = profileId,
                            prayerDate = target.date,
                            prayerType = target.schedule.type,
                            locationKey = target.locationKey,
                            isCongregation = congregation,
                            currentZone = zone
                        )
                        recoveryMessage = action.streakRefresh?.recoveryMessage()
                        action.result
                    }
                },
                onSuccess = { selected = null }
            )
        }
    }

    val remaining = nextPrayer?.let {
        ((it.timeMillis - nowMillis) / 1000)
            .coerceAtLeast(0L)
    } ?: 0L

    val countdown = String.format(
        Locale.US,
        "%02d:%02d:%02d",
        remaining / 3600,
        (remaining % 3600) / 60,
        remaining % 60
    )

    val schedules = if (showTomorrow) {
        timeline?.tomorrow?.prayers.orEmpty()
    } else {
        timeline?.today?.prayers.orEmpty()
    }

    val visibleDate = if (showTomorrow) {
        today.plusDays(1)
    } else today

    val visibleWorship = rememberHomeWorshipState(profileId, visibleDate)
    val dateFormatter = DateTimeFormatter.ofPattern(
        "EEEE, d MMMM yyyy",
        Locale.forLanguageTag("id-ID")
    )

    LazyColumn(
        modifier = Modifier.fillMaxSize(),
        contentPadding = PaddingValues(
            horizontal = 16.dp,
            vertical = 14.dp
        ),
        verticalArrangement = Arrangement.spacedBy(14.dp)
    ) {
        item {
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Column(Modifier.weight(1f)) {
                    Text(
                        "Assalamu'alaikum",
                        color = cs.onSurfaceVariant,
                        style = MaterialTheme.typography.bodyMedium
                    )

                    Text(
                        "Beranda",
                        style = MaterialTheme.typography.headlineLarge
                    )

                    Text(
                        today.format(dateFormatter),
                        color = cs.onSurfaceVariant,
                        style = MaterialTheme.typography.bodySmall
                    )
                }

                IconButton(onClick = onSettings) {
                    Icon(
                        painterResource(R.drawable.mc_gear),
                        contentDescription = "Pengaturan",
                        tint = cs.primary
                    )
                }
            }
        }

        item {
            SenjaPanel {
                Text(
                    "Lokasi ibadah",
                    style = MaterialTheme.typography.titleMedium
                )

                Text(
                    when {
                        loading -> "Memuat lokasi..."
                        locationError -> "Gagal membaca lokasi"
                        location == null -> "Lokasi belum tersedia"
                        else -> location?.locationName
                            ?: String.format(
                                Locale.US,
                                "%.4f, %.4f",
                                location!!.latitude,
                                location!!.longitude
                            )
                    },
                    color = cs.onSurfaceVariant
                )

                location?.let {
                    Text(
                        it.zoneId,
                        style = MaterialTheme.typography.labelMedium
                    )
                }

                OutlinedButton(
                    onClick = { showLocation = !showLocation }
                ) {
                    Text(
                        if (showLocation) "Tutup pengaturan lokasi"
                        else "Atur lokasi"
                    )
                }

                if (showLocation) {
                    LocationPermissionControl()
                }
            }
        }

        item {
            Box(
                Modifier
                    .fillMaxWidth()
                    .clip(MaterialTheme.shapes.large)
                    .background(Color(0xFF112D40))
            ) {
                Image(
                    painterResource(R.drawable.mc_senja),
                    contentDescription = null,
                    modifier = Modifier.matchParentSize(),
                    contentScale = ContentScale.Crop
                )

                Box(
                    Modifier
                        .matchParentSize()
                        .background(
                            Brush.horizontalGradient(
                                listOf(
                                    Color(0xF5091C2C),
                                    Color(0xC0091C2C),
                                    Color(0x77091C2C)
                                )
                            )
                        )
                )

                Column(
                    Modifier
                        .fillMaxWidth()
                        .padding(18.dp),
                    verticalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    Text(
                        "Shalat berikutnya",
                        color = Color(0xFFF2D39D)
                    )

                    Text(
                        nextPrayer?.type?.displayName
                            ?: "Jadwal belum tersedia",
                        color = Color.White,
                        style = MaterialTheme.typography.headlineSmall
                    )


                    val formattedPrayerTime = nextPrayer?.formattedTime

                    val timeLabel = formattedPrayerTime
                        ?.substringBefore(' ')
                        ?: "--:--"

                    val zoneLabel = formattedPrayerTime
                        ?.substringAfter(' ', "")
                        .orEmpty()

                    Column(
                        verticalArrangement = Arrangement.spacedBy(4.dp)
                    ) {
                        Text(
                            text = timeLabel,
                            color = Color.White,
                            style = MaterialTheme.typography.headlineLarge,
                            fontSize = 44.sp,
                            lineHeight = 52.sp,
                            fontWeight = FontWeight.Bold
                        )

                        if (zoneLabel.isNotBlank()) {
                            Text(
                                text = zoneLabel,
                                color = Color(0xFFDAE5EF),
                                style = MaterialTheme.typography.labelMedium,
                                fontSize = 13.sp,
                                lineHeight = 18.sp,
                                fontWeight = FontWeight.Medium
                            )
                        }
                    }

                    if (nextPrayer != null) {
                        Text(
                            "Dalam $countdown",
                            color = Color(0xFFF2D39D)
                        )
                    }

                    Text(
                        activePrayer?.let {
                            "Waktu aktif: ${it.type.displayName}"
                        } ?: "Tidak ada waktu shalat aktif",
                        color = Color.White,
                        style = MaterialTheme.typography.bodySmall
                    )
                }
            }
        }

        if (profileId != null) {
            item {
                UdzurModeToggle(
                    profileId = profileId,
                    preferencesRepository = modePreferences,
                    currentZone = { if (storageReady && timeline != null) zone else null }
                )
            }
        }
        if (profileId != null) {
            item {
                SafarModeToggle(
                    profileId = profileId,
                    preferencesRepository = modePreferences
                )
            }
        }
        item {
            SenjaPanel {
                Text("Check-in shalat", style = MaterialTheme.typography.titleMedium)
                if (activeOccurrence != null) {
                    Text("${activeOccurrence.schedule.type.displayName} - ${activeOccurrence.date}")
                    when {
                        activeWorship.isLoading -> Text("Memuat data ibadah...")
                        activeWorship.hasError -> Text("Gagal membaca data ibadah.", color = cs.error)
                        activeOccurrence.schedule.type in activeWorship.completedPrayers -> Text("Sudah tercatat")
                        else -> Button(
                            onClick = { selected = activeOccurrence },
                            enabled = canCheckIn,
                            modifier = Modifier.fillMaxWidth()
                        ) { Text("Check-in ${activeOccurrence.schedule.type.displayName}") }
                    }
                } else {
                    Text("Tidak ada waktu shalat aktif.")
                }
                if (safarActive && jamaPair != null && activeOccurrence != null) {
                    OutlinedButton(
                        onClick = { jamaTarget = activeOccurrence to jamaPair },
                        enabled = canJama,
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Text("Jama' ${jamaPair.firstPrayer.displayName} dan ${jamaPair.secondPrayer.displayName}")
                    }
                }
                recoveryMessage?.let { message ->
                    Text(message, color = cs.onSurfaceVariant)
                    TextButton(
                        enabled = storageReady && !storageError,
                        onClick = { retryRecovery++ }
                    ) {
                        Text("Perbarui streak")
                    }
                }
            }
        }
        item {
            Row(
                Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                StreakStatus(
                    "Api Oranye",
                    value = if (worship.isLoading || worship.hasError) "--"
                        else "${worship.orangeStreak} hari",
                    Color(0xFFF97316),
                    Modifier.weight(1f)
                )

                StreakStatus(
                    "Api Biru",
                    value = if (worship.isLoading || worship.hasError) "--"
                        else "${worship.blueStreak} kali",
                    Color(0xFF60A5FA),
                    Modifier.weight(1f)
                )
            }
        }

        item {
            SenjaPanel {
                Text(
                    "Progress ibadah hari ini",
                    style = MaterialTheme.typography.titleMedium
                )

                when {
                    worship.isLoading -> {
                        Text("Memuat data ibadah...")
                    }

                    worship.hasError -> {
                        Text(
                            "Gagal membaca data ibadah.",
                            color = cs.error
                        )
                    }

                    else -> {
                        Text(
                            "${worship.completedCount}/5 shalat",
                            style = MaterialTheme.typography.headlineSmall
                        )

                        LinearProgressIndicator(
                            progress = {
                                worship.completedCount / 5f
                            },
                            modifier = Modifier.fillMaxWidth()
                        )

                        Text(
                            if (worship.completedCount == 5)
                                "Seluruh shalat hari ini tercatat."
                            else
                                "${5 - worship.completedCount} shalat belum tercatat.",
                            color = cs.onSurfaceVariant
                        )
                    }
                }
            }
        }

        item {
            Text(
                "Jadwal shalat",
                style = MaterialTheme.typography.headlineSmall
            )

            Row(
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                FilterChip(
                    selected = !showTomorrow,
                    onClick = { showTomorrow = false },
                    label = { Text("Hari ini") }
                )

                FilterChip(
                    selected = showTomorrow,
                    onClick = { showTomorrow = true },
                    label = { Text("Esok") }
                )
            }

            Text(
                visibleDate.format(dateFormatter),
                color = cs.onSurfaceVariant
            )

            if (timeline != null) {
                when {
                    profileId == null -> {
                        Text("Identitas profil belum tersedia.")
                    }

                    storageError -> {
                        Text(
                            "Gagal menyimpan jadwal.",
                            color = cs.error
                        )
                        TextButton(
                            onClick = { retryStorage++ }
                        ) {
                            Text("Coba lagi")
                        }
                    }

                    !storageReady -> {
                        Text("Menyimpan jadwal...")
                    }
                }

                Text(
                    "Metode kandidat Kemenag",
                    style = MaterialTheme.typography.labelSmall,
                    color = cs.onSurfaceVariant
                )
            }
        }

        if (schedules.isEmpty()) {
            item {
                SenjaPanel {
                    Text(
                        if (location == null)
                            "Atur lokasi untuk melihat jadwal shalat."
                        else
                            "Jadwal gagal dihitung. Periksa lokasi."
                    )
                }
            }
        }

        items(
            schedules,
            key = { it.type.name }
        ) { prayer ->
            SenjaPanel {
                Row(
                    Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Icon(
                        painterResource(
                            prayerIcons[prayer.type.ordinal]
                        ),
                        contentDescription = null,
                        modifier = Modifier.size(27.dp),
                        tint = cs.primary
                    )

                    Spacer(Modifier.width(12.dp))

                    Column(Modifier.weight(1f)) {
                        Text(
                            prayer.type.displayName,
                            style = MaterialTheme.typography.titleMedium
                        )

                        Text(
                            prayer.formattedTime,
                            color = cs.onSurfaceVariant
                        )
                    }

                    visibleWorship.rowStatus(prayer, status, nowMillis)?.let { row ->
                        Text(
                            row.label,
                            color = if (row == PrayerRowStatus.EXPIRED) cs.onSurfaceVariant else cs.primary,
                            style = if (row == PrayerRowStatus.RECORDED) LocalTextStyle.current
                                else MaterialTheme.typography.labelMedium
                        )
                    }
                }
            }
        }

        item {
            Text(
                "Data ibadah tersimpan secara lokal.",
                color = cs.onSurfaceVariant,
                style = MaterialTheme.typography.bodySmall
            )
        }
    }
}

@Composable
private fun StreakStatus(
    title: String,
    value: String,
    tint: Color,
    modifier: Modifier = Modifier
) {
    SenjaPanel(modifier) {
        Icon(
            painterResource(R.drawable.mc_fire),
            contentDescription = null,
            modifier = Modifier.size(25.dp),
            tint = tint
        )

        Text(
            value,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            style = MaterialTheme.typography.headlineSmall
        )

        Text(
            title,
            style = MaterialTheme.typography.labelMedium
        )
    }
}
