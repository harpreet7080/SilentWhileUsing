package com.example.silentwhileusing

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent

class ScheduleBoundaryReceiver : BroadcastReceiver() {

    override fun onReceive(context: Context, intent: Intent?) {
        if (!SilenceManager.isScheduleEnabled(context)) return

        SilenceManager.evaluateAndApplyState(context)
        SilenceManager.scheduleNextBoundaryAlarm(context)
    }
}
