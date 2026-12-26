package lat.pam.muslimculture.ui.home

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import lat.pam.muslimculture.core.theme.*
import lat.pam.muslimculture.data.model.PrayerSchedule
import lat.pam.muslimculture.data.model.PrayerType
import lat.pam.muslimculture.data.model.StreakSummary
import lat.pam.muslimculture.ui.location.LocationPermissionControl
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import lat.pam.muslimculture.data.model.UserLocation
import lat.pam.muslimculture.data.local.preferences.LocationPreferences
import lat.pam.muslimculture.domain.prayer.PrayerTimeCalculator
import lat.pam.muslimculture.domain.prayer.PrayerScheduleStore
import lat.pam.muslimculture.domain.alarm.PrayerAlarmCoordinator
import lat.pam.muslimculture.ui.udzur.UdzurModeToggle
import lat.pam.muslimculture.data.local.database.MuslimCultureDatabase
import lat.pam.muslimculture.data.repository.PrayerRepository
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.time.Instant
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import java.util.Locale
import java.io.IOException
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.collect
import kotlinx.coroutines.flow.retryWhen

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun HomeScreen(
    profileId: String,
    onOpenAlarmSettings: () -> Unit = {}
) {
    var selectedNavIndex by remember { mutableIntStateOf(0) }

    val context = LocalContext.current

    val locationPreferences = remember(context) {
        LocationPreferences(context)
    }

    var savedLocation by remember {
        mutableStateOf<UserLocation?>(null)
    }

    var isReadingLocation by remember {
        mutableStateOf(true)
    }

    var locationReadError by remember {
        mutableStateOf(false)
    }

    LaunchedEffect(locationPreferences) {

        locationPreferences.savedLocation
            .retryWhen { cause, _ ->

                if (cause is IOException) {

                    locationReadError = true
                    isReadingLocation = false

                    delay(3000L)

                    true

                } else {
                    false
                }
            }
            .collect { location ->

                savedLocation = location
                isReadingLocation = false
                locationReadError = false
            }
    }

    var nowMillis by remember {
        mutableLongStateOf(System.currentTimeMillis())
    }

    LaunchedEffect(Unit) {

        while (true) {
            nowMillis = System.currentTimeMillis()
            delay(1000L)
        }
    }

    val zone = savedLocation?.let {
        ZoneId.of(it.zoneId)
    } ?: ZoneId.systemDefault()

    val localDate = Instant.ofEpochMilli(nowMillis)
        .atZone(zone)
        .toLocalDate()

    var streak by remember(profileId) {
        mutableStateOf(
            StreakSummary(
                dailyOrangeStreak = 14,
                onTimeBlueStreak = 9,
                isUdzurActive = false,
                isSafarActive = false
            )
        )
    }

    // MC-13 and the alarm gate use the same persistent device/profile setting.
    val alarmController = remember(context) { PrayerAlarmCoordinator.get(context) }
    LaunchedEffect(profileId) {
        try {
            alarmController.preferences.observePreferences(profileId).collect { prefs ->
                if (streak.isUdzurActive != prefs.isUdzurActive) {
                    streak = streak.copy(isUdzurActive = prefs.isUdzurActive)
                }
            }
        } catch (e: CancellationException) {
            throw e
        } catch (_: Exception) {
            // UdzurModeToggle presents its own storage error.
        }
    }

    // Calculate once per location/date; ticking the countdown does not recalculate.
    val scheduleResult = remember(
        savedLocation?.latitude,
        savedLocation?.longitude,
        savedLocation?.zoneId,
        localDate
    ) {
        savedLocation?.let { location ->
            runCatching {
                PrayerTimeCalculator.timeline(location, localDate)
            }
        }
    }
    val timeline = scheduleResult?.getOrNull()
    val prayerStore = remember(context) {
        PrayerScheduleStore(
            PrayerRepository(MuslimCultureDatabase.getInstance(context))
        )
    }
    var scheduleStorageError by remember(profileId, timeline) {
        mutableStateOf(false)
    }
    var scheduleStorageReady by remember(profileId, timeline) {
        mutableStateOf(false)
    }
    var retryStorage by remember(profileId, timeline) { mutableIntStateOf(0) }
    LaunchedEffect(profileId, timeline, retryStorage) {
        val calculated = timeline ?: return@LaunchedEffect
        scheduleStorageError = false
        scheduleStorageReady = false
        try {
            withContext(Dispatchers.IO) {
                prayerStore.save(profileId, calculated)
            }
            scheduleStorageReady = true
        } catch (e: CancellationException) {
            throw e
        } catch (_: Exception) {
            scheduleStorageError = true
        }
    }
    var showTomorrow by rememberSaveable { mutableStateOf(false) }

    // Preserve the existing demo check-in state by local date and prayer type.
    // Persistent check-in/streak integration remains with the team's use cases.
    var localCheckIns by remember(profileId) {
        mutableStateOf<Map<Pair<java.time.LocalDate, PrayerType>, PrayerSchedule>>(emptyMap())
    }
    val schedules = timeline?.today?.prayers.orEmpty().map { prayer ->
        val checkIn = localCheckIns[localDate to prayer.type]
        if (checkIn == null) prayer else prayer.copy(
            isCheckedIn = checkIn.isCheckedIn,
            isOnTime = checkIn.isOnTime,
            isCongregation = checkIn.isCongregation,
            isJama = checkIn.isJama
        )
    }
    val visibleSchedules = if (showTomorrow) {
        timeline?.tomorrow?.prayers.orEmpty()
    } else {
        schedules
    }
    val visibleDate = if (showTomorrow) localDate.plusDays(1) else localDate

    var selectedPrayerForCheckIn by remember(profileId, timeline?.locationKey) {
        mutableStateOf<PrayerSchedule?>(null)
    }
    var isBerjamaahSelected by remember { mutableStateOf(true) }
    var isJamaSafarChecked by remember { mutableStateOf(false) }

    val completedCount = schedules.count { it.isCheckedIn }
    val prayerStatus = timeline?.statusAt(nowMillis)
    val nextOccurrence = prayerStatus?.next
    val nextPrayer = nextOccurrence?.schedule
    val activeOccurrence = prayerStatus?.active
    val checkInPrayer = activeOccurrence?.let { occurrence ->
        val key = occurrence.date to occurrence.schedule.type
        if (localCheckIns[key]?.isCheckedIn == true) null else occurrence.schedule
    }
    LaunchedEffect(checkInPrayer?.timeMillis) {
        if (selectedPrayerForCheckIn?.timeMillis != checkInPrayer?.timeMillis) {
            selectedPrayerForCheckIn = null
        }
    }
    val remainingSeconds = nextPrayer?.let {
        ((it.timeMillis - nowMillis) / 1000)
            .coerceAtLeast(0L)
    } ?: 0L

    val countdown = String.format(
        Locale.US,
        "%02d:%02d:%02d",
        remainingSeconds / 3600,
        (remainingSeconds % 3600) / 60,
        remainingSeconds % 60
    )

    Scaffold(
        containerColor = Color(0xFFF8FAFC),
        bottomBar = {
            NavigationBar(
                containerColor = PureWhite,
                tonalElevation = 8.dp
            ) {
                val navLabels = listOf("Beranda", "Kiblat", "Circle", "Statistik")
                navLabels.forEachIndexed { index, title ->
                    val selected = selectedNavIndex == index
                    NavigationBarItem(
                        selected = selected,
                        onClick = { selectedNavIndex = index },
                        icon = {
                            NavVectorIcon(
                                index = index,
                                tint = if (selected) RoyalBluePrimary else MutedSlateText
                            )
                        },
                        label = {
                            Text(
                                text = title,
                                fontSize = 11.sp,
                                fontWeight = if (selected) FontWeight.Bold else FontWeight.Normal,
                                color = if (selected) RoyalBluePrimary else MutedSlateText
                            )
                        },
                        colors = NavigationBarItemDefaults.colors(
                            indicatorColor = LightSkyCard
                        )
                    )
                }
            }
        }
    ) { padding ->
        LazyColumn(
            modifier = Modifier
                .fillMaxSize()
                .padding(padding)
                .padding(horizontal = 16.dp),
            verticalArrangement = Arrangement.spacedBy(14.dp)
        ) {
            item {
                Spacer(modifier = Modifier.height(6.dp))
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Column {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            LocationPinIcon(tint = RoyalBluePrimary)
                            Spacer(modifier = Modifier.width(6.dp))
                            Text(
                                text = when {

                                    isReadingLocation ->
                                        "Memuat lokasi..."

                                    savedLocation != null ->
                                        savedLocation?.locationName
                                            ?: String.format(
                                                Locale.US,
                                                "%.4f, %.4f",
                                                savedLocation!!.latitude,
                                                savedLocation!!.longitude
                                            )

                                    locationReadError ->
                                        "Gagal memuat lokasi"

                                    else ->
                                        "Lokasi belum tersedia"
                                },
                                fontSize = 17.sp,
                                fontWeight = FontWeight.Bold,
                                color = DeepNavyText
                            )
                        }
                        Text(
                            text = localDate.format(
                                DateTimeFormatter.ofPattern(
                                    "d MMMM yyyy",
                                    Locale.forLanguageTag("id-ID")
                                )
                            ),
                            fontSize = 12.sp,
                            color = MutedSlateText,
                            modifier = Modifier.padding(start = 22.dp)
                        )
                    }

                    Surface(
                        shape = RoundedCornerShape(12.dp),
                        color = SoftIceBlue,
                        modifier = Modifier.size(40.dp)
                            .semantics { contentDescription = "Pengaturan alarm" }
                            .clickable(onClick = onOpenAlarmSettings)
                    ) {
                        Box(contentAlignment = Alignment.Center) {
                            BellVectorIcon(tint = RoyalBluePrimary)
                        }
                    }
                }

                Spacer(modifier = Modifier.height(10.dp))

                LocationPermissionControl()

                Spacer(modifier = Modifier.height(10.dp))

                UdzurModeToggle(
                    profileId = profileId,
                    preferencesRepository = alarmController.preferences
                )

                Spacer(modifier = Modifier.height(10.dp))

                Row(
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    FilterChip(
                        selected = streak.isSafarActive,
                        onClick = { streak = streak.copy(isSafarActive = !streak.isSafarActive) },
                        label = {
                            Text(
                                text = "✈ Mode Safar",
                                fontSize = 12.sp,
                                fontWeight = FontWeight.Medium
                            )
                        },
                        shape = RoundedCornerShape(50),
                        colors = FilterChipDefaults.filterChipColors(
                            containerColor = PureWhite,
                            selectedContainerColor = LightSkyCard,
                            labelColor = DeepNavyText,
                            selectedLabelColor = RoyalBluePrimary
                        )
                    )
                }
            }

            item {
                Card(
                    shape = RoundedCornerShape(22.dp),
                    elevation = CardDefaults.cardElevation(defaultElevation = 4.dp),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Column(
                        modifier = Modifier
                            .background(
                                Brush.linearGradient(
                                    listOf(Color(0xFF1E40AF), Color(0xFF0284C7))
                                )
                            )
                            .padding(18.dp)
                    ) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Text(
                                text = "🕒 Shalat Berikutnya",
                                color = LightSkyCard,
                                fontSize = 12.sp
                            )

                            Surface(
                                color = Color.White.copy(alpha = 0.18f),
                                shape = RoundedCornerShape(8.dp)
                            ) {
                                Text(
                                    text = nextPrayer?.formattedTime ?: "--:--",
                                    color = PureWhite,
                                    fontSize = 12.sp,
                                    fontWeight = FontWeight.SemiBold,
                                    modifier = Modifier.padding(horizontal = 8.dp, vertical = 3.dp)
                                )
                            }
                        }

                        Spacer(modifier = Modifier.height(6.dp))

                        Text(
                            text = when {

                                savedLocation == null ->
                                    "Atur lokasi terlebih dahulu"

                                schedules.isEmpty() ->
                                    "Jadwal belum tersedia"

                                nextPrayer == null ->
                                    "Jadwal berikutnya belum tersedia"

                                nextOccurrence?.date == localDate.plusDays(1) ->
                                    "${nextPrayer.type.displayName} besok dalam $countdown"

                                else ->
                                    "${nextPrayer.type.displayName} dalam $countdown"
                            },
                            color = PureWhite,
                            fontSize = 23.sp,
                            fontWeight = FontWeight.Bold
                        )

                        Spacer(modifier = Modifier.height(4.dp))

                        Text(
                            text = when {
                                timeline == null -> "Jadwal aktif belum tersedia."
                                activeOccurrence == null -> "Tidak ada waktu shalat aktif."
                                activeOccurrence.date < localDate ->
                                    "Waktu aktif: ${activeOccurrence.schedule.type.displayName} (kemarin)"
                                else -> "Waktu aktif: ${activeOccurrence.schedule.type.displayName}"
                            },
                            color = LightSkyCard.copy(alpha = 0.9f),
                            fontSize = 11.5.sp,
                            lineHeight = 16.sp
                        )

                        Spacer(modifier = Modifier.height(16.dp))

                        Button(
                            enabled = checkInPrayer != null,

                            onClick = {
                                selectedPrayerForCheckIn = checkInPrayer
                            },
                            colors = ButtonDefaults.buttonColors(
                                containerColor = PureWhite,
                                contentColor = RoyalBluePrimary
                            ),
                            shape = RoundedCornerShape(14.dp),
                            contentPadding = PaddingValues(vertical = 12.dp),
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            CheckBadgeIcon(tint = RoyalBluePrimary)
                            Spacer(modifier = Modifier.width(8.dp))
                            Text(
                                text = "Check-in Shalat Sekarang",
                                fontWeight = FontWeight.Bold,
                                fontSize = 14.sp
                            )
                        }
                    }
                }
            }

            item {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(12.dp)
                ) {
                    MockupStreakCard(
                        tag = "Harian",
                        days = "${streak.dailyOrangeStreak} Hari",
                        subtitle = "Streak Harian",
                        flameColor = if (streak.isUdzurActive) FlameFrozenUdzur else FlameOrange,
                        badgeBg = if (streak.isUdzurActive) SoftIceBlue else Color(0xFFFFF7ED),
                        modifier = Modifier.weight(1f)
                    )
                    MockupStreakCard(
                        tag = "On-Time",
                        days = "${streak.onTimeBlueStreak} Hari",
                        subtitle = "Awal Waktu",
                        flameColor = if (streak.isUdzurActive) FlameFrozenUdzur else FlameBlue,
                        badgeBg = SoftIceBlue,
                        modifier = Modifier.weight(1f)
                    )
                }
            }

            item {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text(
                        text = if (showTomorrow) "Jadwal Shalat Esok" else "Jadwal Shalat Hari Ini",
                        fontSize = 15.sp,
                        fontWeight = FontWeight.Bold,
                        color = DeepNavyText
                    )
                    Surface(
                        color = LightSkyCard,
                        shape = RoundedCornerShape(50)
                    ) {
                        Text(
                            text = if (showTomorrow) "${visibleSchedules.size} waktu" else "$completedCount/5 Selesai",
                            fontSize = 11.sp,
                            fontWeight = FontWeight.SemiBold,
                            color = RoyalBluePrimary,
                            modifier = Modifier.padding(horizontal = 10.dp, vertical = 4.dp)
                        )
                    }
                }
            }

            item {
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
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
                    text = visibleDate.format(
                        DateTimeFormatter.ofPattern("EEEE, d MMMM yyyy", Locale.forLanguageTag("id-ID"))
                    ),
                    color = MutedSlateText,
                    fontSize = 12.sp
                )
                if (timeline != null) {
                    if (scheduleStorageError) {
                        Text(
                            text = "Jadwal dihitung, tetapi gagal disimpan secara lokal.",
                            color = MaterialTheme.colorScheme.error,
                            fontSize = 12.sp
                        )
                        TextButton(onClick = { retryStorage++ }) {
                            Text("Coba simpan kembali")
                        }
                    } else if (!scheduleStorageReady) {
                        Text("Menyimpan jadwal...", fontSize = 12.sp)
                    }
                    Text(
                        text = "Metode kandidat Kemenag · menunggu validasi tim",
                        color = MutedSlateText,
                        fontSize = 11.sp
                    )
                }
            }

            if (visibleSchedules.isEmpty()) {

                item {

                    Text(
                        text = if (savedLocation == null) {
                            "Atur lokasi untuk menampilkan jadwal shalat."
                        } else {
                            "Jadwal tidak dapat dihitung. Periksa koordinat, zona waktu, atau parameter metode."
                        },
                        color = MutedSlateText,
                        fontSize = 13.sp
                    )
                }
            }

            items(visibleSchedules) { item ->
                val isCurrentNext = item.timeMillis == nextPrayer?.timeMillis
                MockupPrayerRow(
                    schedule = item,
                    isHighlighted = isCurrentNext,
                    onRowClick = {
                        if (!showTomorrow && item.timeMillis == checkInPrayer?.timeMillis && !item.isCheckedIn) {
                            selectedPrayerForCheckIn = item
                        }
                    }
                )
            }

            item { Spacer(modifier = Modifier.height(12.dp)) }
        }
    }

    selectedPrayerForCheckIn?.let { target ->
        ModalBottomSheet(
            onDismissRequest = { selectedPrayerForCheckIn = null },
            containerColor = PureWhite,
            shape = RoundedCornerShape(topStart = 24.dp, topEnd = 24.dp)
        ) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 20.dp)
                    .padding(bottom = 28.dp),
                verticalArrangement = Arrangement.spacedBy(14.dp)
            ) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Column {
                        Text(
                            text = "Check-in Shalat ${target.type.displayName}",
                            fontSize = 18.sp,
                            fontWeight = FontWeight.Bold,
                            color = DeepNavyText
                        )
                        Text(
                            text = "${target.formattedTime} • Masuk kategori Awal Waktu",
                            fontSize = 12.sp,
                            color = MutedSlateText
                        )
                    }
                    Surface(
                        shape = CircleShape,
                        color = Color(0xFFF1F5F9),
                        modifier = Modifier
                            .size(32.dp)
                            .clickable { selectedPrayerForCheckIn = null }
                    ) {
                        Box(contentAlignment = Alignment.Center) {
                            Text(
                                text = "✕",
                                fontSize = 14.sp,
                                fontWeight = FontWeight.Bold,
                                color = MutedSlateText
                            )
                        }
                    }
                }

                Text(
                    text = "Cara Pelaksanaan",
                    fontSize = 13.sp,
                    fontWeight = FontWeight.SemiBold,
                    color = DeepNavyText
                )

                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    SelectionOptionCard(
                        title = "Shalat Sendiri",
                        symbol = "👤",
                        selected = !isBerjamaahSelected,
                        onClick = { isBerjamaahSelected = false },
                        modifier = Modifier.weight(1f)
                    )
                    SelectionOptionCard(
                        title = "Berjamaah di Masjid",
                        symbol = "🕌",
                        selected = isBerjamaahSelected,
                        onClick = { isBerjamaahSelected = true },
                        modifier = Modifier.weight(1f)
                    )
                }

                Surface(
                    shape = RoundedCornerShape(14.dp),
                    color = Color(0xFFF8FAFC),
                    border = BorderStroke(1.dp, Color(0xFFE2E8F0)),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 14.dp, vertical = 10.dp),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            modifier = Modifier.weight(1f)
                        ) {
                            Text(text = "✈", fontSize = 18.sp, color = CeruleanBlueAccent)
                            Spacer(modifier = Modifier.width(10.dp))
                            Column {
                                Text(
                                    text = "Shalat Jama' (Safar)",
                                    fontSize = 13.sp,
                                    fontWeight = FontWeight.SemiBold,
                                    color = DeepNavyText
                                )
                                Text(
                                    text = "Gabungkan dua waktu shalat saat perjalanan",
                                    fontSize = 11.sp,
                                    color = MutedSlateText
                                )
                            }
                        }
                        Switch(
                            checked = isJamaSafarChecked,
                            onCheckedChange = { isJamaSafarChecked = it },
                            colors = SwitchDefaults.colors(checkedTrackColor = RoyalBluePrimary)
                        )
                    }
                }

                Surface(
                    shape = RoundedCornerShape(14.dp),
                    color = SoftIceBlue,
                    border = BorderStroke(1.dp, LightSkyCard),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Row(
                        modifier = Modifier.padding(12.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Box(
                            contentAlignment = Alignment.Center,
                            modifier = Modifier
                                .size(38.dp)
                                .clip(CircleShape)
                                .background(RoyalBluePrimary)
                        ) {
                            FlameVectorIcon(tint = PureWhite)
                        }
                        Spacer(modifier = Modifier.width(12.dp))
                        Column {
                            Text(
                                text = "+1 Api Biru! Shalat Awal Waktu Tercatat",
                                fontSize = 12.5.sp,
                                fontWeight = FontWeight.Bold,
                                color = RoyalBluePrimary
                            )
                            Text(
                                text = "Streak Awal Waktu kamu naik menjadi ${streak.onTimeBlueStreak + 1} Hari berturut-turut!",
                                fontSize = 11.sp,
                                color = CeruleanBlueAccent
                            )
                        }
                    }
                }

                Button(
                    enabled = target.timeMillis == checkInPrayer?.timeMillis,
                    onClick = {
                        val targetDate = Instant.ofEpochMilli(target.timeMillis)
                            .atZone(zone).toLocalDate()
                        localCheckIns = localCheckIns + (
                            (targetDate to target.type) to target.copy(
                                isCheckedIn = true,
                                isOnTime = true,
                                isCongregation = isBerjamaahSelected,
                                isJama = isJamaSafarChecked
                            )
                        )
                        streak = streak.copy(onTimeBlueStreak = streak.onTimeBlueStreak + 1)
                        selectedPrayerForCheckIn = null
                    },
                    colors = ButtonDefaults.buttonColors(containerColor = RoyalBluePrimary),
                    shape = RoundedCornerShape(14.dp),
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(48.dp)
                ) {
                    Text(
                        text = "Konfirmasi & Nyalakan Api",
                        fontWeight = FontWeight.Bold,
                        color = PureWhite
                    )
                }
            }
        }
    }
}

@Composable
private fun MockupStreakCard(
    tag: String,
    days: String,
    subtitle: String,
    flameColor: Color,
    badgeBg: Color,
    modifier: Modifier = Modifier
) {
    Surface(
        shape = RoundedCornerShape(18.dp),
        color = PureWhite,
        border = BorderStroke(1.dp, Color(0xFFE2E8F0)),
        modifier = modifier
    ) {
        Column(modifier = Modifier.padding(14.dp)) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Box(
                    contentAlignment = Alignment.Center,
                    modifier = Modifier
                        .size(34.dp)
                        .clip(RoundedCornerShape(10.dp))
                        .background(badgeBg)
                ) {
                    FlameVectorIcon(tint = flameColor)
                }
                Text(
                    text = tag,
                    fontSize = 11.sp,
                    color = MutedSlateText,
                    fontWeight = FontWeight.Medium
                )
            }
            Spacer(modifier = Modifier.height(10.dp))
            Text(
                text = days,
                fontSize = 20.sp,
                fontWeight = FontWeight.Bold,
                color = DeepNavyText
            )
            Text(
                text = subtitle,
                fontSize = 12.sp,
                color = MutedSlateText
            )
        }
    }
}

@Composable
private fun MockupPrayerRow(
    schedule: PrayerSchedule,
    isHighlighted: Boolean,
    onRowClick: () -> Unit
) {
    val prayerSymbol = when (schedule.type) {
        PrayerType.SUBUH -> "🌅"
        PrayerType.DZUHUR -> "☀"
        PrayerType.ASHAR -> "🌤"
        PrayerType.MAGHRIB -> "🌇"
        PrayerType.ISYA -> "🌙"
    }

    val statusLabel = when {
        schedule.isCheckedIn && schedule.isCongregation -> "Berjamaah"
        schedule.isCheckedIn && schedule.isOnTime -> "Tepat Waktu"
        schedule.isCheckedIn -> "Selesai"
        isHighlighted -> "Berikutnya"
        else -> ""
    }

    Surface(
        shape = RoundedCornerShape(16.dp),
        color = if (isHighlighted) SoftIceBlue else PureWhite,
        border = BorderStroke(
            width = if (isHighlighted) 1.5.dp else 1.dp,
            color = if (isHighlighted) RoyalBluePrimary else Color(0xFFE2E8F0)
        ),
        modifier = Modifier
            .fillMaxWidth()
            .clickable { onRowClick() }
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 14.dp, vertical = 12.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween
        ) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Box(
                    contentAlignment = Alignment.Center,
                    modifier = Modifier
                        .size(38.dp)
                        .clip(RoundedCornerShape(10.dp))
                        .background(if (isHighlighted) LightSkyCard else Color(0xFFF1F5F9))
                ) {
                    Text(text = prayerSymbol, fontSize = 17.sp)
                }
                Spacer(modifier = Modifier.width(12.dp))
                Column {
                    Text(
                        text = schedule.type.displayName,
                        fontWeight = FontWeight.Bold,
                        fontSize = 15.sp,
                        color = DeepNavyText
                    )
                    Text(
                        text = schedule.formattedTime,
                        fontSize = 12.sp,
                        color = MutedSlateText
                    )
                }
            }

            Row(verticalAlignment = Alignment.CenterVertically) {
                if (statusLabel.isNotEmpty()) {
                    Text(
                        text = statusLabel,
                        fontSize = 11.5.sp,
                        fontWeight = FontWeight.SemiBold,
                        color = if (schedule.isCheckedIn || isHighlighted) RoyalBluePrimary else MutedSlateText
                    )
                    Spacer(modifier = Modifier.width(10.dp))
                }

                if (schedule.isCheckedIn) {
                    Box(
                        contentAlignment = Alignment.Center,
                        modifier = Modifier
                            .size(26.dp)
                            .clip(CircleShape)
                            .background(RoyalBluePrimary)
                    ) {
                        CheckMarkIcon(tint = PureWhite)
                    }
                } else {
                    Box(
                        modifier = Modifier
                            .size(26.dp)
                            .clip(CircleShape)
                            .border(
                                width = 1.5.dp,
                                color = if (isHighlighted) RoyalBluePrimary else Color(0xFFCBD5E1),
                                shape = CircleShape
                            )
                    )
                }
            }
        }
    }
}

@Composable
private fun SelectionOptionCard(
    title: String,
    symbol: String,
    selected: Boolean,
    onClick: () -> Unit,
    modifier: Modifier = Modifier
) {
    Surface(
        shape = RoundedCornerShape(12.dp),
        color = if (selected) SoftIceBlue else PureWhite,
        border = BorderStroke(
            width = if (selected) 1.5.dp else 1.dp,
            color = if (selected) RoyalBluePrimary else Color(0xFFCBD5E1)
        ),
        modifier = modifier.clickable { onClick() }
    ) {
        Row(
            modifier = Modifier.padding(horizontal = 10.dp, vertical = 12.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.Center
        ) {
            Text(text = symbol, fontSize = 16.sp)
            Spacer(modifier = Modifier.width(6.dp))
            Text(
                text = title,
                fontSize = 12.sp,
                fontWeight = if (selected) FontWeight.Bold else FontWeight.Medium,
                color = if (selected) RoyalBluePrimary else DeepNavyText
            )
        }
    }
}

@Composable
private fun FlameVectorIcon(tint: Color) {
    Canvas(modifier = Modifier.size(18.dp)) {
        val w = size.width
        val h = size.height
        val path = Path().apply {
            moveTo(w * 0.5f, h * 0.08f)
            cubicTo(w * 0.85f, h * 0.35f, w * 0.92f, h * 0.72f, w * 0.5f, h * 0.94f)
            cubicTo(w * 0.08f, h * 0.72f, w * 0.15f, h * 0.35f, w * 0.5f, h * 0.08f)
            close()
        }
        drawPath(path = path, color = tint)
    }
}

@Composable
private fun LocationPinIcon(tint: Color) {
    Canvas(modifier = Modifier.size(16.dp)) {
        val w = size.width
        val h = size.height
        drawCircle(color = tint, radius = w * 0.34f, center = Offset(w * 0.5f, h * 0.38f))
        val tip = Path().apply {
            moveTo(w * 0.22f, h * 0.52f)
            lineTo(w * 0.5f, h * 0.94f)
            lineTo(w * 0.78f, h * 0.52f)
            close()
        }
        drawPath(path = tip, color = tint)
        drawCircle(color = PureWhite, radius = w * 0.13f, center = Offset(w * 0.5f, h * 0.38f))
    }
}

@Composable
private fun BellVectorIcon(tint: Color) {
    Canvas(modifier = Modifier.size(18.dp)) {
        val w = size.width
        val h = size.height
        drawArc(
            color = tint,
            startAngle = 180f,
            sweepAngle = 180f,
            useCenter = true,
            topLeft = Offset(w * 0.22f, h * 0.15f),
            size = androidx.compose.ui.geometry.Size(w * 0.56f, h * 0.65f)
        )
        drawLine(
            color = tint,
            start = Offset(w * 0.15f, h * 0.75f),
            end = Offset(w * 0.85f, h * 0.75f),
            strokeWidth = 2.dp.toPx(),
            cap = StrokeCap.Round
        )
        drawCircle(color = tint, radius = w * 0.09f, center = Offset(w * 0.5f, h * 0.86f))
    }
}

@Composable
private fun CheckBadgeIcon(tint: Color) {
    Canvas(modifier = Modifier.size(18.dp)) {
        val w = size.width
        val h = size.height
        drawCircle(
            color = tint,
            radius = w * 0.44f,
            style = Stroke(width = 1.8.dp.toPx())
        )
        val check = Path().apply {
            moveTo(w * 0.3f, h * 0.52f)
            lineTo(w * 0.45f, h * 0.67f)
            lineTo(w * 0.72f, h * 0.36f)
        }
        drawPath(
            path = check,
            color = tint,
            style = Stroke(width = 2.dp.toPx(), cap = StrokeCap.Round)
        )
    }
}

@Composable
private fun CheckMarkIcon(tint: Color) {
    Canvas(modifier = Modifier.size(14.dp)) {
        val w = size.width
        val h = size.height
        val check = Path().apply {
            moveTo(w * 0.2f, h * 0.52f)
            lineTo(w * 0.42f, h * 0.74f)
            lineTo(w * 0.82f, h * 0.28f)
        }
        drawPath(
            path = check,
            color = tint,
            style = Stroke(width = 2.2.dp.toPx(), cap = StrokeCap.Round)
        )
    }
}

@Composable
private fun NavVectorIcon(index: Int, tint: Color) {
    Canvas(modifier = Modifier.size(20.dp)) {
        val w = size.width
        val h = size.height
        when (index) {
            0 -> {
                val roof = Path().apply {
                    moveTo(w * 0.5f, h * 0.15f)
                    lineTo(w * 0.88f, h * 0.48f)
                    lineTo(w * 0.78f, h * 0.48f)
                    lineTo(w * 0.78f, h * 0.85f)
                    lineTo(w * 0.22f, h * 0.85f)
                    lineTo(w * 0.22f, h * 0.48f)
                    lineTo(w * 0.12f, h * 0.48f)
                    close()
                }
                drawPath(path = roof, color = tint)
            }
            1 -> {
                drawCircle(color = tint, radius = w * 0.4f, style = Stroke(width = 1.8.dp.toPx()))
                drawCircle(color = tint, radius = w * 0.12f)
            }
            2 -> {
                drawCircle(color = tint, radius = w * 0.18f, center = Offset(w * 0.36f, h * 0.35f))
                drawCircle(color = tint, radius = w * 0.15f, center = Offset(w * 0.68f, h * 0.38f))
                drawArc(
                    color = tint,
                    startAngle = 180f,
                    sweepAngle = 180f,
                    useCenter = true,
                    topLeft = Offset(w * 0.12f, h * 0.58f),
                    size = androidx.compose.ui.geometry.Size(w * 0.48f, h * 0.35f)
                )
            }
            else -> {
                drawLine(tint, Offset(w * 0.25f, h * 0.82f), Offset(w * 0.25f, h * 0.48f), 3.dp.toPx(), StrokeCap.Round)
                drawLine(tint, Offset(w * 0.50f, h * 0.82f), Offset(w * 0.50f, h * 0.24f), 3.dp.toPx(), StrokeCap.Round)
                drawLine(tint, Offset(w * 0.75f, h * 0.82f), Offset(w * 0.75f, h * 0.38f), 3.dp.toPx(), StrokeCap.Round)
            }
        }
    }
}