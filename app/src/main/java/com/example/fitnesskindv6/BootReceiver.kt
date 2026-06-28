package com.example.fitnesskindv6

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent

class BootReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) {
        if (intent.action == Intent.ACTION_BOOT_COMPLETED) {
            // Wenn das Gerät neu startet, planen wir den Alarm neu ein.
            // Da scheduleMorningNotification() in FitnessKindApp ist, 
            // rufen wir es hier über die App-Instanz auf oder implementieren 
            // eine statische Hilfsmethode.
            
            (context.applicationContext as? FitnessKindApp)?.scheduleMorningNotification()
        }
    }
}
