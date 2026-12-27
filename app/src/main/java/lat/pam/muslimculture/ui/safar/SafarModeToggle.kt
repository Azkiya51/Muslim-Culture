
package lat.pam.muslimculture.ui.safar

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.Card
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.flow.collect
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import lat.pam.muslimculture.data.local.preferences.PreferencesRepository
import lat.pam.muslimculture.data.local.database.MuslimCultureDatabase
import lat.pam.muslimculture.domain.worship.WorshipCoordinator
import androidx.compose.ui.platform.LocalContext

@Composable
fun SafarModeToggle(
    profileId: String,
    preferencesRepository: PreferencesRepository,
    modifier: Modifier = Modifier
) {

    key(profileId, preferencesRepository) {

        val scope = rememberCoroutineScope()
        val context = LocalContext.current
        val coordinator = remember(context, preferencesRepository) {
            WorshipCoordinator(
                MuslimCultureDatabase.getInstance(context),
                preferencesRepository
            )
        }

        var isActive by remember {
            mutableStateOf<Boolean?>(null)
        }

        var isSaving by remember {
            mutableStateOf(false)
        }

        var readError by remember {
            mutableStateOf<String?>(null)
        }

        var saveError by remember {
            mutableStateOf<String?>(null)
        }

        // Mengamati status Mode Safar dari DataStore.
        LaunchedEffect(Unit) {

            try {

                preferencesRepository
                    .observePreferences(profileId)
                    .collect { preferences ->

                        isActive =
                            preferences.isSafarActive

                        readError = null
                    }

            } catch (
                exception: CancellationException
            ) {

                throw exception

            } catch (exception: Exception) {

                readError =
                    "Gagal membaca status Mode Safar."
            }
        }

        SafarModeToggleContent(
            isActive = isActive,
            isSaving = isSaving,
            isEnabled =
                isActive != null &&
                        readError == null &&
                        !isSaving,
            errorMessage = readError ?: saveError,
            modifier = modifier,

            onModeChange = { requestedActive ->

                if (
                    isActive != null &&
                    readError == null &&
                    !isSaving &&
                    requestedActive != isActive
                ) {

                    isSaving = true

                    saveError = null

                    scope.launch {

                        try {

                            coordinator.setSafarActive(
                                    profileId = profileId,
                                    active = requestedActive
                                )

                            // Membaca status yang sudah tersimpan.
                            isActive =
                                preferencesRepository
                                    .observePreferences(profileId)
                                    .first()
                                    .isSafarActive

                        } catch (
                            exception: CancellationException
                        ) {

                            throw exception

                        } catch (exception: Exception) {

                            saveError =
                                "Gagal menyimpan Mode Safar. " +
                                        "Silakan coba kembali."

                        } finally {

                            isSaving = false
                        }
                    }
                }
            }
        )
    }
}

@Composable
internal fun SafarModeToggleContent(
    isActive: Boolean?,
    isSaving: Boolean,
    isEnabled: Boolean,
    errorMessage: String?,
    onModeChange: (Boolean) -> Unit,
    modifier: Modifier = Modifier
) {

    Card(
        modifier = modifier.fillMaxWidth()
    ) {

        Column(
            modifier = Modifier.padding(16.dp),
            verticalArrangement =
                Arrangement.spacedBy(12.dp)
        ) {

            Row(
                modifier = Modifier.fillMaxWidth(),

                verticalAlignment =
                    Alignment.CenterVertically,

                horizontalArrangement =
                    Arrangement.spacedBy(16.dp)
            ) {

                Column(
                    modifier = Modifier.weight(1f),

                    verticalArrangement =
                        Arrangement.spacedBy(4.dp)
                ) {

                    Text(
                        text = "Mode Safar",

                        style =
                            MaterialTheme.typography
                                .titleMedium
                    )

                    Text(
                        text = when {

                            isSaving ->
                                "Menyimpan perubahan..."

                            isActive == null ->
                                "Status belum tersedia"

                            isActive ->
                                "Mode Safar aktif"

                            else ->
                                "Mode Safar tidak aktif"
                        },

                        style =
                            MaterialTheme.typography
                                .bodyMedium
                    )
                }

                Switch(
                    checked = isActive == true,

                    onCheckedChange = onModeChange,

                    enabled = isEnabled && !isSaving,

                    modifier = Modifier
                        .testTag("safar_mode_switch")
                        .semantics {
                            contentDescription = "Mode Safar"
                        }
                )
            }

            if (isActive == true) {

                Text(
                    text = "Check-in jama' tersedia",

                    color =
                        MaterialTheme.colorScheme.primary,

                    style =
                        MaterialTheme.typography.labelLarge
                )

                Text(
                    text = "Dzuhur dan Ashar",

                    style =
                        MaterialTheme.typography.bodyMedium
                )

                Text(
                    text = "Maghrib dan Isya",

                    style =
                        MaterialTheme.typography.bodyMedium
                )

                Text(
                    text = "Jenis jama' ditentukan otomatis " +
                            "berdasarkan waktu shalat aktual.",

                    style =
                        MaterialTheme.typography.bodySmall
                )

                Text(
                    text = "Check-in shalat biasa tetap tersedia.",

                    style =
                        MaterialTheme.typography.bodySmall
                )
            }

            if (errorMessage != null) {

                Text(
                    text = errorMessage,

                    color =
                        MaterialTheme.colorScheme.error,

                    style =
                        MaterialTheme.typography.bodySmall
                )
            }
        }
    }
}
