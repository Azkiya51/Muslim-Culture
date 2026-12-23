package lat.pam.muslimculture.domain.alarm

import android.app.AlarmManager
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.net.Uri
import android.os.Build
import android.util.Log
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.collect
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import lat.pam.muslimculture.data.local.database.MuslimCultureDatabase
import lat.pam.muslimculture.data.local.preferences.LocationPreferences
import lat.pam.muslimculture.data.local.preferences.PreferencesRepository
import lat.pam.muslimculture.data.model.PrayerType
import lat.pam.muslimculture.data.repository.PrayerRepository
import lat.pam.muslimculture.domain.prayer.PrayerTimeCalculator
import lat.pam.muslimculture.domain.prayer.PrayerTimeline
import lat.pam.muslimculture.domain.udzur.MandatoryReminderGate
import java.time.ZoneId

data class AlarmScheduleState(
    val notificationPermission: Boolean = false,
    val exactPermission: Boolean = false,
    val channelAvailable: Boolean = true,
    val prayerAlarms: Int = 0,
    val mandatoryAlarms: Int = 0,
    val approximate: Boolean = false,
    val mandatoryAllowed: Boolean = false,
    val message: String = "Memuat pengaturan alarm..."
)

/**
 * One coordinator per process. All rebuild and delivery operations use one
 * mutex and a persisted event ledger. No recurring fixed 24-hour interval.
 */
class PrayerAlarmCoordinator private constructor(context: Context) {
    private val app = context.applicationContext
    private val runtime = PrayerAlarmRuntimeStore(app)
    private val manager = app.getSystemService(Context.ALARM_SERVICE) as AlarmManager
    private val locations = LocationPreferences(app)
    val preferences = PreferencesRepository(app)
    private val gate = MandatoryReminderGate(preferences)
    private val mutex = Mutex()

    private val _activeProfileId = MutableStateFlow(runtime.activeProfile())
    val activeProfileId = _activeProfileId.asStateFlow()
    private val _mandatoryPolicy = MutableStateFlow(runtime.policy(_activeProfileId.value))
    val mandatoryPolicy = _mandatoryPolicy.asStateFlow()
    private val _state = MutableStateFlow(AlarmScheduleState())
    val state = _state.asStateFlow()

    fun canScheduleExact(): Boolean =
        Build.VERSION.SDK_INT < 31 || manager.canScheduleExactAlarms()

    /**
     * Call from lifecycle STARTED. Watches the same DataStore that receives
     * manual/GPS changes and the existing MC-13 preference changes.
     */
    suspend fun observeChanges() {
        activeProfileId.collectLatest { profileId ->
            combine(
                locations.savedLocation,
                preferences.observePreferences(profileId)
            ) { location, prefs -> location to prefs }
                .distinctUntilChanged()
                .collect { refresh() }
        }
    }

    suspend fun setActiveProfile(profileId: String) = withContext(Dispatchers.IO) {
        require(profileId.isNotBlank())
        mutex.withLock {
            runtime.setActiveProfile(profileId)
            _activeProfileId.value = profileId
            _mandatoryPolicy.value = runtime.policy(profileId)
            refreshSafely(keepDue = false)
        }
    }

    suspend fun setMandatoryPolicy(policy: MandatoryReminderPolicy) = withContext(Dispatchers.IO) {
        mutex.withLock {
            runtime.setPolicy(_activeProfileId.value, policy)
            _mandatoryPolicy.value = policy
            refreshSafely(keepDue = true)
        }
    }

    suspend fun refresh(keepDue: Boolean = true) = withContext(Dispatchers.IO) {
        mutex.withLock { refreshSafely(keepDue) }
    }

    private suspend fun refreshSafely(keepDue: Boolean) {
        try {
            refreshLocked(keepDue)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            // Fail closed instead of keeping a timetable that may be stale.
            Log.w(TAG, "Unable to refresh prayer alarms", e)
            runCatching { cancelAll() }
            _state.value = AlarmScheduleState(
                notificationPermission = PrayerAlarmNotifications.canNotify(app),
                exactPermission = canScheduleExact(),
                message = "Jadwal alarm gagal diperbarui. Periksa lokasi dan coba lagi."
            )
        }
    }

    private suspend fun refreshLocked(keepDue: Boolean) {
        PrayerAlarmNotifications.createChannels(app)

        val profileId = _activeProfileId.value
        val prefs = preferences.observePreferences(profileId).first()
        val policy = runtime.policy(profileId)
        val location = locations.savedLocation.first()
        val notificationsAllowed = PrayerAlarmNotifications.canNotify(app)
        val exactAllowed = canScheduleExact()
        val channelAllowed = PrayerAlarmNotifications.channelAllowed(
            app, PrayerAlarmNotifications.channelId(prefs.alarmMode)
        )
        val mandatoryAllowed = prefs.notificationsEnabled && policy.enabled &&
            notificationsAllowed && PrayerAlarmNotifications.channelAllowed(
                app, PrayerAlarmNotifications.MANDATORY_CHANNEL
            ) && gate.canSendMandatoryReminder(profileId)

        val unavailable = when {
            !prefs.notificationsEnabled -> "Notifikasi waktu shalat dinonaktifkan."
            !notificationsAllowed -> "Izin notifikasi ditolak; jadwal tetap dapat dilihat."
            location == null -> "Belum ada lokasi tersimpan. Atur lokasi terlebih dahulu."
            !channelAllowed && !mandatoryAllowed -> "Kanal notifikasi diblokir oleh pengaturan Android."
            else -> null
        }
        if (unavailable != null || location == null) {
            cancelAll()
            _state.value = AlarmScheduleState(
                notificationPermission = notificationsAllowed,
                exactPermission = exactAllowed,
                channelAvailable = channelAllowed,
                message = unavailable ?: "Lokasi belum tersedia."
            )
            return
        }

        val now = System.currentTimeMillis()
        val timeline = PrayerTimeCalculator.timelineAt(location, now)
        val candidates = candidates(timeline, profileId, channelAllowed, mandatoryAllowed, policy)
        val old = runtime.plan()
        val byId = candidates.associateBy { it.id }
        // One upcoming occurrence per type, for each enabled kind.
        val upcoming = candidates.filter {
            it.triggerMillis > now && !runtime.wasDelivered(it)
        }.groupBy { it.kind to it.type }.values.map { events ->
            events.minBy { it.triggerMillis }
        }

        // If an already scheduled inexact alarm is a little late, keep its
        // pending identity. Never create an immediate "catch-up" alarm.
        val stillPending = if (keepDue) old.filter {
            it.id in byId && it.triggerMillis <= now &&
                now - it.triggerMillis <= MAX_LATENESS_MILLIS &&
                !runtime.wasDelivered(it)
        } else emptyList()

        val desired = (upcoming + stillPending).distinctBy { it.id }
        val desiredIds = desired.map { it.id }.toSet()
        old.filterNot { it.id in desiredIds }.forEach { cancel(it.id) }

        // Persist before queuing; a receiver checks the latest saved event ID.
        runtime.savePlan(desired)
        var approximate = false
        val failedIds = mutableSetOf<String>()
        var prayerCount = stillPending.count { it.kind == AlarmKind.PRAYER_START }
        var mandatoryCount = stillPending.count { it.kind == AlarmKind.MANDATORY_CHECK_IN }

        for (event in upcoming) {
            val mode = schedule(event)
            if (mode == DeliveryMode.FAILED) {
                failedIds.add(event.id)
            } else {
                if (event.kind == AlarmKind.PRAYER_START) prayerCount++ else mandatoryCount++
                approximate = approximate || mode == DeliveryMode.INEXACT
            }
        }
        // Do not retain unscheduled events as if Android had queued them.
        if (failedIds.isNotEmpty()) {
            runtime.savePlan(desired.filterNot { it.id in failedIds })
            failedIds.forEach { cancel(it) }
        }
        // Even after midnight, re-evaluate the date in the stored zone. The
        // five rolling prayer alarms already include tomorrow's occurrences.
        val midnight = timeline.tomorrow.date
            .atStartOfDay(ZoneId.of(location.zoneId)).toInstant().toEpochMilli()
        scheduleMaintenance(midnight)

        _state.value = AlarmScheduleState(
            notificationPermission = notificationsAllowed,
            exactPermission = exactAllowed,
            channelAvailable = channelAllowed,
            prayerAlarms = prayerCount,
            mandatoryAlarms = mandatoryCount,
            approximate = approximate || !exactAllowed,
            mandatoryAllowed = mandatoryAllowed,
            message = when {
                failedIds.isNotEmpty() -> "${failedIds.size} alarm gagal dijadwalkan; coba perbarui."
                !channelAllowed -> "Kanal waktu shalat diblokir; periksa pengaturan Android."
                approximate || !exactAllowed -> "Alarm perkiraan aktif; waktu dapat terlambat."
                else -> "Alarm waktu shalat dijadwalkan."
            }
        )
    }

    private fun candidates(
        timeline: PrayerTimeline,
        profileId: String,
        allowPrayer: Boolean,
        allowMandatory: Boolean,
        policy: MandatoryReminderPolicy
    ): List<PrayerAlarmEvent> {
        val days = listOf(timeline.yesterday, timeline.today, timeline.tomorrow)
        val starts = days.flatMap { day ->
            day.prayers.map { prayer ->
                PrayerAlarmEvent(
                    profileId, day.date, prayer.type, AlarmKind.PRAYER_START,
                    prayer.timeMillis, prayer.timeMillis, day.locationKey, day.zoneId
                )
            }
        }
        val result = if (allowPrayer) starts.toMutableList() else mutableListOf()
        if (allowMandatory) {
            for ((index, start) in starts.withIndex()) {
                val deadline = if (start.type == PrayerType.SUBUH) {
                    days.first { it.date == start.date }.sunriseMillis
                } else starts.getOrNull(index + 1)?.prayerMillis
                val due = start.prayerMillis + policy.delayMinutes * 60_000L
                // If the next boundary is not in the timeline, the next refresh
                // will calculate it; never set a reminder outside the window.
                if (deadline != null && due < deadline) {
                    result.add(start.copy(
                        kind = AlarmKind.MANDATORY_CHECK_IN, triggerMillis = due
                    ))
                }
            }
        }
        return result
    }

    private enum class DeliveryMode { EXACT, INEXACT, FAILED }

    private fun eventIntent(id: String): Intent =
        Intent(app, PrayerAlarmReceiver::class.java).apply {
            action = ACTION_FIRE
            data = Uri.parse("muslimculture://prayer-alarm/$id")
        }

    private fun eventPendingIntent(id: String, flags: Int): PendingIntent? =
        PendingIntent.getBroadcast(app, 0, eventIntent(id), flags or PendingIntent.FLAG_IMMUTABLE)

    private fun maintenanceIntent(flags: Int): PendingIntent? =
        PendingIntent.getBroadcast(
            app, 1,
            Intent(app, PrayerAlarmReceiver::class.java).apply {
                action = ACTION_REFRESH
                data = Uri.parse("muslimculture://prayer-alarm/refresh")
            },
            flags or PendingIntent.FLAG_IMMUTABLE
        )

    @android.annotation.SuppressLint("ScheduleExactAlarm")
    private fun schedule(event: PrayerAlarmEvent): DeliveryMode {
        val pending = eventPendingIntent(event.id, PendingIntent.FLAG_UPDATE_CURRENT)
            ?: return DeliveryMode.FAILED
        if (canScheduleExact()) {
            try {
                manager.setExactAndAllowWhileIdle(
                    AlarmManager.RTC_WAKEUP, event.triggerMillis, pending
                )
                return DeliveryMode.EXACT
            } catch (e: SecurityException) {
                Log.i(TAG, "Exact alarm permission unavailable; using approximate alarm")
            }
        }
        return try {
            manager.setAndAllowWhileIdle(AlarmManager.RTC_WAKEUP, event.triggerMillis, pending)
            DeliveryMode.INEXACT
        } catch (e: Exception) {
            Log.w(TAG, "Unable to schedule event", e)
            DeliveryMode.FAILED
        }
    }

    private fun scheduleMaintenance(at: Long) {
        val pending = maintenanceIntent(PendingIntent.FLAG_UPDATE_CURRENT) ?: return
        // Maintenance is not a time-critical user alert; it needs no exact permission.
        manager.setAndAllowWhileIdle(AlarmManager.RTC_WAKEUP, at, pending)
    }

    private fun cancel(id: String) {
        eventPendingIntent(id, PendingIntent.FLAG_NO_CREATE)?.let {
            manager.cancel(it)
            it.cancel()
        }
    }

    private fun cancelAll() {
        runtime.plan().forEach { cancel(it.id) }
        maintenanceIntent(PendingIntent.FLAG_NO_CREATE)?.let {
            manager.cancel(it)
            it.cancel()
        }
        runtime.savePlan(emptyList())
    }

    internal suspend fun deliver(id: String) = withContext(Dispatchers.IO) {
        mutex.withLock {
            val currentPlan = runtime.plan()
            val event = currentPlan.firstOrNull { it.id == id } ?: return@withLock
            // Remove the fired identity before rebuilding; it must not be
            // retained as an outstanding late alarm.
            runtime.savePlan(currentPlan.filterNot { it.id == id })
            cancel(id)
            try {
                deliverIfAllowed(event)
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                Log.w(TAG, "Prayer alarm not delivered", e)
            } finally {
                refreshSafely(keepDue = true)
            }
        }
    }

    private suspend fun deliverIfAllowed(event: PrayerAlarmEvent) {
        val now = System.currentTimeMillis()
        if (event.profileId != _activeProfileId.value ||
            now < event.triggerMillis ||
            now - event.triggerMillis > MAX_LATENESS_MILLIS ||
            runtime.wasDelivered(event)
        ) return

        val prefs = preferences.observePreferences(event.profileId).first()
        if (!prefs.notificationsEnabled || !PrayerAlarmNotifications.canNotify(app)) return
        val location = locations.savedLocation.first() ?: return

        // Reject a queued broadcast from an outdated location or method.
        val day = PrayerTimeCalculator.calculateDay(location, event.date)
        val prayer = day.prayers.first { it.type == event.type }
        if (day.locationKey != event.locationKey ||
            day.zoneId != event.zoneId ||
            prayer.timeMillis != event.prayerMillis
        ) return

        val channelId = if (event.kind == AlarmKind.PRAYER_START) {
            PrayerAlarmNotifications.channelId(prefs.alarmMode)
        } else {
            val policy = runtime.policy(event.profileId)
            if (!policy.enabled ||
                event.triggerMillis != event.prayerMillis + policy.delayMinutes * 60_000L ||
                !gate.canSendMandatoryReminder(event.profileId)
            ) return
            // Do not ask for check-in if the actual active window already ended.
            val timeline = PrayerTimeCalculator.timelineAt(location, now)
            val active = timeline.statusAt(now).active
            if (active == null || active.date != event.date || active.schedule.type != event.type) return
            val repo = PrayerRepository(MuslimCultureDatabase.getInstance(app))
            if (repo.findCheckIn(event.profileId, event.date.toString(), event.type.name) != null) return
            PrayerAlarmNotifications.MANDATORY_CHANNEL
        }

        PrayerAlarmNotifications.createChannels(app)
        if (!PrayerAlarmNotifications.channelAllowed(app, channelId)) return
        if (!runtime.claimDelivery(event)) return
        PrayerAlarmNotifications.post(app, event, prefs.alarmMode)
    }

    companion object {
        internal const val ACTION_FIRE = "lat.pam.muslimculture.PRAYER_ALARM_FIRE"
        internal const val ACTION_REFRESH = "lat.pam.muslimculture.PRAYER_ALARM_REFRESH"
        private const val TAG = "PrayerAlarm"
        // Skip stale alerts older than one hour, even if Android delays delivery.
        private const val MAX_LATENESS_MILLIS = 60 * 60_000L

        @Volatile private var instance: PrayerAlarmCoordinator? = null
        fun get(context: Context): PrayerAlarmCoordinator =
            instance ?: synchronized(this) {
                instance ?: PrayerAlarmCoordinator(context.applicationContext).also { instance = it }
            }
    }
}
