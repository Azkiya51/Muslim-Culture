package lat.pam.muslimculture.ui.home

import androidx.compose.runtime.*
import androidx.compose.ui.platform.LocalContext
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.flow.combine
import lat.pam.muslimculture.data.local.database.MuslimCultureDatabase
import lat.pam.muslimculture.data.model.PrayerType
import lat.pam.muslimculture.data.repository.PrayerRepository
import lat.pam.muslimculture.data.repository.StreakRepository
import java.time.LocalDate

internal data class HomeWorshipState(
    val isLoading: Boolean = true,
    val hasError: Boolean = false,
    val orangeStreak: Int = 0,
    val blueStreak: Int = 0,
    val completedPrayers: Set<PrayerType> = emptySet()
) {
    val completedCount: Int
        get() = completedPrayers.size
}

@Composable
internal fun rememberHomeWorshipState(
    profileId: String?,
    prayerDate: LocalDate
): HomeWorshipState {
    val context = LocalContext.current.applicationContext

    val database = remember(context) {
        MuslimCultureDatabase.getInstance(context)
    }

    val prayers = remember(database) {
        PrayerRepository(database)
    }

    val streaks = remember(database) {
        StreakRepository(database)
    }

    var state by remember(profileId, prayerDate) {
        mutableStateOf(HomeWorshipState())
    }

    LaunchedEffect(profileId, prayerDate) {
        val id = profileId ?: return@LaunchedEffect

        try {
            combine(
                prayers.observeCheckIns(
                    id,
                    prayerDate.toString()
                ),
                streaks.observeState(id)
            ) { checkIns, streak ->
                HomeWorshipState(
                    isLoading = false,
                    orangeStreak = streak?.dailyOrangeStreak ?: 0,
                    blueStreak = streak?.onTimeBlueStreak ?: 0,
                    completedPrayers = checkIns.mapNotNull {
                        runCatching {
                            PrayerType.valueOf(it.prayerType)
                        }.getOrNull()
                    }.toSet()
                )
            }.collect {
                state = it
            }
        } catch (e: CancellationException) {
            throw e
        } catch (_: Exception) {
            state = HomeWorshipState(
                isLoading = false,
                hasError = true
            )
        }
    }

    return state
}