package com.example.silentwhileusing

import android.app.AlarmManager
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.media.AudioManager
import android.os.Build
import android.os.SystemClock

object SilenceManager {

    private const val PREFS_NAME = "silent_while_using_prefs"
    private const val KEY_ENABLED = "service_enabled"
    private const val KEY_SILENCED_BY_APP = "silenced_by_app"
    private const val KEY_PREV_FILTER = "prev_interruption_filter"
    private const val KEY_PREV_RINGER = "prev_ringer_mode"

    const val RESTORE_DELAY_MS = 10 * 60 * 1000L
    private const val ALARM_REQUEST_CODE = 1001

    private fun prefs(context: Context) =
        context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)

    fun isServiceEnabled(context: Context): Boolean =
        prefs(context).getBoolean(KEY_ENABLED, false)

    fun setServiceEnabled(context: Context, enabled: Boolean) {
        prefs(context).edit().putBoolean(KEY_ENABLED, enabled).apply()
    }

    fun hasDndAccess(context: Context): Boolean {
        val nm = context.getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager
        return nm.isNotificationPolicyAccessGranted
    }

    fun silencePhone(context: Context) {
        cancelRestoreAlarm(context)
        if (!hasDndAccess(context)) return

        val nm = context.getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager
        val am = context.getSystemService(Context.AUDIO_SERVICE) as AudioManager
        val p = prefs(context)

        if (!p.getBoolean(KEY_SILENCED_BY_APP, false)) {
            p.edit()
                .putBoolean(KEY_SILENCED_BY_APP, true)
                .putInt(KEY_PREV_FILTER, nm.currentInterruptionFilter)
                .putInt(KEY_PREV_RINGER, am.ringerMode)
                .apply()
        }

        nm.setInterruptionFilter(NotificationManager.INTERRUPTION_FILTER_NONE)
        am.ringerMode = AudioManager.RINGER_MODE_SILENT
    }

    fun restoreRinger(context: Context) {
        cancelRestoreAlarm(context)
        val p = prefs(context)
        if (!p.getBoolean(KEY_SILENCED_BY_APP, false)) return
        if (!hasDndAccess(context)) return

        val nm = context.getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager
        val am = context.getSystemService(Context.AUDIO_SERVICE) as AudioManager

        val prevFilter = p.getInt(KEY_PREV_FILTER, NotificationManager.INTERRUPTION_FILTER_ALL)
        val prevRinger = p.getInt(KEY_PREV_RINGER, AudioManager.RINGER_MODE_NORMAL)

        nm.setInterruptionFilter(
            if (prevFilter == NotificationManager.INTERRUPTION_FILTER_NONE) {
                NotificationManager.INTERRUPTION_FILTER_ALL
            } else {
                prevFilter
            }
        )
        am.ringerMode = if (prevRinger == AudioManager.RINGER_MODE_SILENT) {
            AudioManager.RINGER_MODE_NORMAL
        } else {
            prevRinger
        }

        p.edit().putBoolean(KEY_SILENCED_BY_APP, false).apply()
    }

    fun scheduleRestoreAfterDelay(context: Context) {
        val alarmManager = context.getSystemService(Context.ALARM_SERVICE) as AlarmManager
        val triggerAt = SystemClock.elapsedRealtime() + RESTORE_DELAY_MS
        val pendingIntent = restorePendingIntent(context)

        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S && !alarmManager.canScheduleExactAlarms()) {
            alarmManager.setAndAllowWhileIdle(
                AlarmManager.ELAPSED_REALTIME_WAKEUP,
                triggerAt,
                pendingIntent
            )
        } else {
            alarmManager.setExactAndAllowWhileIdle(
                AlarmManager.ELAPSED_REALTIME_WAKEUP,
                triggerAt,
                pendingIntent
            )
        }
    }

    fun cancelRestoreAlarm(context: Context) {
        val alarmManager = context.getSystemService(Context.ALARM_SERVICE) as AlarmManager
        alarmManager.cancel(restorePendingIntent(context))
    }

    private fun restorePendingIntent(context: Context): PendingIntent {
        val intent = Intent(context, RestoreRingerReceiver::class.java)
        return PendingIntent.getBroadcast(
            context,
            ALARM_REQUEST_CODE,
            intent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )
    }
}
