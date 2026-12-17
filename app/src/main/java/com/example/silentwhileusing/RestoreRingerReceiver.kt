package com.example.silentwhileusing

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent

class RestoreRingerReceiver : BroadcastReceiver() {

    override fun onReceive(context: Context, intent: Intent?) {
        SilenceManager.evaluateAndApplyState(context)
    }
}
