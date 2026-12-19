package com.flori.lockshuffle

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent

/** Turns the shuffler back on after a restart or an app update, if it was on before. */
class BootReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) {
        if (Shuffler.isEnabled(context) && Shuffler.photos(context).isNotEmpty()) {
            ShuffleService.start(context)
        }
    }
}
