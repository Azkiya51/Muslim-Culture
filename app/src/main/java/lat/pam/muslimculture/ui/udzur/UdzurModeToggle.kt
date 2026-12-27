
package lat.pam.muslimculture.ui.udzur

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
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.flow.collect
import kotlinx.coroutines.launch
import lat.pam.muslimculture.data.local.preferences.PreferencesRepository
import lat.pam.muslimculture.domain.udzur.UdzurHistory
import lat.pam.muslimculture.data.local.database.MuslimCultureDatabase
import lat.pam.muslimculture.domain.worship.WorshipCoordinator
import lat.pam.muslimculture.domain.worship.WorshipRecoveryContext

@Composable
fun UdzurModeToggle(
    profileId: String,
    preferencesRepository: PreferencesRepository,
    modifier: Modifier = Modifier,
    recoveryContext: (suspend () -> WorshipRecoveryContext?)? = null
) {
    val context = LocalContext.current.applicationContext
    val coordinator = remember(context, preferencesRepository) {
        WorshipCoordinator(MuslimCultureDatabase.getInstance(context), preferencesRepository)
    }
    key(profileId, preferencesRepository) {

        val scope = rememberCoroutineScope()

        var history by remember {
            mutableStateOf<UdzurHistory?>(null)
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

        LaunchedEffect(Unit) {
            try {
                preferencesRepository
                    .observeUdzurHistory(profileId)
                    .collect { savedHistory ->
                        history = savedHistory
                        readError = null
                    }
            } catch (exception: CancellationException) {
                throw exception
            } catch (exception: Exception) {
                readError =
                    "Gagal membaca status Mode Udzur."
            }
        }

        UdzurModeToggleContent(
            isActive = history?.isActive,
            hasUnknownHistory =
                history?.hasUnknownHistory == true,
            isSaving = isSaving,
            isEnabled = history != null &&
                    readError == null &&
                    !isSaving,
            errorMessage = readError ?: saveError,
            modifier = modifier,
            onModeChange = { requestedActive ->

                if (
                    !isSaving &&
                    readError == null &&
                    history != null &&
                    requestedActive != history?.isActive
                ) {
                    isSaving = true
                    saveError = null

                    scope.launch {
                        try {
                            var contextFailed = false
                            val recovery = try {
                                recoveryContext?.invoke()
                            } catch (e: CancellationException) {
                                throw e
                            } catch (_: Exception) {
                                contextFailed = true
                                null
                            }
                            val refresh = coordinator.setUdzurActive(
                                profileId = profileId,
                                active = requestedActive,
                                recoveryContext = recovery
                            )
                            if (refresh.hasFailure || contextFailed) {
                                saveError = "Mode Udzur tersimpan, tetapi pembaruan streak gagal."
                            }

                            history = preferencesRepository
                                .getUdzurHistory(profileId)

                        } catch (
                            exception: CancellationException
                        ) {
                            throw exception

                        } catch (exception: Exception) {
                            saveError =
                                "Gagal menyimpan Mode Udzur. " +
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
internal fun UdzurModeToggleContent(
    isActive: Boolean?,
    hasUnknownHistory: Boolean,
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
                        text = "Mode Udzur",
                        style =
                            MaterialTheme.typography.titleMedium
                    )

                    Text(
                        text = when {
                            isSaving ->
                                "Menyimpan perubahan..."

                            isActive == null ->
                                "Status belum tersedia"

                            isActive ->
                                "Mode Udzur aktif"

                            else ->
                                "Mode Udzur tidak aktif"
                        },
                        style =
                            MaterialTheme.typography.bodyMedium
                    )
                }

                Switch(
                    checked = isActive == true,
                    onCheckedChange = onModeChange,
                    enabled = isEnabled && !isSaving,
                    modifier = Modifier
                        .testTag("udzur_mode_switch")
                        .semantics {
                            contentDescription = "Mode Udzur"
                        }
                )
            }

            if (isActive == true) {

                Text(
                    text = "Freeze streak aktif",
                    style =
                        MaterialTheme.typography.labelLarge,
                    color =
                        MaterialTheme.colorScheme.primary
                )

                Text(
                    text = "Api Oranye dan Api Biru " +
                            "dipertahankan selama Mode Udzur aktif.",
                    style =
                        MaterialTheme.typography.bodySmall
                )

                Text(
                    text = "Pengingat wajib absen: ditahan.",
                    style =
                        MaterialTheme.typography.bodySmall
                )
            }

            if (hasUnknownHistory) {
                Text(
                    text = "Riwayat Udzur sebelumnya " +
                            "tidak lengkap. Streak dilindungi " +
                            "dari perubahan otomatis.",
                    color = MaterialTheme.colorScheme.error,
                    style =
                        MaterialTheme.typography.bodySmall
                )
            }

            if (errorMessage != null) {
                Text(
                    text = errorMessage,
                    color = MaterialTheme.colorScheme.error,
                    style =
                        MaterialTheme.typography.bodySmall
                )
            }
        }
    }
}
