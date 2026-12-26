
package lat.pam.muslimculture.ui.location

import android.Manifest
import android.content.ActivityNotFoundException
import android.content.Intent
import android.net.Uri
import android.provider.Settings
import androidx.activity.compose.LocalActivity
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.LifecycleOwner
import kotlinx.coroutines.Job
import kotlinx.coroutines.launch
import kotlinx.coroutines.flow.collect
import lat.pam.muslimculture.data.repository.LocationRepository
import lat.pam.muslimculture.data.local.preferences.LocationPreferences
import lat.pam.muslimculture.data.model.UserLocation
import java.io.IOException
import java.time.ZoneId

@Composable
fun LocationPermissionControl() {

    val context = LocalContext.current
    val activity = LocalActivity.current
    val lifecycleOwner = activity as? LifecycleOwner

    val repository = remember(context) {
        LocationRepository(context)
    }

    val preferences = remember(context) {
        LocationPreferences(context)
    }

    val scope = rememberCoroutineScope()

    var hasPermission by remember {
        mutableStateOf(repository.hasPermission())
    }

    var permissionRequested by rememberSaveable {
        mutableStateOf(false)
    }

    var locationEnabled by remember {
        mutableStateOf(repository.isLocationEnabled())
    }

    var currentLocation by remember {
        mutableStateOf<UserLocation?>(null)
    }

    var isReadingLocation by remember {
        mutableStateOf(true)
    }

    var storageError by remember {
        mutableStateOf(false)
    }

    var readAttempt by remember {
        mutableIntStateOf(0)
    }

    var isFetching by remember {
        mutableStateOf(false)
    }

    var isSaving by remember {
        mutableStateOf(false)
    }

    var statusMessage by remember {
        mutableStateOf("")
    }

    var showManualDialog by remember {
        mutableStateOf(false)
    }

    var locationJob by remember {
        mutableStateOf<Job?>(null)
    }

    val isBusy = isFetching || isSaving

    // Membaca lokasi tersimpan

    LaunchedEffect(preferences, readAttempt) {

        isReadingLocation = true
        storageError = false

        try {

            preferences.savedLocation.collect { location ->

                currentLocation = location
                isReadingLocation = false

            }

        } catch (e: IOException) {

            storageError = true
            isReadingLocation = false
        }
    }

    // Runtime permission

    val permissionLauncher =
        rememberLauncherForActivityResult(
            contract =
                ActivityResultContracts.RequestMultiplePermissions()
        ) {

            hasPermission = repository.hasPermission()

            statusMessage = if (hasPermission) {
                "Izin lokasi berhasil diberikan"
            } else {
                "Izin ditolak. Anda dapat menggunakan lokasi manual."
            }
        }

    // Mengelola lifecycle aplikasi

    DisposableEffect(lifecycleOwner) {

        val observer = LifecycleEventObserver { _, event ->

            when (event) {

                Lifecycle.Event.ON_RESUME -> {

                    hasPermission = repository.hasPermission()

                    locationEnabled =
                        repository.isLocationEnabled()
                }

                Lifecycle.Event.ON_PAUSE -> {

                    if (isFetching) {

                        locationJob?.cancel()

                        isFetching = false

                        statusMessage =
                            "Pengambilan lokasi dihentikan"
                    }
                }

                else -> Unit
            }
        }

        lifecycleOwner?.lifecycle?.addObserver(observer)

        onDispose {

            lifecycleOwner?.lifecycle?.removeObserver(observer)

            locationJob?.cancel()
        }
    }

    // Membuka pengaturan Android

    fun openSettings(intent: Intent) {

        try {
            context.startActivity(
                intent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            )
        } catch (e: ActivityNotFoundException) {
            statusMessage = "Pengaturan tidak dapat dibuka"
        }
    }

    // Dialog lokasi manual

    if (showManualDialog) {

        ManualLocationDialog(

            initialLocation = currentLocation,

            onDismiss = {
                showManualDialog = false
            },

            onSave = { location ->

                showManualDialog = false
                isSaving = true

                scope.launch {

                    try {

                        preferences.saveLocation(location)

                        statusMessage =
                            "Lokasi manual berhasil disimpan"

                    } catch (e: IOException) {

                        statusMessage =
                            "Gagal menyimpan lokasi manual"

                    } finally {

                        isSaving = false
                    }
                }
            }
        )
    }

    Column(
        verticalArrangement = Arrangement.spacedBy(8.dp)
    ) {

        // Status permission

        Text(
            text = when {

                hasPermission ->
                    "Izin lokasi diberikan"

                permissionRequested ->
                    "Izin lokasi ditolak"

                else ->
                    "Izin lokasi belum diberikan"
            }
        )

        // Penanganan izin lokasi

        if (!hasPermission) {

            Button(
                enabled = !isBusy,
                onClick = {

                    permissionRequested = true

                    permissionLauncher.launch(
                        arrayOf(
                            Manifest.permission.ACCESS_FINE_LOCATION,
                            Manifest.permission.ACCESS_COARSE_LOCATION
                        )
                    )
                }
            ) {
                Text("Izinkan Akses Lokasi")
            }

            OutlinedButton(
                onClick = {

                    openSettings(
                        Intent(
                            Settings.ACTION_APPLICATION_DETAILS_SETTINGS,
                            Uri.parse(
                                "package:${context.packageName}"
                            )
                        )
                    )
                }
            ) {
                Text("Buka Pengaturan Aplikasi")
            }

        } else if (!locationEnabled) {

            Text(
                text = "Layanan lokasi tidak aktif",
                color = MaterialTheme.colorScheme.error
            )

            Button(
                onClick = {

                    openSettings(
                        Intent(
                            Settings.ACTION_LOCATION_SOURCE_SETTINGS
                        )
                    )
                }
            ) {
                Text("Aktifkan GPS")
            }

        } else {

            // Mengambil atau memperbarui lokasi

            Button(
                enabled = !isBusy,

                onClick = {

                    hasPermission = repository.hasPermission()

                    locationEnabled =
                        repository.isLocationEnabled()

                    if (!hasPermission) {

                        statusMessage =
                            "Izin lokasi tidak tersedia"

                    } else if (!locationEnabled) {

                        statusMessage =
                            "Aktifkan layanan lokasi terlebih dahulu"

                    } else {

                        isFetching = true

                        statusMessage = "Mencari lokasi..."

                        locationJob = scope.launch {

                            try {

                                val location =
                                    repository.getCurrentLocation()

                                if (location != null) {

                                    val userLocation = UserLocation(
                                        latitude = location.latitude,
                                        longitude = location.longitude,
                                        zoneId =
                                            ZoneId.systemDefault().id,
                                        accuracy =
                                            if (location.hasAccuracy()) {
                                                location.accuracy
                                            } else {
                                                null
                                            },
                                        isManual = false
                                    )

                                    preferences.saveLocation(
                                        userLocation
                                    )

                                    statusMessage =
                                        "Lokasi berhasil diperbarui"

                                } else {

                                    hasPermission =
                                        repository.hasPermission()

                                    locationEnabled =
                                        repository.isLocationEnabled()

                                    statusMessage = when {

                                        !hasPermission ->
                                            "Izin lokasi tidak tersedia"

                                        !locationEnabled ->
                                            "Layanan lokasi tidak aktif"

                                        currentLocation != null ->
                                            "Gagal memperoleh lokasi baru. Menggunakan lokasi tersimpan."

                                        else ->
                                            "Lokasi belum tersedia. Coba lagi atau gunakan lokasi manual."
                                    }
                                }

                            } catch (e: IOException) {

                                statusMessage =
                                    "Gagal menyimpan lokasi baru"

                            } catch (e: SecurityException) {

                                hasPermission =
                                    repository.hasPermission()

                                statusMessage =
                                    "Akses lokasi tidak diizinkan"

                            } catch (e: IllegalArgumentException) {

                                statusMessage =
                                    "Penyedia lokasi tidak tersedia"

                            } finally {

                                isFetching = false
                            }
                        }
                    }
                }
            ) {
                Text(
                    when {

                        isFetching ->
                            "Mengambil lokasi..."

                        currentLocation != null ->
                            "Perbarui Lokasi"

                        else ->
                            "Ambil Lokasi Saya"
                    }
                )
            }
        }

        // Fallback input manual

        OutlinedButton(
            enabled = !isBusy,
            onClick = {
                showManualDialog = true
            }
        ) {
            Text("Atur Lokasi Manual")
        }

        if (isSaving) {
            Text("Menyimpan lokasi...")
        }

        // Pesan status

        if (statusMessage.isNotEmpty()) {
            Text(statusMessage)
        }

        // Status penyimpanan lokal

        if (isReadingLocation) {

            Text("Membaca lokasi tersimpan...")

        } else if (storageError) {

            Text(
                text = "Gagal membaca penyimpanan lokasi",
                color = MaterialTheme.colorScheme.error
            )

            TextButton(
                onClick = {
                    readAttempt++
                }
            ) {
                Text("Coba Lagi")
            }

        } else if (currentLocation == null) {

            Text("Belum ada lokasi tersimpan")

        }

        // Menampilkan lokasi terakhir

        currentLocation?.let { location ->

            HorizontalDivider()

            Text("Lokasi tersimpan")

            location.locationName?.let {
                Text("Nama lokasi: $it")
            }

            Text("Latitude: ${location.latitude}")

            Text("Longitude: ${location.longitude}")

            Text("Zona waktu: ${location.zoneId}")

            location.accuracy?.let {
                Text("Akurasi: $it meter")
            }

            Text(
                if (location.isManual) {
                    "Sumber: Input manual"
                } else {
                    "Sumber: Lokasi perangkat"
                }
            )
        }
    }
}
