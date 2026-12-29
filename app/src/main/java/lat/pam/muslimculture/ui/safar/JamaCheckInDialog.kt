
package lat.pam.muslimculture.ui.safar

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.Checkbox
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.launch
import lat.pam.muslimculture.domain.safar.JamaCheckInResult
import lat.pam.muslimculture.domain.safar.JamaCheckInStatus
import lat.pam.muslimculture.domain.safar.JamaCheckInUseCase
import lat.pam.muslimculture.domain.safar.JamaPair
import lat.pam.muslimculture.domain.safar.JamaType
import java.time.LocalDate

@Composable
fun JamaCheckInDialog(
    profileId: String,
    prayerDate: LocalDate,
    pair: JamaPair,
    locationKey: String,
    jamaCheckInUseCase: JamaCheckInUseCase,
    onDismissRequest: () -> Unit,
    onSuccess: (JamaCheckInResult) -> Unit,
    onPreview: (suspend () -> JamaCheckInResult)? = null,
    onExecute: (suspend (JamaType, Boolean, Boolean) -> JamaCheckInResult)? = null
) {

    key(
        profileId,
        prayerDate,
        pair,
        locationKey,
        jamaCheckInUseCase
    ) {

        val scope = rememberCoroutineScope()

        var preview by remember {
            mutableStateOf<JamaCheckInResult?>(null)
        }

        var isLoading by remember {
            mutableStateOf(true)
        }

        var isSaving by remember {
            mutableStateOf(false)
        }

        var refreshVersion by remember {
            mutableStateOf(0)
        }

        var firstCongregation by remember {
            mutableStateOf(false)
        }

        var secondCongregation by remember {
            mutableStateOf(false)
        }

        var bothCompleted by remember {
            mutableStateOf(false)
        }

        var errorMessage by remember {
            mutableStateOf<String?>(null)
        }

        val (firstName, secondName) = when (pair) {
            JamaPair.DZUHUR_ASHAR ->
                "Dzuhur" to "Ashar"

            JamaPair.MAGHRIB_ISYA ->
                "Maghrib" to "Isya"
        }

        // Deteksi jenis jama' ketika dialog dibuka.
        LaunchedEffect(refreshVersion) {

            isLoading = true
            bothCompleted = false
            errorMessage = null

            try {

                preview = onPreview?.invoke() ?: jamaCheckInUseCase.preview(
                    profileId = profileId,
                    prayerDate = prayerDate,
                    pair = pair,
                    locationKey = locationKey
                )

            } catch (exception: CancellationException) {

                throw exception

            } catch (exception: Exception) {

                preview = null

                errorMessage =
                    "Gagal membaca jadwal jama'."

            } finally {

                isLoading = false
            }
        }

        val readyType = preview
            ?.takeIf {
                it.status ==
                        JamaCheckInStatus.PREVIEW_READY
            }
            ?.jamaType

        val canEdit = !isLoading &&
                !isSaving &&
                readyType != null

        val canConfirm = canEdit && bothCompleted

        AlertDialog(

            onDismissRequest = {
                if (!isSaving) {
                    onDismissRequest()
                }
            },

            title = {

                Text(
                    text = when (readyType) {
                        JamaType.TAQDIM ->
                            "Check-in Jama' Taqdim"

                        JamaType.TAKHIR ->
                            "Check-in Jama' Ta'khir"

                        null ->
                            "Check-in Jama'"
                    }
                )
            },

            text = {

                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .verticalScroll(rememberScrollState()),

                    verticalArrangement =
                        Arrangement.spacedBy(12.dp)
                ) {

                    Text(
                        text = "$firstName dan $secondName",
                        style = MaterialTheme.typography.titleMedium
                    )

                    Text(
                        text = "Tanggal ibadah: $prayerDate",
                        style = MaterialTheme.typography.bodySmall
                    )

                    if (isLoading) {

                        Text("Memeriksa jadwal shalat...")

                    } else if (readyType != null) {

                        Text(
                            text = "Jenis jama' ditentukan " +
                                    "berdasarkan waktu aktual.",
                            style = MaterialTheme.typography.bodySmall
                        )

                        JamaCheckbox(
                            label = "$firstName dilaksanakan berjamaah",
                            checked = firstCongregation,
                            enabled = canEdit,
                            tag = "jama_first_congregation",
                            onCheckedChange = {
                                firstCongregation = it
                            }
                        )

                        JamaCheckbox(
                            label = "$secondName dilaksanakan berjamaah",
                            checked = secondCongregation,
                            enabled = canEdit,
                            tag = "jama_second_congregation",
                            onCheckedChange = {
                                secondCongregation = it
                            }
                        )

                        JamaCheckbox(
                            label = "Saya telah melaksanakan kedua shalat.",
                            checked = bothCompleted,
                            enabled = canEdit,
                            tag = "jama_confirm_completed",
                            onCheckedChange = {
                                bothCompleted = it
                            }
                        )

                    } else {

                        preview?.status?.let { status ->

                            Text(
                                text = jamaStatusMessage(status),
                                color = if (
                                    status == JamaCheckInStatus.SUCCESS
                                ) {
                                    MaterialTheme.colorScheme.primary
                                } else {
                                    MaterialTheme.colorScheme.error
                                }
                            )
                        }
                    }

                    errorMessage?.let { message ->

                        Text(
                            text = message,
                            color = MaterialTheme.colorScheme.error,
                            style = MaterialTheme.typography.bodySmall
                        )
                    }

                    TextButton(
                        enabled = !isSaving && !isLoading,
                        modifier = Modifier.testTag(
                            "jama_refresh_button"
                        ),
                        onClick = {
                            isLoading = true
                            bothCompleted = false
                            refreshVersion++
                        }
                    ) {
                        Text("Perbarui jadwal")
                    }
                }
            },

            confirmButton = {

                Button(
                    modifier = Modifier.testTag(
                        "jama_confirm_button"
                    ),

                    enabled = canConfirm,

                    onClick = {

                        val expectedType = readyType

                        if (
                            expectedType != null &&
                            canConfirm &&
                            !isSaving
                        ) {

                            isSaving = true
                            errorMessage = null

                            val firstSelected = firstCongregation
                            val secondSelected = secondCongregation

                            scope.launch {

                                val result = try {

                                    onExecute?.invoke(expectedType, firstSelected, secondSelected) ?: jamaCheckInUseCase.execute(
                                        profileId = profileId,
                                        prayerDate = prayerDate,
                                        pair = pair,
                                        locationKey = locationKey,
                                        isFirstPrayerCongregation =
                                            firstSelected,
                                        isSecondPrayerCongregation =
                                            secondSelected,
                                        expectedJamaType =
                                            expectedType
                                    )

                                } catch (
                                    exception: CancellationException
                                ) {

                                    throw exception

                                } catch (exception: Exception) {

                                    preview = null
                                    bothCompleted = false

                                    errorMessage =
                                        "Gagal memastikan hasil " +
                                                "check-in. Perbarui jadwal."

                                    null

                                } finally {

                                    isSaving = false
                                }

                                if (result != null) {

                                    bothCompleted = false

                                    when (result.status) {

                                        JamaCheckInStatus.SUCCESS -> {

                                            preview = result
                                            onSuccess(result)
                                        }

                                        JamaCheckInStatus.JAMA_TYPE_CHANGED -> {

                                            preview = JamaCheckInResult(
                                                status = JamaCheckInStatus
                                                    .PREVIEW_READY,
                                                jamaType = result.jamaType
                                            )

                                            errorMessage =
                                                "Waktu shalat berubah. " +
                                                        "Periksa jenis jama' " +
                                                        "dan konfirmasi ulang."
                                        }

                                        else -> {
                                            preview = result
                                        }
                                    }
                                }
                            }
                        }
                    }
                ) {

                    Text(
                        if (isSaving) {
                            "Menyimpan..."
                        } else {
                            "Konfirmasi Jama'"
                        }
                    )
                }
            },

            dismissButton = {

                TextButton(
                    enabled = !isSaving,
                    onClick = onDismissRequest
                ) {
                    Text("Batal")
                }
            }
        )
    }
}

@Composable
private fun JamaCheckbox(
    label: String,
    checked: Boolean,
    enabled: Boolean,
    tag: String,
    onCheckedChange: (Boolean) -> Unit
) {

    Row(
        modifier = Modifier.fillMaxWidth(),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(8.dp)
    ) {

        Checkbox(
            checked = checked,
            enabled = enabled,
            onCheckedChange = onCheckedChange,
            modifier = Modifier
                .testTag(tag)
                .semantics {
                    contentDescription = label
                }
        )

        Text(
            text = label,
            modifier = Modifier.weight(1f),
            style = MaterialTheme.typography.bodyMedium
        )
    }
}

private fun jamaStatusMessage(
    status: JamaCheckInStatus
): String {

    return when (status) {

        JamaCheckInStatus.PREVIEW_READY ->
            "Jama' tersedia."

        JamaCheckInStatus.SUCCESS ->
            "Kedua shalat berhasil dicatat."

        JamaCheckInStatus.SAFAR_INACTIVE ->
            "Aktifkan Mode Safar terlebih dahulu."

        JamaCheckInStatus.TOO_EARLY ->
            "Waktu jama' belum dimulai."

        JamaCheckInStatus.TOO_LATE ->
            "Waktu jama' sudah berakhir."

        JamaCheckInStatus.ALREADY_CHECKED_IN ->
            "Salah satu atau kedua shalat sudah tercatat."

        JamaCheckInStatus.SCHEDULE_NOT_FOUND ->
            "Jadwal shalat belum tersedia."

        JamaCheckInStatus.INVALID_SCHEDULE ->
            "Jadwal shalat tidak valid."

        JamaCheckInStatus.INVALID_INPUT ->
            "Data check-in tidak valid."

        JamaCheckInStatus.JAMA_TYPE_CHANGED ->
            "Waktu berubah. Konfirmasi ulang jenis jama'."
    }
}
