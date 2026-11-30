package com.yunus.tessa

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent

/** Tablet yeniden başlayınca bağlantıyı kendiliğinden başlatır. */
class BootReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) {
        if (Prefs.token(context).isEmpty()) return
        try {
            context.startForegroundService(Intent(context, BridgeService::class.java))
        } catch (e: Exception) {
        }
    }
}
