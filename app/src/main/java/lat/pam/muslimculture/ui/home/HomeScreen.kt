package lat.pam.muslimculture.ui.home

import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import lat.pam.muslimculture.R
import lat.pam.muslimculture.core.theme.streakAccent
import lat.pam.muslimculture.data.model.PrayerType
import lat.pam.muslimculture.ui.components.SenjaPanel

// The original HomeScreen used hardcoded schedules and local-only interactions.
// These are clearly marked as simulation until the home data integration.
private val sampleTimes = listOf("04:12", "11:50", "15:18", "18:04", "19:16")
private val prayerIcons = listOf(R.drawable.mc_subuh, R.drawable.mc_dzuhur, R.drawable.mc_ashar,
    R.drawable.mc_maghrib, R.drawable.mc_isya)

@Composable
fun HomeScreen(onSettings: () -> Unit) {
    var completed by rememberSaveable { mutableIntStateOf(3) } // two example prayers
    var congregation by rememberSaveable { mutableIntStateOf(2) }
    var jamaMask by rememberSaveable { mutableIntStateOf(0) }
    var blue by rememberSaveable { mutableIntStateOf(9) }
    var udzur by rememberSaveable { mutableStateOf(false) }
    var safar by rememberSaveable { mutableStateOf(false) }
    var pending by rememberSaveable { mutableIntStateOf(-1) }
    var group by rememberSaveable { mutableStateOf(true) }
    var jama by rememberSaveable { mutableStateOf(false) }
    val cs = MaterialTheme.colorScheme
    val next = PrayerType.entries.indices.firstOrNull { (completed and (1 shl it)) == 0 }

    fun selectPrayer(index: Int) {
        group = true
        jama = false
        pending = index
    }

    LazyColumn(
        Modifier.fillMaxSize(),
        contentPadding = PaddingValues(horizontal = 16.dp, vertical = 14.dp),
        verticalArrangement = Arrangement.spacedBy(14.dp)
    ) {
        item {
            Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                Column(Modifier.weight(1f)) {
                    Text("Assalamu’alaikum", style = MaterialTheme.typography.bodyMedium,
                        color = cs.onSurfaceVariant)
                    Text("Beranda", style = MaterialTheme.typography.headlineLarge)
                }
                IconButton(onClick = onSettings) {
                    Icon(painterResource(R.drawable.mc_gear), contentDescription = "Pengaturan",
                        tint = cs.primary)
                }
            }
            Spacer(Modifier.height(6.dp))
            Text("Mode simulasi · jadwal dan progres contoh", color = cs.onSurfaceVariant,
                style = MaterialTheme.typography.labelMedium)
        }
        item {
            Box(Modifier.fillMaxWidth().clip(MaterialTheme.shapes.large)
                .background(Color(0xFF112D40))) {
                Image(painterResource(R.drawable.mc_senja), contentDescription = null,
                    modifier = Modifier.matchParentSize(), contentScale = ContentScale.Crop)
                Box(Modifier.matchParentSize().background(Brush.horizontalGradient(listOf(
                    Color(0xF5091C2C), Color(0xC0091C2C), Color(0x77091C2C)))))
                Column(Modifier.fillMaxWidth().padding(18.dp),
                    verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text("Shalat berikutnya · contoh", color = Color(0xFFF6DCAD),
                        style = MaterialTheme.typography.labelMedium)
                    Text(next?.let { PrayerType.entries[it].displayName } ?: "Selesai",
                        color = Color.White, style = MaterialTheme.typography.headlineSmall)
                    if (next != null) {
                        Text(sampleTimes[next], fontSize = 44.sp, lineHeight = 50.sp,
                            color = Color.White, fontWeight = FontWeight.Bold)
                        Button(onClick = { selectPrayer(next) },
                            colors = ButtonDefaults.buttonColors(containerColor = Color(0xFFF5DBAD),
                                contentColor = Color(0xFF35250E)),
                            modifier = Modifier.fillMaxWidth()) { Text("Simulasi check-in") }
                    } else Text("Semua contoh shalat sudah dicatat.", color = Color.White)
                }
            }
        }
        item {
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                StreakPanel("Api Oranye", "14 hari", true, udzur || safar, Modifier.weight(1f))
                StreakPanel("Api Biru", "$blue kali", false, udzur, Modifier.weight(1f))
            }
        }
        item {
            SenjaPanel {
                Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                    Text("Mode Udzur", Modifier.weight(1f))
                    Switch(checked = udzur, onCheckedChange = { udzur = it },
                        modifier = Modifier.semantics { contentDescription = "Mode Udzur" })
                }
                HorizontalDivider(color = cs.outlineVariant)
                Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                    Text("Mode Safar", Modifier.weight(1f))
                    Switch(checked = safar, onCheckedChange = { safar = it },
                        modifier = Modifier.semantics { contentDescription = "Mode Safar" })
                }
            }
        }
        item {
            Text("Jadwal shalat", style = MaterialTheme.typography.headlineSmall)
            Text("${Integer.bitCount(completed)} dari 5 selesai · contoh",
                color = cs.onSurfaceVariant, style = MaterialTheme.typography.bodyMedium)
        }
        itemsIndexed(PrayerType.entries, key = { _, prayer -> prayer.name }) { index, prayer ->
            val done = (completed and (1 shl index)) != 0
            SenjaPanel {
                Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                    Icon(painterResource(prayerIcons[index]), contentDescription = null,
                        modifier = Modifier.size(27.dp), tint = cs.primary)
                    Spacer(Modifier.width(12.dp))
                    Column(Modifier.weight(1f)) {
                        Text(prayer.displayName, style = MaterialTheme.typography.titleMedium)
                        Text(sampleTimes[index] + " WIB", color = cs.onSurfaceVariant)
                    }
                    if (done) Text(when {
                            (jamaMask and (1 shl index)) != 0 -> "Jama’ (contoh)"
                            (congregation and (1 shl index)) != 0 -> "Berjamaah"
                            else -> "Selesai"
                        },
                        style = MaterialTheme.typography.labelMedium, color = cs.primary)
                    else TextButton(onClick = { selectPrayer(index) }) { Text("Check-in") }
                }
            }
        }
    }

    if (pending in PrayerType.entries.indices) {
        AlertDialog(
            onDismissRequest = { pending = -1 },
            title = { Text("Simulasi check-in ${PrayerType.entries[pending].displayName}") },
            text = {
                Column(Modifier.verticalScroll(rememberScrollState()),
                    verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text("Contoh saja. Tidak disimpan ke riwayat ibadah.")
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Text("Berjamaah", Modifier.weight(1f))
                        Switch(checked = group, onCheckedChange = { group = it },
                            modifier = Modifier.semantics { contentDescription = "Berjamaah" })
                    }
                    if (safar) Row(verticalAlignment = Alignment.CenterVertically) {
                        Text("Jama’ (contoh)", Modifier.weight(1f))
                        Switch(checked = jama, onCheckedChange = { jama = it },
                            modifier = Modifier.semantics { contentDescription = "Jama contoh" })
                    }
                }
            },
            confirmButton = {
                TextButton(onClick = {
                    val bit = 1 shl pending
                    if ((completed and bit) == 0) {
                        completed = completed or bit
                        if (group) congregation = congregation or bit
                        if (safar && jama) jamaMask = jamaMask or bit
                        if (!udzur) blue += 1
                    }
                    pending = -1
                }) { Text("Konfirmasi contoh") }
            },
            dismissButton = { TextButton(onClick = { pending = -1 }) { Text("Batal") } }
        )
    }
}

@Composable
private fun StreakPanel(title: String, value: String, orange: Boolean, frozen: Boolean,
                        modifier: Modifier = Modifier) {
    val tint = if (frozen) MaterialTheme.colorScheme.onSurfaceVariant else streakAccent(orange)
    SenjaPanel(modifier) {
        Icon(painterResource(R.drawable.mc_fire), null, Modifier.size(25.dp), tint = tint)
        Text(value, color = tint, style = MaterialTheme.typography.headlineSmall)
        Text(title, style = MaterialTheme.typography.labelMedium)
        if (frozen) Text("Mode aktif", style = MaterialTheme.typography.labelMedium)
    }
}
