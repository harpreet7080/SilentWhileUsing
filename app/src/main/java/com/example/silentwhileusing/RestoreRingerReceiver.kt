package com.example.silentwhileusing

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.os.PowerManager

class RestoreRingerReceiver : BroadcastReceiver() {

    override fun onReceive(context: Context, intent: Intent?) {
        if (!SilenceManager.isServiceEnabled(context)) return

        val powerManager = context.getSystemService(Context.POWER_SERVICE) as PowerManager
        if (!powerManager.isInteractive) {
            SilenceManager.restoreRinger(context)
        }
    }
}
