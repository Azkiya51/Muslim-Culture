package lat.pam.muslimculture.ui.checkin

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.launch
import lat.pam.muslimculture.data.model.PrayerType
import lat.pam.muslimculture.domain.checkin.CheckInResult
import java.time.LocalDate

@Composable
fun PrayerCheckInDialog(
    prayerType: PrayerType,
    prayerDate: LocalDate,
    onDismissRequest: () -> Unit,
    onConfirm: suspend (Boolean) -> CheckInResult,
    onSuccess: () -> Unit
) {

    val scope = rememberCoroutineScope()

    var isSubmitting by remember {
        mutableStateOf(false)
    }

    var errorMessage by remember {
        mutableStateOf<String?>(null)
    }

    fun submit(isCongregation: Boolean) {

        if (isSubmitting) return

        isSubmitting = true
        errorMessage = null

        scope.launch {
            try {

                val result = onConfirm(isCongregation)

                if (result == CheckInResult.SUCCESS) {
                    onSuccess()
                } else {
                    errorMessage = result.toUserMessage()
                }

            } catch (e: CancellationException) {

                throw e

            } catch (e: Exception) {

                errorMessage =
                    "Gagal menyimpan check-in. Silakan coba lagi."

            } finally {

                isSubmitting = false

            }
        }
    }

    AlertDialog(
        onDismissRequest = {
            if (!isSubmitting) {
                onDismissRequest()
            }
        },

        title = {
            Text(
                text = "Check-in ${prayerType.displayName}"
            )
        },

        text = {
            Column(
                verticalArrangement = Arrangement.spacedBy(12.dp)
            ) {

                Text(
                    text = "Tanggal ibadah: $prayerDate",
                    style = MaterialTheme.typography.bodySmall
                )

                Text(
                    text = "Bagaimana Anda melaksanakan shalat?"
                )

                Button(
                    onClick = { submit(false) },
                    enabled = !isSubmitting,
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Text("Shalat sendiri")
                }

                OutlinedButton(
                    onClick = { submit(true) },
                    enabled = !isSubmitting,
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Text("Berjamaah di masjid")
                }

                if (isSubmitting) {
                    Text("Menyimpan check-in...")
                }

                errorMessage?.let { message ->
                    Text(
                        text = message,
                        color = MaterialTheme.colorScheme.error,
                        style = MaterialTheme.typography.bodySmall
                    )
                }
            }
        },

        confirmButton = {},

        dismissButton = {
            TextButton(
                onClick = onDismissRequest,
                enabled = !isSubmitting
            ) {
                Text("Batal")
            }
        }
    )
}

private fun CheckInResult.toUserMessage(): String {
    return when (this) {

        CheckInResult.SUCCESS ->
            "Check-in berhasil."

        CheckInResult.TOO_EARLY ->
            "Belum masuk waktu shalat."

        CheckInResult.TOO_LATE ->
            "Waktu check-in sudah berakhir."

        CheckInResult.ALREADY_CHECKED_IN ->
            "Shalat ini sudah tercatat."

        CheckInResult.SCHEDULE_NOT_FOUND ->
            "Jadwal shalat belum tersedia."

        CheckInResult.INVALID_SCHEDULE ->
            "Data jadwal shalat tidak valid."

        CheckInResult.INVALID_INPUT ->
            "Data pengguna atau lokasi tidak valid."
    }
}