package lat.pam.muslimculture.domain.alarm

import android.Manifest
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.ContentResolver
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.media.AudioAttributes
import android.net.Uri
import android.os.Build
import androidx.core.app.NotificationCompat
import androidx.core.app.NotificationManagerCompat
import androidx.core.content.ContextCompat
import lat.pam.muslimculture.MainActivity
import lat.pam.muslimculture.R
import lat.pam.muslimculture.data.local.preferences.AlarmMode
import java.time.Instant
import java.time.ZoneId
import java.time.format.DateTimeFormatter

object PrayerAlarmNotifications {
    const val ADHAN_CHANNEL = "prayer_adhan_v1"
    const val TAKBIR_CHANNEL = "prayer_takbir_v1"
    const val VIBRATION_CHANNEL = "prayer_vibration_v1"
    const val MANDATORY_CHANNEL = "prayer_mandatory_v1"

    fun channelId(mode: AlarmMode): String = when (mode) {
        AlarmMode.ADHAN -> ADHAN_CHANNEL
        AlarmMode.TAKBIR -> TAKBIR_CHANNEL
        AlarmMode.VIBRATION -> VIBRATION_CHANNEL
    }

    fun canNotify(context: Context): Boolean {
        if (Build.VERSION.SDK_INT >= 33 &&
            ContextCompat.checkSelfPermission(context, Manifest.permission.POST_NOTIFICATIONS)
                != PackageManager.PERMISSION_GRANTED
        ) return false
        return NotificationManagerCompat.from(context).areNotificationsEnabled()
    }

    fun channelAllowed(context: Context, channelId: String): Boolean =
        (context.getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager)
            .getNotificationChannel(channelId)?.importance?.let {
                it != NotificationManager.IMPORTANCE_NONE
            } ?: false

    // Use stable resource names, not unstable numeric resource IDs.
    private fun soundUri(context: Context, resourceName: String): Uri = Uri.Builder()
        .scheme(ContentResolver.SCHEME_ANDROID_RESOURCE)
        .authority(context.packageName)
        .appendPath("raw")
        .appendPath(resourceName)
        .build()

    fun createChannels(context: Context) {
        val manager = context.getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager
        val attributes = AudioAttributes.Builder()
            .setUsage(AudioAttributes.USAGE_NOTIFICATION)
            .setContentType(AudioAttributes.CONTENT_TYPE_SPEECH)
            .build()

        fun addChannel(id: String, name: String, resource: String?) {
            // Do not overwrite a user's system channel preferences.
            if (manager.getNotificationChannel(id) != null) return
            manager.createNotificationChannel(
                NotificationChannel(id, name, NotificationManager.IMPORTANCE_HIGH).apply {
                    description = "Pengingat waktu shalat Muslim Culture"
                    enableVibration(resource == null)
                    setSound(resource?.let { soundUri(context, it) },
                        if (resource == null) null else attributes)
                    if (resource == null) vibrationPattern = longArrayOf(0, 500, 250, 500)
                    setShowBadge(false)
                    lockscreenVisibility = android.app.Notification.VISIBILITY_PRIVATE
                }
            )
        }

        addChannel(ADHAN_CHANNEL, "Waktu shalat · Adzan", "prayer_adhan")
        addChannel(TAKBIR_CHANNEL, "Waktu shalat · Takbir", "prayer_takbir")
        addChannel(VIBRATION_CHANNEL, "Waktu shalat · Getar", null)
        addChannel(MANDATORY_CHANNEL, "Pengingat wajib absen · Getar", null)
    }

    @android.annotation.SuppressLint("MissingPermission")
    internal fun post(context: Context, event: PrayerAlarmEvent, mode: AlarmMode) {
        if (!canNotify(context)) return
        val channel = if (event.kind == AlarmKind.PRAYER_START) {
            channelId(mode)
        } else MANDATORY_CHANNEL
        if (!channelAllowed(context, channel)) return

        val localTime = DateTimeFormatter.ofPattern("HH:mm z")
            .withZone(ZoneId.of(event.zoneId))
            .format(Instant.ofEpochMilli(event.prayerMillis))
        val isMandatory = event.kind == AlarmKind.MANDATORY_CHECK_IN

        val openApp = PendingIntent.getActivity(
            context, 200,
            Intent(context, MainActivity::class.java).apply {
                flags = Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP
            },
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )
        val notification = NotificationCompat.Builder(context, channel)
            .setSmallIcon(R.drawable.ic_prayer_notification)
            .setContentTitle(if (isMandatory) {
                "Pengingat absen ${event.type.displayName}"
            } else "Waktu ${event.type.displayName} tiba")
            .setContentText(if (isMandatory) {
                "Periksa check-in shalat Anda."
            } else "${event.type.displayName} · $localTime")
            .setCategory(NotificationCompat.CATEGORY_REMINDER)
            .setVisibility(NotificationCompat.VISIBILITY_PRIVATE)
            .setContentIntent(openApp)
            .setAutoCancel(true)
            .setOnlyAlertOnce(true)
            .setWhen(event.triggerMillis)
            .setShowWhen(true)
            .build()

        // Same logical tag + ledger prevents duplicate alerts after rescheduling.
        NotificationManagerCompat.from(context).notify(event.logicalKey, 1, notification)
    }
}
