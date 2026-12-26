
package lat.pam.muslimculture.ui.location

import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import lat.pam.muslimculture.data.model.UserLocation
import java.time.ZoneId

@Composable
fun ManualLocationDialog(
    initialLocation: UserLocation?,
    onDismiss: () -> Unit,
    onSave: (UserLocation) -> Unit
) {

    var locationName by remember {
        mutableStateOf(initialLocation?.locationName ?: "")
    }

    var latitude by remember {
        mutableStateOf(
            initialLocation?.latitude?.toString() ?: ""
        )
    }

    var longitude by remember {
        mutableStateOf(
            initialLocation?.longitude?.toString() ?: ""
        )
    }

    var zoneId by remember {
        mutableStateOf(
            initialLocation?.zoneId ?: ZoneId.systemDefault().id
        )
    }

    var errorMessage by remember {
        mutableStateOf("")
    }

    AlertDialog(
        onDismissRequest = onDismiss,

        title = {
            Text("Atur Lokasi Manual")
        },

        text = {
            Column(
                modifier = Modifier.verticalScroll(
                    rememberScrollState()
                ),
                verticalArrangement = Arrangement.spacedBy(12.dp)
            ) {

                OutlinedTextField(
                    value = locationName,
                    onValueChange = {
                        locationName = it
                        errorMessage = ""
                    },
                    label = {
                        Text("Nama lokasi (opsional)")
                    },
                    placeholder = {
                        Text("Contoh: Bandung")
                    },
                    modifier = Modifier.fillMaxWidth(),
                    singleLine = true
                )

                OutlinedTextField(
                    value = latitude,
                    onValueChange = {
                        latitude = it
                        errorMessage = ""
                    },
                    label = {
                        Text("Latitude")
                    },
                    placeholder = {
                        Text("-6.9175")
                    },
                    modifier = Modifier.fillMaxWidth(),
                    singleLine = true
                )

                OutlinedTextField(
                    value = longitude,
                    onValueChange = {
                        longitude = it
                        errorMessage = ""
                    },
                    label = {
                        Text("Longitude")
                    },
                    placeholder = {
                        Text("107.6191")
                    },
                    modifier = Modifier.fillMaxWidth(),
                    singleLine = true
                )

                OutlinedTextField(
                    value = zoneId,
                    onValueChange = {
                        zoneId = it
                        errorMessage = ""
                    },
                    label = {
                        Text("Zona waktu")
                    },
                    modifier = Modifier.fillMaxWidth(),
                    singleLine = true
                )

                Text(
                    text = "Pilihan zona waktu Indonesia",
                    style = MaterialTheme.typography.labelMedium
                )

                Row(
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {

                    FilterChip(
                        selected = zoneId == "Asia/Jakarta",
                        onClick = {
                            zoneId = "Asia/Jakarta"
                            errorMessage = ""
                        },
                        label = {
                            Text("WIB")
                        }
                    )

                    FilterChip(
                        selected = zoneId == "Asia/Makassar",
                        onClick = {
                            zoneId = "Asia/Makassar"
                            errorMessage = ""
                        },
                        label = {
                            Text("WITA")
                        }
                    )

                    FilterChip(
                        selected = zoneId == "Asia/Jayapura",
                        onClick = {
                            zoneId = "Asia/Jayapura"
                            errorMessage = ""
                        },
                        label = {
                            Text("WIT")
                        }
                    )
                }

                if (errorMessage.isNotEmpty()) {
                    Text(
                        text = errorMessage,
                        color = MaterialTheme.colorScheme.error
                    )
                }
            }
        },

        confirmButton = {
            Button(
                onClick = {

                    val lat = latitude.trim()
                        .replace(',', '.')
                        .toDoubleOrNull()

                    val lon = longitude.trim()
                        .replace(',', '.')
                        .toDoubleOrNull()

                    val validZone = zoneId.trim() in
                            ZoneId.getAvailableZoneIds()

                    when {

                        lat == null || lat !in -90.0..90.0 -> {
                            errorMessage =
                                "Latitude harus antara -90 dan 90"
                        }

                        lon == null || lon !in -180.0..180.0 -> {
                            errorMessage =
                                "Longitude harus antara -180 dan 180"
                        }

                        !validZone -> {
                            errorMessage = "Zona waktu tidak valid"
                        }

                        else -> {
                            val location = UserLocation(
                                latitude = lat,
                                longitude = lon,
                                zoneId = zoneId.trim(),
                                locationName = locationName
                                    .trim()
                                    .ifBlank { null },
                                accuracy = null,
                                isManual = true
                            )

                            onSave(location)
                        }
                    }
                }
            ) {
                Text("Simpan")
            }
        },

        dismissButton = {
            TextButton(onClick = onDismiss) {
                Text("Batal")
            }
        }
    )
}
