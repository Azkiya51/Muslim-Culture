package lat.pam.muslimculture.ui.home

import androidx.compose.runtime.*
import androidx.compose.ui.platform.LocalContext
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.flow.combine
import lat.pam.muslimculture.data.local.database.MuslimCultureDatabase
import lat.pam.muslimculture.data.model.PrayerSchedule
import lat.pam.muslimculture.data.model.PrayerType
import lat.pam.muslimculture.data.repository.PrayerRepository
import lat.pam.muslimculture.data.repository.StreakRepository
import lat.pam.muslimculture.domain.prayer.PrayerStatus
import java.time.LocalDate

internal enum class PrayerRowStatus(val label: String) {
    RECORDED("Tercatat"),
    ACTIVE("Aktif"),
    NEXT("Berikutnya"),
    EXPIRED("Waktu habis")
}

internal data class HomeWorshipState(
    val isLoading: Boolean = true,
    val hasError: Boolean = false,
    val orangeStreak: Int = 0,
    val blueStreak: Int = 0,
    val completedPrayers: Set<PrayerType> = emptySet()
) {
    val completedCount: Int
        get() = completedPrayers.size

    // Compare instants so yesterday's Isya and tomorrow's Subuh stay distinct.
    fun rowStatus(prayer: PrayerSchedule, status: PrayerStatus?, nowMillis: Long): PrayerRowStatus? {
        val loaded = !isLoading && !hasError
        return when {
            loaded && prayer.type in completedPrayers -> PrayerRowStatus.RECORDED
            status == null -> null
            prayer.timeMillis == status.active?.schedule?.timeMillis -> PrayerRowStatus.ACTIVE
            prayer.timeMillis == status.next?.schedule?.timeMillis -> PrayerRowStatus.NEXT
            loaded && prayer.timeMillis < nowMillis -> PrayerRowStatus.EXPIRED
            else -> null
        }
    }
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
