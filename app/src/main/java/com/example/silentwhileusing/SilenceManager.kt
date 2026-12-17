package com.example.silentwhileusing

import android.app.AlarmManager
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.media.AudioManager
import android.os.Build
import android.os.PowerManager
import android.os.SystemClock
import java.util.Calendar

object SilenceManager {

    private const val PREFS_NAME = "silent_while_using_prefs"
    private const val KEY_ENABLED = "service_enabled"
    private const val KEY_DELAY_MINUTES = "delay_minutes"
    private const val KEY_SCHEDULE_ENABLED = "schedule_enabled"
    private const val KEY_SCHEDULE_START_MIN = "schedule_start_min"
    private const val KEY_SCHEDULE_END_MIN = "schedule_end_min"

    private const val KEY_SILENCED_BY_APP = "silenced_by_app"
    private const val KEY_PREV_FILTER = "prev_interruption_filter"
    private const val KEY_PREV_RINGER = "prev_ringer_mode"
    private const val KEY_SCREEN_OFF_DEADLINE = "screen_off_deadline_elapsed"

    const val DEFAULT_DELAY_MINUTES = 10
    const val DEFAULT_SCHEDULE_START_MIN = 21 * 60 // 9:00 PM
    const val DEFAULT_SCHEDULE_END_MIN = 5 * 60    // 5:00 AM

    private const val RESTORE_ALARM_REQUEST_CODE = 1001
    private const val SCHEDULE_ALARM_REQUEST_CODE = 1002

    private fun prefs(context: Context) =
        context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)

    fun isServiceEnabled(context: Context): Boolean =
        prefs(context).getBoolean(KEY_ENABLED, false)

    fun setServiceEnabled(context: Context, enabled: Boolean) {
        prefs(context).edit().putBoolean(KEY_ENABLED, enabled).apply()
    }

    fun getDelayMinutes(context: Context): Int =
        prefs(context).getInt(KEY_DELAY_MINUTES, DEFAULT_DELAY_MINUTES).coerceIn(1, 120)

    fun setDelayMinutes(context: Context, minutes: Int) {
        prefs(context).edit().putInt(KEY_DELAY_MINUTES, minutes.coerceIn(1, 120)).apply()
    }

    fun isScheduleEnabled(context: Context): Boolean =
        prefs(context).getBoolean(KEY_SCHEDULE_ENABLED, false)

    fun setScheduleEnabled(context: Context, enabled: Boolean) {
        prefs(context).edit().putBoolean(KEY_SCHEDULE_ENABLED, enabled).apply()
        if (enabled) {
            scheduleNextBoundaryAlarm(context)
        } else {
            cancelScheduleAlarm(context)
        }
        evaluateAndApplyState(context)
    }

    fun getScheduleStartMinutes(context: Context): Int =
        prefs(context).getInt(KEY_SCHEDULE_START_MIN, DEFAULT_SCHEDULE_START_MIN)

    fun getScheduleEndMinutes(context: Context): Int =
        prefs(context).getInt(KEY_SCHEDULE_END_MIN, DEFAULT_SCHEDULE_END_MIN)

    fun setScheduleWindow(context: Context, startMinutes: Int, endMinutes: Int) {
        prefs(context).edit()
            .putInt(KEY_SCHEDULE_START_MIN, startMinutes)
            .putInt(KEY_SCHEDULE_END_MIN, endMinutes)
            .apply()
        if (isScheduleEnabled(context)) {
            scheduleNextBoundaryAlarm(context)
            evaluateAndApplyState(context)
        }
    }

    fun hasDndAccess(context: Context): Boolean {
        val nm = context.getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager
        return nm.isNotificationPolicyAccessGranted
    }

    fun isWithinQuietSchedule(context: Context): Boolean {
        if (!isScheduleEnabled(context)) return false
        val start = getScheduleStartMinutes(context)
        val end = getScheduleEndMinutes(context)
        if (start == end) return false

        val cal = Calendar.getInstance()
        val nowMinutes = cal.get(Calendar.HOUR_OF_DAY) * 60 + cal.get(Calendar.MINUTE)
        return if (start < end) {
            nowMinutes in start until end
        } else {
            nowMinutes >= start || nowMinutes < end
        }
    }

    fun evaluateAndApplyState(context: Context) {
        if (!hasDndAccess(context)) return

        if (isWithinQuietSchedule(context)) {
            applySilence(context)
            return
        }

        if (isServiceEnabled(context)) {
            val pm = context.getSystemService(Context.POWER_SERVICE) as PowerManager
            if (pm.isInteractive) {
                clearScreenOffDeadline(context)
                cancelRestoreAlarm(context)
                applySilence(context)
                return
            }

            val deadline = prefs(context).getLong(KEY_SCREEN_OFF_DEADLINE, 0L)
            if (deadline > SystemClock.elapsedRealtime()) {
                applySilence(context)
                return
            }
        }

        restoreRinger(context)
    }

    fun onScreenActive(context: Context) {
        clearScreenOffDeadline(context)
        cancelRestoreAlarm(context)
        if (isServiceEnabled(context) || isWithinQuietSchedule(context)) {
            applySilence(context)
        }
    }

    fun onScreenOff(context: Context) {
        if (isServiceEnabled(context)) {
            applySilence(context)
            scheduleRestoreAfterDelay(context)
        } else if (isWithinQuietSchedule(context)) {
            applySilence(context)
        }
    }

    fun applySilence(context: Context) {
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
        val delayMs = getDelayMinutes(context) * 60_000L
        val triggerAt = SystemClock.elapsedRealtime() + delayMs
        prefs(context).edit().putLong(KEY_SCREEN_OFF_DEADLINE, triggerAt).apply()

        val alarmManager = context.getSystemService(Context.ALARM_SERVICE) as AlarmManager
        setExactOrFallback(
            alarmManager,
            AlarmManager.ELAPSED_REALTIME_WAKEUP,
            triggerAt,
            restorePendingIntent(context)
        )
    }

    fun cancelRestoreAlarm(context: Context) {
        clearScreenOffDeadline(context)
        val alarmManager = context.getSystemService(Context.ALARM_SERVICE) as AlarmManager
        alarmManager.cancel(restorePendingIntent(context))
    }

    fun scheduleNextBoundaryAlarm(context: Context) {
        if (!isScheduleEnabled(context)) return
        val start = getScheduleStartMinutes(context)
        val end = getScheduleEndMinutes(context)
        if (start == end) return

        val now = Calendar.getInstance()
        val nextStart = nextOccurrenceMillis(now, start)
        val nextEnd = nextOccurrenceMillis(now, end)
        val nextTrigger = minOf(nextStart, nextEnd)

        val alarmManager = context.getSystemService(Context.ALARM_SERVICE) as AlarmManager
        setExactOrFallback(
            alarmManager,
            AlarmManager.RTC_WAKEUP,
            nextTrigger,
            schedulePendingIntent(context)
        )
    }

    fun cancelScheduleAlarm(context: Context) {
        val alarmManager = context.getSystemService(Context.ALARM_SERVICE) as AlarmManager
        alarmManager.cancel(schedulePendingIntent(context))
    }

    private fun clearScreenOffDeadline(context: Context) {
        prefs(context).edit().remove(KEY_SCREEN_OFF_DEADLINE).apply()
    }

    private fun nextOccurrenceMillis(now: Calendar, targetMinutesOfDay: Int): Long {
        val cal = (now.clone() as Calendar).apply {
            set(Calendar.HOUR_OF_DAY, targetMinutesOfDay / 60)
            set(Calendar.MINUTE, targetMinutesOfDay % 60)
            set(Calendar.SECOND, 0)
            set(Calendar.MILLISECOND, 0)
        }
        if (cal.timeInMillis <= now.timeInMillis) {
            cal.add(Calendar.DAY_OF_YEAR, 1)
        }
        return cal.timeInMillis
    }

    private fun setExactOrFallback(
        alarmManager: AlarmManager,
        type: Int,
        triggerAtMillis: Long,
        pendingIntent: PendingIntent
    ) {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S && !alarmManager.canScheduleExactAlarms()) {
            alarmManager.setAndAllowWhileIdle(type, triggerAtMillis, pendingIntent)
        } else {
            alarmManager.setExactAndAllowWhileIdle(type, triggerAtMillis, pendingIntent)
        }
    }

    private fun restorePendingIntent(context: Context): PendingIntent {
        val intent = Intent(context, RestoreRingerReceiver::class.java)
        return PendingIntent.getBroadcast(
            context,
            RESTORE_ALARM_REQUEST_CODE,
            intent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )
    }

    private fun schedulePendingIntent(context: Context): PendingIntent {
        val intent = Intent(context, ScheduleBoundaryReceiver::class.java)
        return PendingIntent.getBroadcast(
            context,
            SCHEDULE_ALARM_REQUEST_CODE,
            intent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )
    }
}
