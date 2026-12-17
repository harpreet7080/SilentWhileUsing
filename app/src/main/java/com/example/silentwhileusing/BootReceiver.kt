package com.example.silentwhileusing

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent

class BootReceiver : BroadcastReceiver() {

    override fun onReceive(context: Context, intent: Intent?) {
        if (intent?.action != Intent.ACTION_BOOT_COMPLETED) return
        if (!SilenceManager.hasDndAccess(context)) return

        if (SilenceManager.isScheduleEnabled(context)) {
            SilenceManager.scheduleNextBoundaryAlarm(context)
        }
        if (SilenceManager.isServiceEnabled(context)) {
            ScreenMonitorService.start(context)
        } else {
            SilenceManager.evaluateAndApplyState(context)
        }
    }
}
